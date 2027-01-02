package rotp.addons.d4c;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;

/**
 * What becomes of the parts where the user of a Stand of another module dies, for that module's GameTests, which hand in the
 * Stand. keepInventory is off. All work runs in one test tick.
 */
public final class D4CPartsAtDeathTestFixtures {
    private static final Vec3 PLACE = new Vec3(1.5D, 2.0D, 1.5D);
    private static final int BAG_SLOT = 20;

    private D4CPartsAtDeathTestFixtures() {}

    private enum Place { BODY, BAG, CURSORS, CRAFTING_SQUARES, EYES, WHOLE_CORPSE }

    /** They die, leave on the death screen, come back dead and respawn: every part is still theirs, in one place. */
    public static void stay(GameTestHelper helper, String place, Consumer<LivingEntity> giveStand) {
        scene(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-death-stay", PLACE);
            giveStand.accept(player);
            Place where = Place.valueOf(place);
            Map<UUID, Item> had = put(helper, registry, player, where);
            die(player);
            helper.assertTrue(player.isDeadOrDying() && fallen(player).isEmpty(),
                    "dead " + player.isDeadOrDying() + ", on the ground " + fallen(player));

            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            player.discard();
            ServerPlayer back = D4CCorpseTestPlayers.silent(helper, player.getGameProfile(), PLACE);
            back.load(saved);
            D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(back));
            helper.assertTrue(back.isDeadOrDying(), "setup: they came back alive");
            back.discard();
            ServerPlayer respawned = D4CCorpseTestPlayers.silent(helper, player.getGameProfile(), PLACE);
            respawned.restoreFrom(back, false);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(respawned, false));
            D4CCorpseEvents.scan(respawned);

