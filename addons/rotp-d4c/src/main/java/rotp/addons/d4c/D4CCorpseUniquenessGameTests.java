package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.addons.d4c.world.DevilPalmPiece;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * One of each part per world (R773 corpse C3), with enforcement turned on for the test: copies become replicas, an
 * untokened part is adopted while its part is free, an admin-removed part is free again, crafting and Love Train keep the
 * registry right, the registry survives a save and load, and two players pass a part.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseUniquenessGameTests {
    private D4CCorpseUniquenessGameTests() {}

    static void enforced(GameTestHelper helper, Consumer<D4CCorpseRegistry> test) {
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        registry.resetForTest();
        try (var ignored = D4CCorpseRegistry.enforceForGameTest()) {
            test.accept(registry);
        }
        finally {
            registry.resetForTest();
            D4CCorpseTestPlayers.discardCreated();
        }
    }

    @GameTest(template = "empty", batch = "d4c_corpse_test_scope")
    public static void registryScopeOnlyAffectsGameTestServers(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var production = net.minecraft.server.dedicated.DedicatedServer.class;
        helper.assertTrue(!D4CCorpseRegistry.enforced(server) && D4CCorpseRegistry.enforcedFor(production, true),
                "Only GameTestServer bypasses the configured registry by default");
        try (var outer = D4CCorpseRegistry.enforceForGameTest()) {
            try (var inner = D4CCorpseRegistry.enforceForGameTest()) {
                helper.assertTrue(D4CCorpseRegistry.enforced(server)
                                && D4CCorpseRegistry.enforcedFor(production, true)
                                && !D4CCorpseRegistry.enforcedFor(production, false),
                        "The test scope must leave both production settings unchanged");
            }
            helper.assertTrue(D4CCorpseRegistry.enforced(server), "Closing the inner scope disabled its caller");
        }
        helper.assertFalse(D4CCorpseRegistry.enforced(server), "The test scope leaked into the next GameTest");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_unique_copies")
    public static void aCopyOfARealPartBecomesAReplica(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer first = D4CCorpseTestPlayers.silent(helper, "d4c-unique-a", new Vec3(1.5D, 2.0D, 1.5D));
            ServerPlayer second = D4CCorpseTestPlayers.silent(helper, "d4c-unique-b", new Vec3(3.5D, 2.0D, 1.5D));
            first.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            D4CCorpseEvents.scan(first);
            ItemStack real = first.getInventory().getItem(0);
            helper.assertTrue(real.is(D4CAddon.SAINT_CORPSE_HEART.get()) && real.has(D4CSaintCorpse.TOKEN.get()),
                    "an untokened heart was not adopted while the heart was free: " + real);
            second.getInventory().setItem(0, real.copy());
            second.getInventory().setItem(1, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            D4CCorpseEvents.scan(second);
            helper.assertTrue(second.getInventory().getItem(0).is(D4CAddon.SAINT_CORPSE_REPLICA.get())
                            && second.getInventory().getItem(1).is(D4CAddon.SAINT_CORPSE_REPLICA.get()),
                    "copies stayed real: " + second.getInventory().getItem(0) + ", " + second.getInventory().getItem(1));
            first.getInventory().setItem(1, real.copy());
            D4CCorpseEvents.scan(first);
            helper.assertTrue(first.getInventory().getItem(0).is(D4CAddon.SAINT_CORPSE_HEART.get())
                            && first.getInventory().getItem(1).is(D4CAddon.SAINT_CORPSE_REPLICA.get()),
                    "a second stack with the same token in one inventory stayed real");
            ItemStack replica = second.getInventory().getItem(0);
            helper.assertTrue(!replica.is(D4CSaintCorpse.PARTS_TAG)
                            && !D4CPhase2BService.hasCorpseItem(second, D4CAddon.SAINT_CORPSE_HEART.get())
                            && D4CAddon.SAINT_CORPSE_HEART.get().equals(
                                    net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                                            replica.get(D4CSaintCorpse.REPLICA_OF.get()))),
                    "the replica counts as a part or lost its label: " + replica);
            first.discard();
            second.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_unique_admin_removal")
    public static void onlyAnAdminRemovedPartIsFreeAgain(GameTestHelper helper) {
        enforced(helper, registry -> {
            var server = helper.getLevel().getServer();
            var source = server.createCommandSourceStack().withSuppressedOutput();
            var spine = D4CAddon.SAINT_CORPSE_SPINE.get();
            ItemEntity item = drop(helper, new ItemStack(spine));
            try {
                helper.assertTrue(item.getItem().has(D4CSaintCorpse.TOKEN.get())
                                && registry.entry(spine).state() == State.STACK,
                        "setup: a dropped untokened spine was not adopted");
                server.getCommands().performPrefixedCommand(source, "kill " + item.getStringUUID());
                helper.assertTrue(item.isRemoved() && registry.entry(spine).state() == State.UNASSIGNED,
                        "/kill did not remove the drop and free the spine");
            }
            finally {
                item.discard();
            }

            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-unique-clear", new Vec3(1.5D, 2.0D, 1.5D));
            var admin = source.withEntity(player);
            server.getCommands().performPrefixedCommand(admin, "give @s " + D4CSaintCorpse.id(spine));
            D4CCorpseEvents.scan(player);
            helper.assertTrue(player.getInventory().getItem(0).is(spine)
                            && player.getUUID().equals(registry.entry(spine).holder()),
                    "/give let its visual pickup drop claim the real spine");
            String clear = "clear @s " + D4CSaintCorpse.id(spine);
            server.getCommands().performPrefixedCommand(admin, clear + " 0");
            helper.assertTrue(player.getInventory().getItem(0).is(spine)
                            && registry.entry(spine).state() == State.STACK,
                    "/clear with maxCount=0 freed or removed the spine");
            server.getCommands().performPrefixedCommand(admin, clear);
            helper.assertTrue(player.getInventory().getItem(0).isEmpty()
                            && registry.entry(spine).state() == State.UNASSIGNED,
                    "/clear did not remove the inventory stack and free the spine");

            ItemEntity unloaded = drop(helper, new ItemStack(spine));
            unloaded.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            helper.assertTrue(registry.entry(spine).state() == State.STACK,
                    "an unloading chunk freed the spine");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_admin_give")
    public static void adminGiveAdoptsReleasedLegsWithoutAPickupVisual(GameTestHelper helper) {
        enforced(helper, registry -> {
            var legs = D4CAddon.SAINT_CORPSE_LEGS.get();
            var stale = drop(helper, new ItemStack(legs));
            stale.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            var recipient = D4CCorpseTestPlayers.silent(helper, "d4c-give-recipient", new Vec3(1.5D, 2.0D, 1.5D));
            var other = D4CCorpseTestPlayers.silent(helper, "d4c-give-other", new Vec3(3.5D, 2.0D, 1.5D));
            var joined = new ArrayList<ItemEntity>();
            Consumer<EntityJoinLevelEvent> witness = event -> {
                if (event.getLevel() == helper.getLevel() && event.getEntity() instanceof ItemEntity item) {
                    joined.add(item);
                }
            };
            NeoForge.EVENT_BUS.addListener(witness);
            try {
                runAdmin(recipient, "corpseadmin release legs");
                helper.assertTrue(registry.entry(legs).state() == State.UNASSIGNED, "D4C_GIVE_RELEASE_FAILED");
                runAdmin(recipient, "give @s " + D4CSaintCorpse.id(legs));

                var entry = registry.entry(legs);
                helper.assertTrue(entry.state() == State.STACK && entry.holderKind() == HolderKind.PLAYER
                                && recipient.getUUID().equals(entry.holder()),
                        "D4C_GIVE_REGISTRY_OWNER: " + entry.state() + " " + entry.holderKind() + " " + entry.holder()
                                + ", item joins: " + joined.stream()
                                        .map(item -> item.getUUID() + " age=" + item.getAge()).toList());
                helper.assertTrue(joined.isEmpty(), "D4C_GIVE_VISUAL_JOIN: " + joined);
                D4CCorpseEvents.scan(recipient);
                var given = recipient.getInventory().getItem(0);
                helper.assertTrue(given.is(legs) && entry.token().equals(given.get(D4CSaintCorpse.TOKEN.get()))
                                && recipient.getInventory().countItem(D4CAddon.SAINT_CORPSE_REPLICA.get()) == 0,
                        "D4C_GIVE_REAL_PART_OR_PHANTOM_REPLICA");

                runAdmin(other, "give @s " + D4CSaintCorpse.id(legs));
                D4CCorpseEvents.scan(other);
                helper.assertTrue(other.getInventory().getItem(0).isEmpty()
                                && recipient.getUUID().equals(registry.entry(legs).holder()) && joined.isEmpty(),
                        "D4C_GIVE_DUPLICATE_RULE");
            } finally {
                NeoForge.EVENT_BUS.unregister(witness);
                joined.forEach(Entity::discard);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_admin_give_overflow")
    public static void adminGiveToAFullInventoryDropsARealPart(GameTestHelper helper) {
        enforced(helper, registry -> {
            var legs = D4CAddon.SAINT_CORPSE_LEGS.get();
            var player = D4CCorpseTestPlayers.silent(helper, "d4c-give-full", new Vec3(1.5D, 2.0D, 1.5D));
            for (int slot = 0; slot < player.getInventory().items.size(); slot++) {
                player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            var joined = new ArrayList<ItemEntity>();
            Consumer<EntityJoinLevelEvent> witness = event -> {
                if (event.getLevel() == helper.getLevel() && event.getEntity() instanceof ItemEntity item) {
                    joined.add(item);
                }
            };
            NeoForge.EVENT_BUS.addListener(witness);
            try {
                runAdmin(player, "give @s " + D4CSaintCorpse.id(legs));
                helper.assertValueEqual(joined.size(), 1, "D4C_GIVE_OVERFLOW_COUNT");
                var item = joined.getFirst();
                var entry = registry.entry(legs);
                helper.assertTrue(item.getItem().is(legs) && !item.hasPickUpDelay()
                                && entry.holderKind() == HolderKind.ITEM_ENTITY && item.getUUID().equals(entry.holder())
                                && entry.token().equals(item.getItem().get(D4CSaintCorpse.TOKEN.get())),
                        "D4C_GIVE_OVERFLOW_REAL_DROP");
                player.getInventory().setItem(0, ItemStack.EMPTY);
                item.playerTouch(player);
                D4CCorpseEvents.scan(player);
                helper.assertTrue(player.getInventory().getItem(0).is(legs)
                                && player.getUUID().equals(registry.entry(legs).holder()),
                        "D4C_GIVE_OVERFLOW_PICKUP");
            } finally {
                NeoForge.EVENT_BUS.unregister(witness);
                joined.forEach(Entity::discard);
            }
        });
        helper.succeed();
    }

    private static void runAdmin(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(
                player.createCommandSourceStack().withPermission(2).withSuppressedOutput(), command);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_unique_craft")
    public static void craftingTheCompleteCorpseKeepsTheRegistryRight(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-unique-craft", new Vec3(1.5D, 2.0D, 1.5D));
            D4CCorpseEyeCraftGameTests.completeAtWorkbench(helper, registry, player);
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_unique_love_train")
    public static void loveTrainGivesTheCorpseBackInItsForm(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-unique-lt", new Vec3(1.5D, 2.0D, 1.5D));
            player.getInventory().setItem(0, issueComplete(helper, registry, player));
            D4CCorpseEvents.scan(player);
            UUID before = player.getInventory().getItem(0).get(D4CSaintCorpse.TOKEN.get());
            helper.assertTrue(before != null, "Setup: the complete corpse was not issued");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, player.serverLevel(), player)
                            && registry.completeEntry().state() == State.LOVE_TRAIN,
                    "Love Train did not take the corpse: " + registry.completeEntry().state());
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, player.serverLevel(), player),
                    "Setup: Love Train did not end");
            ItemStack back = player.getInventory().getItem(0);
            UUID after = back.get(D4CSaintCorpse.TOKEN.get());
            helper.assertTrue(back.is(D4CAddon.COMPLETE_SAINT_CORPSE.get()) && after != null
                            && after.equals(registry.completeEntry().token())
                            && registry.completeEntry().state() == State.STACK,
                    "the returned corpse is not the registry's: " + back + " / " + registry.completeEntry().state());
            // the absorbed form
            D4CCorpseEvents.absorb(player, back);
            helper.assertTrue(D4CSaintCorpse.absorbedAll(player), "Setup: the complete corpse was not absorbed");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, player.serverLevel(), player)
                            && D4CSaintCorpse.absorbed(player).isEmpty()
                            && D4CSaintCorpse.parts().size() == 10
                            && D4CSaintCorpse.parts().stream().allMatch(part -> registry.entry(part).state() == State.LOVE_TRAIN),
                    "D4C_EYES_LOVE_TRAIN_TAKES_TEN");
            player.removeEffect(D4CAddon.LOVE_TRAIN);
            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(D4CSaintCorpse.absorbedAll(player)
                            && registry.entry(D4CAddon.SAINT_CORPSE_HEART.get()).state() == State.ABSORBED,
                    "an expired Love Train did not give the absorbed parts back: " + D4CSaintCorpse.absorbed(player));
            player.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_unique_saved")
    public static void theRegistryAndTheBodySurviveASaveAndLoad(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-unique-save", new Vec3(1.5D, 2.0D, 1.5D));
            player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get()));
            player.getInventory().setItem(1, new ItemStack(D4CAddon.SAINT_CORPSE_THORAX.get()));
            player.getInventory().setItem(2, new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()));
            D4CCorpseEvents.scan(player);
            D4CCorpseEvents.absorb(player, player.getInventory().getItem(1));
            var lookup = helper.getLevel().registryAccess();
            D4CCorpseRegistry loaded = registry.roundTrip(lookup);
            for (var part : D4CSaintCorpse.parts()) {
                D4CCorpseRegistry.Entry was = registry.entry(part);
                D4CCorpseRegistry.Entry is = loaded.entry(part);
                helper.assertTrue(was.state() == is.state() && java.util.Objects.equals(was.token(), is.token())
                                && java.util.Objects.equals(was.holder(), is.holder())
                                && java.util.Objects.equals(was.pos(), is.pos()),
                        "the registry changed in a save and load for " + part);
            }
            var tag = player.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            ServerPlayer reloaded = D4CCorpseTestPlayers.silent(helper, "d4c-unique-save2", new Vec3(3.5D, 2.0D, 1.5D));
            reloaded.load(tag);
            helper.assertTrue(D4CSaintCorpse.absorbed(reloaded).contains(D4CSaintCorpse.id(D4CAddon.SAINT_CORPSE_THORAX.get())),
                    "the absorbed thorax was not saved with the player: " + D4CSaintCorpse.absorbed(reloaded));
            ServerPlayer respawned = D4CCorpseTestPlayers.silent(helper, "d4c-unique-clone", new Vec3(5.5D, 2.0D, 1.5D));
            respawned.restoreFrom(player, false);
            helper.assertTrue(D4CSaintCorpse.absorbed(respawned).contains(
                            D4CSaintCorpse.id(D4CAddon.SAINT_CORPSE_THORAX.get())),
                    "the absorbed thorax did not survive death: " + D4CSaintCorpse.absorbed(respawned));
            player.discard();
            reloaded.discard();
            respawned.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_unique_passing")
    public static void twoPlayersPassAPartAndACopyStaysAReplica(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer first = D4CCorpseTestPlayers.silent(helper, "d4c-pass-a", new Vec3(1.5D, 2.0D, 1.5D));
            ServerPlayer second = D4CCorpseTestPlayers.silent(helper, "d4c-pass-b", new Vec3(3.5D, 2.0D, 1.5D));
            first.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_LEGS.get()));
            D4CCorpseEvents.scan(first);
            ItemStack legs = first.getInventory().getItem(0);
            first.getInventory().setItem(0, ItemStack.EMPTY);
            D4CCorpseEvents.scan(first);
            second.getInventory().setItem(0, legs);
            D4CCorpseEvents.scan(second);
            helper.assertTrue(second.getInventory().getItem(0).is(D4CAddon.SAINT_CORPSE_LEGS.get())
                            && second.getUUID().equals(registry.entry(D4CAddon.SAINT_CORPSE_LEGS.get()).holder()),
                    "a passed part did not stay real with its new holder");
            first.getInventory().setItem(0, legs.copy());
            D4CCorpseEvents.scan(first);
            helper.assertTrue(first.getInventory().getItem(0).is(D4CAddon.SAINT_CORPSE_REPLICA.get()),
                    "a copy that reached the first player stayed real");
            first.discard();
            second.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_unique_loot")
    public static void chestLootIssuesOnlyUnassignedParts(GameTestHelper helper) {
        var level = helper.getLevel();
        var tables = level.getServer().reloadableRegistries();
        var chests = List.of(BuiltInLootTables.RUINED_PORTAL, BuiltInLootTables.ANCIENT_CITY,
                BuiltInLootTables.BASTION_TREASURE, BuiltInLootTables.PILLAGER_OUTPOST, BuiltInLootTables.DESERT_PYRAMID,
                BuiltInLootTables.JUNGLE_TEMPLE, BuiltInLootTables.ABANDONED_MINESHAFT).stream()
                .map(tables::getLootTable).toList();
        var pos = new Vec3(1.5D, 2.0D, 1.5D);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, helper.absoluteVec(pos))
                .create(LootContextParamSets.CHEST);
        int free = 0;
        // an issued nothing is an empty stack in the list, which a chest skips
        for (int roll = 0; roll < 2000; roll++) {
            var table = chests.get(roll % chests.size());
            free += (int) table.getRandomItems(params).stream().filter(stack -> isPartLoot(table, stack)).count();
        }
        helper.assertTrue(free > 20, "Setup: uniqueness off, 2000 rolls gave only " + free + " parts");
        enforced(helper, registry -> {
            var opener = D4CCorpseTestPlayers.silent(helper, "LootVault", pos);
            var vault = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, opener.position())
                    .withParameter(LootContextParams.THIS_ENTITY, opener).create(LootContextParamSets.VAULT);
            LootTable rare = tables.getLootTable(BuiltInLootTables.TRIAL_CHAMBERS_REWARD_RARE);
            LootTable palm = tables.getLootTable(DevilPalmPiece.LOOT);
            var sources = new ArrayList<>(chests);
            sources.add(rare);
            sources.add(palm);
            Set<net.minecraft.world.item.Item> issued = new HashSet<>();
            int count = 0;
            for (int roll = 0; roll < 4000; roll++) {
                var table = sources.get(roll % sources.size());
                for (ItemStack stack : table.getRandomItems(table == rare ? vault : params)) {
                    if (!isPartLoot(table, stack)) {
                        continue;
                    }
                    count++;
                    helper.assertTrue(stack.has(D4CSaintCorpse.TOKEN.get()) && registry.activeStack(stack)
                                    && issued.add(stack.getItem()),
                            "the loot issued an untokened or second " + stack);
                }
            }
            helper.assertTrue(count == 10 && issued.contains(D4CAddon.SAINT_CORPSE_LEFT_EYE.get())
                            && issued.contains(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get())
                            && registry.unassigned(helper.getLevel().getGameTime()).isEmpty(),
                    "D4C_EYES_LOOT_ISSUES_TEN_SIDES " + count);
        });
        helper.succeed();
    }

    // A desert pyramid can add the independent rumor map. Keep every other D4C result, including unexpected replicas.
    static boolean isPartLoot(LootTable table, ItemStack stack) {
        return isD4cLoot(stack) && !(BuiltInLootTables.DESERT_PYRAMID.location().equals(table.getLootTableId())
                && stack.is(D4CAddon.DESERT_RUMOR_MAP.get()));
    }

    static boolean isD4cLoot(ItemStack stack) {
        return !stack.isEmpty() && D4CSaintCorpse.id(stack.getItem()).getNamespace().equals(D4CAddon.MOD_ID);
    }

    static ItemStack issueComplete(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player) {
        ItemStack complete = new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get());
        helper.assertTrue(registry.allocateForIssue(complete, false, player), "D4C_EYES_COMPLETE_ISSUE_FIXTURE");
        return complete;
    }

    static ItemEntity drop(GameTestHelper helper, ItemStack stack) {
        Vec3 at = helper.absoluteVec(new Vec3(2.5D, 2.0D, 2.5D));
        ItemEntity item = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, stack);
        item.setNoGravity(true);
        helper.getLevel().addFreshEntity(item);
        return item;
    }
}
