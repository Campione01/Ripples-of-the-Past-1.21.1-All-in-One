package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomTimeImmunityGameTests {
    private static final long REWIND_OFFSET = 143L;
    private static final Vec3 MOVED = new Vec3(0.0D, 0.0D, 1.0D);
    private static Scene activeScene;
    private static boolean rulesRegistered;

    private MandomTimeImmunityGameTests() {}

    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID,
            batch = "mandom_c5_rewind_immunity", timeoutTicks = 220)
    public static void rewindImmunityUsesThePointOfEachMutation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        if (level.getGameTime() % 20L != 0L) {
            helper.runAfterDelay(1, () -> rewindImmunityUsesThePointOfEachMutation(helper));
            return;
        }
        registerRules();
        Scene scene = new Scene(helper);
        activeScene = scene;
        scene.run(() -> {
            scene.setUp();
            helper.runAfterDelay(130, () -> scene.run(() -> {
                scene.changeTargets();
                helper.runAfterDelay(REWIND_OFFSET - 130L, () -> {
                    try {
                        scene.rewindAndVerify();
                    }
                    finally {
                        scene.close();
                    }
                    helper.succeed();
                });
            }));
        });
    }

    private static void registerRules() {
        if (rulesRegistered) {
            return;
        }
        rulesRegistered = true;
        var key = MandomAddon.id("gametest_c5_rewind_immunity");
        LevelTimeRates.register(key, (level, channel) -> activeScene != null && level == activeScene.level
                && channel == LevelTimeRates.Channel.TIME ? 4.0F : LevelTimeRates.NO_RATE);
        TimeImmunities.register(key, (entity, question, point, rewinder) -> activeScene != null
                && question == TimeImmunities.Question.EXEMPT_FROM_REWIND && activeScene.rewinds(rewinder)
                && activeScene.exemptsLive(entity, point));
        TimeImmunities.registerRewindEntities(key, (level, id, point, rewinder) -> activeScene != null
                && level == activeScene.level && point == activeScene.worldSample && activeScene.rewinds(rewinder)
                && activeScene.removedExempt != null && id.equals(activeScene.removedExempt.getUUID()));
        TimeImmunities.registerRewindBlocks(key, (level, pos, point, rewinder) -> activeScene != null
                && level == activeScene.level && point == activeScene.worldCutoff && activeScene.rewinds(rewinder)
                && pos.equals(activeScene.exemptBlock));
        NeoForge.EVENT_BUS.addListener((RewindAppliedEvent event) -> {
            if (activeScene != null && event.getRewinder() == activeScene.user
                    && event.getSource().equals(MandomAddon.id("time_rewind"))) {
                activeScene.rewindEvent = event;
            }
        });
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final long userSample;
        private final long worldSample;
        private final long worldCutoff;
        private final BlockPos exemptBlock;
        private final BlockPos ordinaryBlock;
        private final List<Entity> entities = new ArrayList<>();
        private FakePlayer user;
        private Cow liveExempt;
        private Cow liveOrdinary;
        private Cow removedExempt;
        private Cow removedOrdinary;
        private Cow newExempt;
        private Cow newOrdinary;
        private Vec3 userAt;
        private Vec3 liveExemptAt;
        private Vec3 liveOrdinaryAt;
        private RewindAppliedEvent rewindEvent;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            long start = level.getGameTime();
            // Both clocks now have an exact sample, including between the old 20- and 5-tick boundaries.
            userSample = start + 23L;
            worldSample = start + 113L;
            worldCutoff = start + 113L;
            exemptBlock = helper.absolutePos(new BlockPos(1, 3, 1));
            ordinaryBlock = helper.absolutePos(new BlockPos(2, 3, 1));
        }

        private void setUp() {
            MandomRewindService.clear(level.getServer());
            user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomImmunity"));
            entities.add(user);
            userAt = helper.absoluteVec(new Vec3(1.5D, 2.0D, 2.5D));
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(userAt);
            level.addNewPlayer(user);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(user), "setup: the user has no Mandom");
            liveExempt = cow(3.5D, 2.5D);
            liveOrdinary = cow(5.5D, 2.5D);
            liveExemptAt = liveExempt.position();
            liveOrdinaryAt = liveOrdinary.position();
            removedExempt = cow(3.5D, 5.5D);
            removedOrdinary = cow(5.5D, 5.5D);
            level.setBlock(exemptBlock, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(ordinaryBlock, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }

        private Cow cow(double x, double z) {
            Cow cow = EntityType.COW.create(level);
            helper.assertTrue(cow != null, "setup: could not create a cow");
            cow.setPos(helper.absoluteVec(new Vec3(x, 2.0D, z)));
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.setInvulnerable(true);
            cow.setPersistenceRequired();
            helper.assertTrue(level.addFreshEntity(cow), "setup: could not add a cow");
            entities.add(cow);
            return cow;
        }

        private void changeTargets() {
            removedExempt.discard();
            removedOrdinary.discard();
            newExempt = cow(3.5D, 8.5D);
            newOrdinary = cow(5.5D, 8.5D);
            level.setBlock(exemptBlock, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(ordinaryBlock, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        }

        private boolean rewinds(TimeImmunities.Rewinder rewinder) {
            return rewinder.source().equals(MandomAddon.id("time_rewind")) && user != null
                    && user.getUUID().equals(rewinder.user());
        }

        private boolean exemptsLive(Entity entity, long point) {
            return entity == user && point == userSample
                    || entity == liveExempt && point == worldSample
                    || entity == newExempt && point == worldCutoff;
        }

        private void rewindAndVerify() {
            helper.assertTrue(level.getGameTime() == worldCutoff + 30L, "setup: missed the rewind tick");
            user.setPos(userAt.add(MOVED));
            liveExempt.setPos(liveExemptAt.add(MOVED));
            liveOrdinary.setPos(liveOrdinaryAt.add(MOVED));
            helper.assertTrue(level.getEntity(removedExempt.getUUID()) == null
                    && level.getEntity(removedOrdinary.getUUID()) == null, "setup: a removed cow is still in the level");
            var result = MandomRewindService.rewind(level, user, null);
            helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);

            helper.assertTrue(liveOrdinary.position().distanceToSqr(liveOrdinaryAt) < 1.0E-8D
                    && level.getEntity(removedOrdinary.getUUID()) != null && newOrdinary.isRemoved()
                    && level.getBlockState(ordinaryBlock).is(Blocks.STONE), "The ordinary targets did not all rewind");
            List<String> failures = new ArrayList<>();
            if (user.position().distanceToSqr(userAt.add(MOVED)) >= 1.0E-8D) {
                failures.add("subjective caster snapshot ignored");
            }
            if (liveExempt.position().distanceToSqr(liveExemptAt.add(MOVED)) >= 1.0E-8D) {
                failures.add("world entity snapshot ignored");
            }
            if (level.getEntity(removedExempt.getUUID()) != null) {
                failures.add("removed UUID recreated");
            }
            if (newExempt.isRemoved()) {
                failures.add("entity born after the cutoff deleted");
            }
            if (!level.getBlockState(exemptBlock).is(Blocks.GOLD_BLOCK)) {
                failures.add("exempt block restored");
            }
            if (rewindEvent == null || !rewindEvent.isExcluded(user) || !rewindEvent.isExcluded(liveExempt)
                    || !rewindEvent.isExcluded(removedExempt) || !rewindEvent.isExcluded(newExempt)
                    || rewindEvent.isExcluded(liveOrdinary) || rewindEvent.isExcluded(removedOrdinary)
                    || rewindEvent.isExcluded(newOrdinary)) {
                failures.add("rewind event lost the exempt UUID set");
            }
            helper.assertTrue(failures.isEmpty(), String.join(", ", failures));
        }

        private void run(Runnable action) {
            try {
                action.run();
            }
            catch (RuntimeException | Error exception) {
                close();
                throw exception;
            }
        }

        private void close() {
            activeScene = null;
            for (Entity entity : entities) {
                Entity present = level.getEntity(entity.getUUID());
                if (present != null) {
                    present.discard();
                }
            }
            MandomRewindService.clear(level.getServer());
            level.setBlock(exemptBlock, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(ordinaryBlock, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }
}
