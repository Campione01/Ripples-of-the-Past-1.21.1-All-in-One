package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseHistoryGameTests {
    private D4CCorpseHistoryGameTests() {}

    @GameTest(template = "empty", batch = "d4c_corpse_history_world", timeoutTicks = 45)
    public static void wholeWorldRewindPreservesAbsorbedCorpse(GameTestHelper helper) {
        var scene = new Scene(helper, "whole");
        var result = WorldHistory.openWholeWorld(scene.level.getServer(),
                WholeWorldRequest.of(D4CAddon.id("gametest_corpse_history_world"), null));
        helper.assertTrue(result.opened(), "D4C whole-world history mark was refused: " + result.refusal());
        var session = result.session();
        scene.sessions.add(session);
        helper.runAfterDelay(1, scene::absorbPart);
        helper.runAfterDelay(2, () -> scene.rewind(() -> session.prepareRewind(RewindRequest.EVERYTHING), () -> {}));
        helper.runAfterDelay(3, scene::verify);
    }

    @GameTest(template = "empty", batch = "d4c_corpse_history_chain", timeoutTicks = 55)
    public static void chainRewindPreservesAbsorbedCorpse(GameTestHelper helper) {
        var scene = new Scene(helper, "chain");
        var result = WorldHistory.openChain(scene.level.getServer(),
                ChainRequest.of(D4CAddon.id("gametest_corpse_history_chain"), 6, 2)
                        .withRange(WholeWorldRequest.Range.ALL_LOADED));
        helper.assertTrue(result.opened(), "D4C history chain was refused: " + result.refusal());
        var chain = result.session();
        scene.sessions.add(chain);
        helper.runAfterDelay(5, scene::absorbPart);
        helper.runAfterDelay(9, () -> scene.rewind(() -> chain.prepareRewind(RewindRequest.EVERYTHING), () -> {
            var landing = chain.takeLanding();
            if (landing != null) {
                scene.sessions.add(landing);
            }
        }));
        helper.runAfterDelay(10, scene::verify);
    }

    /** The real rewind replaces online players, so resolve the current player by UUID after it runs. */
    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final UUID owner;
        private final ItemEntity drop;
        private final ItemEntity ordinary;
        private final Item part = D4CAddon.SAINT_CORPSE_SPINE.get();
        private final List<HistorySession> sessions = new ArrayList<>();
        private final D4CCorpseRegistry registry;
        private CompoundTag currentEntry;
        private boolean rewound;

        Scene(GameTestHelper helper, String mode) {
            this.helper = helper;
            level = helper.getLevel();
            var at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
            var seed = D4CCorpseTestPlayers.silent(helper, "d4c-hist-" + mode, new Vec3(2.5, 2.0, 2.5));
            owner = seed.getUUID();
            helper.testInfo.addListener(this);
            var player = level.getServer().getPlayerList().respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
            player.connection.player = player;
            player.teleportTo(level, at.x, at.y, at.z, 0.0F, 0.0F);
            player.setNoGravity(true);
            player.experienceLevel = 1;
            helper.assertTrue(player() == player, "D4C history fixture player was not online");
            registry = D4CCorpseRegistry.get(level.getServer());
            registry.resetForTest();
            D4CCorpseRegistry.setTestEnforcement(true);
            drop = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(part));
            drop.setNoGravity(true);
            drop.setDeltaMovement(Vec3.ZERO);
            drop.setNeverPickUp();
            helper.assertTrue(level.addFreshEntity(drop)
                            && registry.entry(part).state() == D4CCorpseRegistry.State.STACK
                            && drop.getItem().has(D4CSaintCorpse.TOKEN.get()),
                    "D4C history fixture did not register its original corpse drop");
            ordinary = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.STICK));
            ordinary.setNoGravity(true);
            ordinary.setDeltaMovement(Vec3.ZERO);
            ordinary.setNeverPickUp();
            helper.assertTrue(level.addFreshEntity(ordinary), "D4C history fixture could not spawn its ordinary drop");
        }

        private ServerPlayer player() {
            return level.getServer().getPlayerList().getPlayer(owner);
        }

        void absorbPart() {
            ServerPlayer player = player();
            ordinary.discard();
            drop.setNoPickUpDelay();
            drop.playerTouch(player);
            ItemStack picked = player.getInventory().getItem(0);
            helper.assertTrue(drop.isRemoved() && picked.is(part), "D4C history fixture could not pick up its marked part");
            ItemStack result = D4CCorpseEvents.absorb(player, picked);
            player.getInventory().setItem(0, result);
            player.experienceLevel = 2;
            var entry = registry.entry(part);
            helper.assertTrue(result.isEmpty() && entry.state() == D4CCorpseRegistry.State.ABSORBED
                            && owner.equals(entry.holder()) && D4CSaintCorpse.absorbed(player).contains(D4CSaintCorpse.id(part)),
                    "D4C history fixture could not absorb its marked part");
            currentEntry = entry.save();
        }

        void rewind(Supplier<RewindTransaction> prepare, Runnable after) {
            helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
                var transaction = prepare.get();
                rewound = transaction.ready() && transaction.run();
                if (rewound) {
                    after.run();
                }
            }), "D4C rewind was not queued at the world-history safe point");
        }

        void verify() {
            ServerPlayer current = player();
            helper.assertTrue(rewound && current != null && current.experienceLevel == 1,
                    "The rewind did not restore ordinary player state");
            var liveRegistry = D4CCorpseRegistry.get(level.getServer());
            boolean registryCurrent = liveRegistry == registry && liveRegistry.entry(part).save().equals(currentEntry);
            boolean absorbedCurrent = D4CSaintCorpse.absorbed(current).equals(Set.of(D4CSaintCorpse.id(part)));
            helper.assertTrue(registryCurrent && absorbedCurrent,
                    "D4C rewind rolled back the corpse registry or absorbed attachment: registryCurrent="
                            + registryCurrent + ", absorbedCurrent=" + absorbedCurrent);
            helper.assertTrue(level.getEntity(ordinary.getUUID()) instanceof ItemEntity item && item.getItem().is(Items.STICK),
                    "The rewind did not restore the ordinary drop control");
            // The core leaves stand_proof drops at their current state, including when already consumed.
            helper.assertTrue(level.getEntity(drop.getUUID()) == null
                            && level.getEntitiesOfClass(ItemEntity.class, new AABB(drop.position(), drop.position()).inflate(4),
                                    entity -> entity.getItem().is(part)).isEmpty()
                            && !current.getInventory().contains(new ItemStack(part)),
                    "D4C rewind produced a second authentic corpse");
            helper.succeed();
        }

        private void cleanUp() {
            sessions.forEach(HistorySession::close);
            D4CCorpseRegistry.setTestEnforcement(false);
            var player = player();
            if (player != null) {
                level.getServer().getPlayerList().remove(player);
            }
            discardDrop(drop);
            discardDrop(ordinary);
            D4CCorpseRegistry.get(level.getServer()).resetForTest();
            D4CCorpseTestPlayers.discardCreated();
        }

        private void discardDrop(ItemEntity saved) {
            if (saved != null && level.getEntity(saved.getUUID()) instanceof ItemEntity item) {
                item.discard();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { cleanUp(); }
    }
}
