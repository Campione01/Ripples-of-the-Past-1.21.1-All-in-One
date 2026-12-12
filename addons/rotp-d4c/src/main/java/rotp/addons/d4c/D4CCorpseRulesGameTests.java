package rotp.addons.d4c;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseSlots.Result;
import rotp.addons.d4c.entity.D4CCorpseRemainsEntity;
import top.theillusivec4.curios.api.CuriosApi;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseRulesGameTests {
    private static final String BATCH = "d4c_corpse_r774_rules";
    private static final Vec3 OWNER = new Vec3(1.5D, 2.0D, 1.5D);
    private static final Vec3 CLAIMANT = new Vec3(6.5D, 2.0D, 1.5D);

    private D4CCorpseRulesGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void keepInventoryRetainsCarriedWornSlottedAndAbsorbed(GameTestHelper helper) {
        withKeepInventory(helper, true, registry -> {
            try (var owner = recording(helper, "CorpseKeep", OWNER);
                    var claimant = recording(helper, "CorpseClaim", CLAIMANT)) {
                ServerPlayer player = owner.player;
                Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
                Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
                Item spine = D4CAddon.SAINT_CORPSE_SPINE.get();
                Item leftEye = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
                Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
                ItemStack carried = new ItemStack(heart);
                ItemStack worn = new ItemStack(ears);
                ItemStack cursor = new ItemStack(arm);
                player.containerMenu.setCarried(cursor);
                player.getInventory().setItem(0, carried);
                player.getInventory().setItem(1, new ItemStack(spine));
                var curios = CuriosApi.getCuriosInventory(player).orElseThrow();
                curios.setEquippedCurio(D4CCuriosAdapter.SAINT_CORPSE_SLOT, 0, worn);
                helper.assertTrue(D4CCorpseSlots.swapInventory(player, D4CSaintCorpse.id(spine), 1) == Result.MOVED,
                        "The spine must start slotted");
                helper.assertTrue(D4CCorpseEvents.absorb(player, new ItemStack(leftEye)).isEmpty(),
                        "The eye must start absorbed");
                D4CCorpseEvents.scan(player);
                UUID cursorToken = cursor.get(D4CSaintCorpse.TOKEN.get());
                writeClaim(player, claimant.player);

                die(player);
                helper.assertTrue(player.getInventory().getItem(0).is(heart) && curios.findFirstCurio(ears).isPresent()
                                && D4CCorpseSlots.stack(player, spine).is(spine)
                                && D4CSaintCorpse.hasAbsorbed(player, leftEye),
                        "keepInventory must retain every corpse position");
                helper.assertTrue(claimant.player.getInventory().isEmpty() && corpseDrops(player).isEmpty()
                                && remains(player).isEmpty(),
                        "keepInventory must resolve before the valid erosion claim and drops");
                var restored = D4CCorpseTestPlayers.silent(helper, "CorpseRespawn", OWNER);
                restored.restoreFrom(player, false);
                D4CCorpseEvents.onRespawn(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent(
                        restored, false));
                helper.assertTrue(cursorToken != null && restored.getInventory().contains(stack -> stack.is(arm)
                                && cursorToken.equals(stack.get(D4CSaintCorpse.TOKEN.get()))),
                        "The extracted cursor part must keep its UUID at respawn");
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void deathDropsAnAbsorbedUuidOnceAndProtectsIt(GameTestHelper helper) {
        withKeepInventory(helper, false, registry -> {
            try (var owner = recording(helper, "CorpseDrop", OWNER)) {
                ServerPlayer player = owner.player;
                Item part = D4CAddon.SAINT_CORPSE_THORAX.get();
                D4CCorpseEvents.absorb(player, new ItemStack(part));
                UUID token = registry.body(part, player.getUUID()).token();
                try {
                    die(player);
                    NeoForge.EVENT_BUS.post(new LivingDeathEvent(player, player.damageSources().generic()));
                    var drops = corpseDrops(player);
                    helper.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(part)
                                    && token.equals(drops.getFirst().getItem().get(D4CSaintCorpse.TOKEN.get())),
                            "Death must move the exact absorbed UUID to one item");
                    ItemEntity drop = drops.getFirst();
                    var entry = registry.entry(part);
                    helper.assertTrue(drop.getUUID().equals(entry.holder())
                                    && entry.holderKind() == D4CCorpseRegistry.HolderKind.ITEM_ENTITY
                                    && D4CSaintCorpse.absorbed(player).isEmpty() && remains(player).isEmpty(),
                            "There must be one registered destination after repeated death resolution");
                    helper.assertTrue(drop.getAge() == Short.MIN_VALUE && drop.isInvulnerable()
                                    && !drop.hurt(player.damageSources().lava(), 10.0F),
                            "Authentic death drops must be non-despawning and fireproof");
                } finally {
                    corpseDrops(player).forEach(Entity::discard);
                }
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void fullInventoryLeavesTheExactPartInItsSlot(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "CorpseSlot", OWNER);
            Item part = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
            ResourceLocation id = D4CSaintCorpse.id(part);
            player.getInventory().setItem(0, new ItemStack(part));
            helper.assertTrue(D4CCorpseSlots.swapInventory(player, id, 0) == Result.MOVED,
                    "The right eye must move from inventory to its named slot");
            UUID token = D4CCorpseSlots.stack(player, part).get(D4CSaintCorpse.TOKEN.get());
            for (int index = 0; index < player.getInventory().items.size(); index++) {
                player.getInventory().setItem(index, new ItemStack(Items.COBBLESTONE, 64));
            }
            helper.assertTrue(D4CCorpseSlots.extractToInventory(player, id) == Result.INVENTORY_FULL,
                    "A full inventory must refuse shift-extraction");
            helper.assertTrue(registry.setLimit(part, 2), "Fixture needs two authentic eye variants");
            ItemStack incoming = new ItemStack(part);
            helper.assertTrue(registry.allocateFromExternal(incoming, player), "The second eye must be registered");
            UUID incomingToken = incoming.get(D4CSaintCorpse.TOKEN.get());
            player.containerMenu.setCarried(incoming);
            helper.assertTrue(D4CCorpseSlots.swapCursor(player, id) == Result.MOVED
                            && token.equals(player.containerMenu.getCarried().get(D4CSaintCorpse.TOKEN.get()))
                            && incomingToken.equals(D4CCorpseSlots.stack(player, part).get(D4CSaintCorpse.TOKEN.get()))
                            && D4CCorpseSlots.settleCursor(player, id) == Result.INVENTORY_FULL,
                    "A cursor swap must reverse atomically when the full panel closes");
            helper.assertTrue(token.equals(D4CCorpseSlots.stack(player, part).get(D4CSaintCorpse.TOKEN.get()))
                            && player.containerMenu.getCarried().isEmpty()
                            && player.serverLevel().getEntitiesOfClass(ItemEntity.class,
                                    player.getBoundingBox().inflate(2)).isEmpty(),
                    "Refused extraction and cursor settlement must leave no ground drop");
            player.getInventory().setItem(0, ItemStack.EMPTY);
            D4CCorpseEvents.scan(player);
            helper.assertTrue(incomingToken.equals(player.getInventory().getItem(0).get(D4CSaintCorpse.TOKEN.get())),
                    "The original cursor UUID must return to the first available inventory slot");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anatomicalSlotsPreserveConsumerPartCounts(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "CorpseCounts", OWNER);
            Item complete = D4CAddon.COMPLETE_SAINT_CORPSE.get();
            ItemStack assembled = new ItemStack(complete);
            helper.assertTrue(registry.allocateFromExternal(assembled, player), "A complete corpse must be available");
            player.getInventory().setItem(0, assembled);
            Set<UUID> tokens = new HashSet<>();
            D4CSaintCorpse.parts().forEach(part -> tokens.add(registry.entry(part).token()));
            helper.assertTrue(D4CCorpseSlots.view(player).loveTrainReady(), "A complete corpse must qualify for Love Train");
            ResourceLocation heart = D4CAddon.SAINT_CORPSE_HEART.getId();
            helper.assertTrue(D4CCorpseSlots.swapInventory(player, heart, 0) == Result.MOVED
                            && player.getInventory().getItem(0).isEmpty(),
                    "A complete corpse must move all ten existing parts into their slots");
            var slotted = D4CCorpseSlots.view(player);
            helper.assertTrue(slotted.slots().size() == 10 && slotted.collected() == 10 && !slotted.loveTrainReady()
                            && tokens.equals(new HashSet<>(slotted.slots().stream()
                                    .map(slot -> slot.stack().get(D4CSaintCorpse.TOKEN.get())).toList())),
                    "Ten slotted parts keep their tokens and collection count without meeting Love Train's gate");
            helper.assertTrue(D4CSaintCorpse.hasPart(player, D4CAddon.SAINT_CORPSE_LEFT_ARM.getId())
                            && D4CSaintCorpse.hasPart(player, D4CAddon.SAINT_CORPSE_RIGHT_ARM.getId())
                            && D4CSaintCorpse.hasPart(player, D4CAddon.SAINT_CORPSE_SPINE.getId())
                            && player.getData(D4CSaintCorpse.HELD).size() == 10,
                    "Tusk ACT3 and TWOH must see the same distinct parts after slotting");
            for (var slot : slotted.slots()) {
                helper.assertTrue(D4CCorpseSlots.absorb(player, slot.id()) == Result.MOVED,
                        "Explicit absorption must work for " + slot.id());
            }
            helper.assertTrue(D4CCorpseSlots.view(player).loveTrainReady()
                            && D4CCorpseSlots.extractToInventory(player, heart) == Result.ABSORBED
                            && player.getData(D4CSaintCorpse.HELD).size() == 10,
                    "Ten absorbed parts restore Love Train readiness and stay bound during normal play");
        });
        helper.succeed();
    }

    private static D4CRecordingServerPlayer recording(GameTestHelper helper, String name, Vec3 pos) {
        return new D4CRecordingServerPlayer(helper, name, helper.absoluteVec(pos));
    }

    private static void withKeepInventory(GameTestHelper helper, boolean keep,
            java.util.function.Consumer<D4CCorpseRegistry> test) {
        var level = helper.getLevel();
        var rule = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean old = rule.get();
        rule.set(keep, level.getServer());
        try {
            D4CCorpseUniquenessGameTests.enforced(helper, test);
        } finally {
            rule.set(old, level.getServer());
        }
    }

    private static void writeClaim(ServerPlayer player, ServerPlayer claimant) {
        CompoundTag claim = new CompoundTag();
        claim.putUUID("claimant", claimant.getUUID());
        claim.putLong("until", player.serverLevel().getGameTime() + 20);
        player.getPersistentData().put(D4CSaintCorpse.CLAIM_KEY, claim);
    }

    private static void die(ServerPlayer player) {
        player.setHealth(0.0F);
        player.die(player.damageSources().generic());
    }

    private static List<ItemEntity> corpseDrops(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
    }

    private static List<D4CCorpseRemainsEntity> remains(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(D4CCorpseRemainsEntity.class, player.getBoundingBox().inflate(2),
                remains -> player.getUUID().equals(remains.owner()));
    }
}