            helper.assertTrue(fallen(respawned).isEmpty(), "a part lies on the ground: " + fallen(respawned));
            had.forEach((token, item) -> {
                var entries = registry.instances(item);
                boolean body = where == Place.BODY && D4CSaintCorpse.hasAbsorbed(respawned, item);
                long carried = respawned.getInventory().items.stream()
                        .filter(stack -> stack.is(item) && token.equals(stack.get(D4CSaintCorpse.TOKEN.get()))).count();
                helper.assertTrue(entries.size() == 1 && token.equals(entries.getFirst().token())
                                && entries.getFirst().holderKind() == HolderKind.PLAYER
                                && respawned.getUUID().equals(entries.getFirst().holder())
                                && !entries.getFirst().pendingConfirmation() && carried + (body ? 1 : 0) == 1,
                        item + " is not theirs once after the respawn: in the body " + body + ", in the bag " + carried
                                + ", in the registry " + entries.stream().map(entry -> entry.state() + " "
                                        + entry.holderKind() + " " + entry.pendingConfirmation()).toList());
            });
            helper.assertTrue(where != Place.WHOLE_CORPSE || D4CSaintCorpse.hasWhole(respawned), "the corpse is not whole any more");
        });
    }

    /** With the setting on they fall as from anybody else. */
    public static void fall(GameTestHelper helper, Consumer<LivingEntity> giveStand) {
        scene(helper, registry -> {
            boolean before = D4CConfig.theWorldOverHeavenDropsParts();
            D4CConfig.THE_WORLD_OVER_HEAVEN_DROPS_PARTS.set(true);
            try {
                for (Place where : List.of(Place.BODY, Place.BAG, Place.CURSORS)) {
                    registry.resetForTest();
                    ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-death-fall", PLACE);
                    giveStand.accept(player);
                    Map<UUID, Item> had = put(helper, registry, player, where);
                    die(player);
                    onTheGround(helper, player, had, where.name());
                }
            }
            finally {
                D4CConfig.THE_WORLD_OVER_HEAVEN_DROPS_PARTS.set(before);
            }
        });
    }

    /** No creature comes back, so what one had falls whatever the setting says. */
    public static void fallFromACreature(GameTestHelper helper, Consumer<LivingEntity> giveStand) {
        scene(helper, registry -> {
            ServerPlayer giver = D4CCorpseTestPlayers.silent(helper, "d4c-death-giver", PLACE.add(4.0D, 0.0D, 0.0D));
            Husk husk = helper.spawnWithNoFreeWill(EntityType.HUSK, PLACE);
            try {
                giveStand.accept(husk);
                ItemStack heart = issued(helper, registry, giver, D4CAddon.SAINT_CORPSE_HEART.get());
                registry.moveOriginal(registry.instance(heart.getItem(), heart.get(D4CSaintCorpse.TOKEN.get())), husk, heart);
                husk.setItemInHand(InteractionHand.MAIN_HAND, heart);
                die(husk);
                onTheGround(helper, husk, Map.of(heart.get(D4CSaintCorpse.TOKEN.get()), heart.getItem()), "hand");
            }
            finally {
                husk.discard();
            }
        });
    }

    private static void scene(GameTestHelper helper, Consumer<D4CCorpseRegistry> test) {
        var level = helper.getLevel();
        var keepInventory = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean before = keepInventory.get();
        keepInventory.set(false, level.getServer());
        try {
            D4CCorpseUniquenessGameTests.enforced(helper, test);
        }
        finally {
            keepInventory.set(before, level.getServer());
            clearGround(helper);
        }
    }

    private static Map<UUID, Item> put(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, Place where) {
        Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
        Item leg = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
        Map<UUID, Item> had = new LinkedHashMap<>();
        var table = new CraftingMenu(1, player.getInventory());
        switch (where) {
            case BODY -> {
                ItemStack stack = issued(helper, registry, player, heart);
                had.put(stack.get(D4CSaintCorpse.TOKEN.get()), heart);
                helper.assertTrue(D4CCorpseEvents.absorb(player, stack).isEmpty(), "setup: the heart was not taken in");
            }
            case BAG -> player.getInventory().setItem(BAG_SLOT, issued(helper, registry, player, heart));
            case EYES -> {
                player.getInventory().setItem(BAG_SLOT, issued(helper, registry, player, D4CAddon.SAINT_CORPSE_LEFT_EYE.get()));
                player.getInventory().setItem(BAG_SLOT + 1, issued(helper, registry, player, D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()));
            }
            case WHOLE_CORPSE -> D4CCorpseTestPlayers.issueWhole(helper, registry, player, BAG_SLOT);
            case CURSORS -> {
                player.containerMenu = table;
                table.setCarried(issued(helper, registry, player, heart));
                player.inventoryMenu.setCarried(issued(helper, registry, player, leg));
            }
            case CRAFTING_SQUARES -> {
                player.containerMenu = table;
                ItemStack first = issued(helper, registry, player, heart);
                ItemStack second = issued(helper, registry, player, leg);
                // seen in the bag before they are laid out, as when a hand does it
                player.getInventory().setItem(BAG_SLOT, first);
                player.getInventory().setItem(BAG_SLOT + 1, second);
                D4CCorpseEvents.scan(player);
                player.getInventory().setItem(BAG_SLOT, ItemStack.EMPTY);
                player.getInventory().setItem(BAG_SLOT + 1, ItemStack.EMPTY);
                layOut(table, first);
                layOut(player.inventoryMenu, second);
            }
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            note(had, player.getInventory().getItem(slot));
        }
        for (AbstractContainerMenu menu : List.of(player.containerMenu, player.inventoryMenu)) {
            note(had, menu.getCarried());
            menu.slots.stream().filter(slot -> slot.container instanceof CraftingContainer)
                    .forEach(slot -> note(had, slot.getItem()));
        }
        D4CCorpseEvents.scan(player);
        int expected = switch (where) {
            case BODY, BAG -> 1;
            case CURSORS, CRAFTING_SQUARES, EYES -> 2;
            case WHOLE_CORPSE -> D4CSaintCorpse.parts().size();
        };
        helper.assertTrue(had.size() == expected, "setup: not in place: " + had);
        return had;
    }

    private static void layOut(AbstractContainerMenu menu, ItemStack stack) {
        menu.slots.stream().filter(slot -> slot.container instanceof CraftingContainer).findFirst().orElseThrow().set(stack);
    }

    private static void note(Map<UUID, Item> had, ItemStack stack) {
        if (D4CSaintCorpse.isCorpse(stack)) had.put(stack.get(D4CSaintCorpse.TOKEN.get()), stack.getItem());
    }

    private static ItemStack issued(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, Item item) {
        ItemStack stack = new ItemStack(item);
        helper.assertTrue(registry.allocateFromExternal(stack, player), "setup: not issued: " + item);
        return stack;
    }

    private static void die(LivingEntity body) {
        body.setHealth(0.0F);
        body.die(body.damageSources().generic());
    }

    private static void onTheGround(GameTestHelper helper, LivingEntity body, Map<UUID, Item> had, String from) {
        had.forEach((token, item) -> helper.assertTrue(fallen(body).stream().filter(drop -> drop.getItem().is(item)
                        && token.equals(drop.getItem().get(D4CSaintCorpse.TOKEN.get()))).count() == 1,
                item + " did not fall once out of: " + from));
        fallen(body).forEach(Entity::discard);
    }

    private static List<ItemEntity> fallen(LivingEntity body) {
        return body.level().getEntitiesOfClass(ItemEntity.class, body.getBoundingBox().inflate(4.0D),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
    }

    private static void clearGround(GameTestHelper helper) {
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(4.0D),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem())).forEach(Entity::discard);
    }
}
