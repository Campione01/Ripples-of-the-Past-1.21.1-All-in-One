package rotp.addons.twoh.overwrite.conversion.relations;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.StartAttacking;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.impl.powers.vampirism.VampirismUtil;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mixin.vampirism.NearestAttackableTargetGoalAccessor;
import rotp.core.mixin.vampirism.TargetingConditionsAccessor;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphRelationGameTests {
    private static final String BATCH = "twohMorphRelations";

    private MorphRelationGameTests() {}

    @GameTest(template = "empty", batch = "twohMorphAlliedTargets")
    public static void alliedUndeadAndRaidersRefuseAnUnprovokedTarget(GameTestHelper helper) {
        var scene = new Scene(helper);
        var zombie = scene.mob(EntityType.ZOMBIE, 4, 3);
        var pillager = scene.mob(EntityType.PILLAGER, 4, 5);
        var piglin = scene.brainMobInFixtureChunk(EntityType.PIGLIN, 5, 5);
        scene.form(EntityType.SKELETON);
        zombie.setTarget(scene.player);
        helper.assertTrue(zombie.getTarget() == null, "Allied undead accepted an unprovoked target");
        scene.form(EntityType.EVOKER);
        pillager.setTarget(scene.player);
        helper.assertTrue(pillager.getTarget() == null, "Raider form did not ally with another raider");
        scene.form(EntityType.PIGLIN_BRUTE);
        piglin.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, scene.player);
        helper.assertTrue(piglin.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, scene.player),
                "The Piglin did not receive the stale attack target");

        helper.startSequence().thenWaitUntil(() ->
                assertBrainAvoidsAlly(helper, piglin, scene.player, "Piglin brain kept its allied Piglin Brute target"))
                .thenExecute(() -> {
                    // Exercise both outcomes of the native behavior even if a sensor has already chosen another target.
                    piglin.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
                    helper.assertFalse(StartAttacking.<Piglin>create(ignored -> Optional.of(scene.player))
                                    .tryStart(scene.level, piglin, scene.level.getGameTime()),
                            "Native Piglin behavior reacquired an unprovoking ally");
                    var stranger = new Scene(helper);
                    stranger.player.setPos(helper.absoluteVec(new Vec3(6.5, 2, 5.5)));
                    helper.assertTrue(StartAttacking.<Piglin>create(ignored -> Optional.of(stranger.player))
                                    .tryStart(scene.level, piglin, scene.level.getGameTime())
                                    && piglin.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, stranger.player),
                            "The Piglin did not acquire the eligible non-allied target");
                    assertBrainAvoidsAlly(helper, piglin, scene.player, "Piglin brain kept its allied Piglin Brute target");
                    piglin.discard();
                }).thenExecute(() -> {
                    var hoglin = scene.brainMobInFixtureChunk(EntityType.HOGLIN, 5, 5);
                    scene.form(EntityType.HOGLIN);
                    hoglin.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, scene.player);
                    helper.assertTrue(hoglin.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, scene.player),
                            "The Hoglin did not receive the stale attack target");
                    helper.startSequence().thenWaitUntil(() ->
                            assertBrainAvoidsAlly(helper, hoglin, scene.player, "Hoglin brain kept its allied Hoglin-form target"))
                            .thenExecute(() -> {
                                helper.assertTrue(ConversionMorphs.clear(scene.player), "Fixture did not clear the form");
                                zombie.setTarget(scene.player);
                                helper.assertTrue(zombie.getTarget() == scene.player, "Human remained allied after the form ended");
                            }).thenSucceed();
                });
    }

    private static void assertBrainAvoidsAlly(GameTestHelper helper, Mob mob, ServerPlayer ally, String message) {
        helper.assertTrue(mob.isAddedToLevel() && mob.isAlive(), "Native Brain fixture disappeared");
        helper.assertFalse(mob.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, ally), message);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 145)
    public static void hostileMorphAttractsNativeWolfAndPiglinTargets(GameTestHelper helper) {
        var scene = new Scene(helper);
        var wolf = scene.mob(EntityType.WOLF, 5, 3);
        scene.form(EntityType.SHEEP);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(wolf.getTarget() == scene.player,
                "Hostile morph did not acquire a native wolf target")).thenExecute(() -> {
            wolf.discard();
            var piglin = scene.mob(EntityType.PIGLIN, 5, 3);
            scene.player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            scene.form(EntityType.HOGLIN);
            helper.succeedWhen(() -> helper.assertTrue(piglin.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, scene.player),
                    "Hostile Hoglin form did not acquire a Piglin brain target through gold"));
        });
    }

    @GameTest(template = "empty", batch = "twohMorphFlee", timeoutTicks = 220)
    public static void fleeMorphStartsANativeGoalAndVillagerPanic(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.floor();
        var creeper = scene.mob(EntityType.CREEPER, 5, 3);
        scene.form(EntityType.CAT);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
                creeper.goalSelector.getAvailableGoals().stream().filter(WrappedGoal::isRunning)
                        .map(WrappedGoal::getGoal).anyMatch(goal -> goal.getClass().getEnclosingClass() == MorphRelationGoals.class),
                "Flee-from form did not start its native avoidance goal")).thenExecute(() -> {
            creeper.discard();
            var villager = scene.mob(EntityType.VILLAGER, 5, 3);
            scene.form(EntityType.ZOMBIE);
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(villager.getBrain().isActive(Activity.PANIC),
                    "Zombie form did not make a villager enter native PANIC")).thenExecute(() -> {
                villager.discard();
                scene.form(EntityType.CAT);
                var phantom = scene.mob(EntityType.PHANTOM, 5, 3);
                double initial = phantom.distanceToSqr(scene.player);
                helper.succeedWhen(() -> helper.assertTrue(phantom.distanceToSqr(scene.player) > initial + 3
                        && phantom.goalSelector.getAvailableGoals().stream().anyMatch(wrapped -> wrapped.isRunning()
                                && wrapped.getGoal().getClass().getEnclosingClass() == MorphRelationGoals.class),
                        "Cat form did not make a phantom fly away"));
            });
        });
    }

    @GameTest(template = "empty", batch = "twohMorphNobody", timeoutTicks = 260)
    public static void nobodyIsLookedAtUntilSomebodyTransforms(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.floor();
        var creeper = scene.mob(EntityType.CREEPER, 5, 3);
        for (Mob mob : List.of(creeper, scene.mob(EntityType.SPIDER, 5, 5), scene.mob(EntityType.PHANTOM, 4, 5))) {
            // Their own hunt for players would end the scene before the form is taken.
            mob.targetSelector.removeAllGoals(goal -> goal.getClass().getEnclosingClass() != MorphRelationGoals.class);
        }
        scene.brainMobInFixtureChunk(EntityType.VILLAGER, 5, 5);
        scene.brainMobInFixtureChunk(EntityType.FROG, 4, 4);
        // Longer than the interval of every goal and every brain scan.
        helper.startSequence().thenExecuteAfter(2, scene.player.looks::clear).thenExecuteAfter(40, () -> {
            helper.assertTrue(scene.player.looks.isEmpty(),
                    "While nobody was transformed the creatures looked at the player: " + scene.player.looks);
            scene.form(EntityType.CAT);
        }).thenWaitUntil(() -> helper.assertTrue(avoids(creeper), "The creeper that was there first did not flee from the cat form"))
                .thenExecute(() -> ConversionMorphs.clear(scene.player))
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(!avoids(creeper), "The creeper went on fleeing from the player's own form");
                    scene.player.looks.clear();
                }).thenExecuteAfter(40, () -> helper.assertTrue(scene.player.looks.isEmpty(),
                        "After the form ended the creatures looked at the player: " + scene.player.looks)).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twohMorphEnds", timeoutTicks = 160)
    public static void aVillagerCalmsDownAtOnceWhenTheLastFormEnds(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.floor();
        var brain = scene.brainMobInFixtureChunk(EntityType.VILLAGER, 5, 3).getBrain();
        scene.form(EntityType.ZOMBIE);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
                brain.isMemoryValue(MemoryModuleType.NEAREST_HOSTILE, scene.player), "The zombie form did not alarm the villager"))
                .thenExecute(() -> ConversionMorphs.clear(scene.player))
                .thenExecuteAfter(5, () -> helper.assertFalse(
                        brain.isMemoryValue(MemoryModuleType.NEAREST_HOSTILE, scene.player),
                        "The villager still fears the player's own form")).thenSucceed();
    }

    private static boolean avoids(Mob mob) {
        return mob.goalSelector.getAvailableGoals().stream().filter(WrappedGoal::isRunning)
                .anyMatch(wrapped -> wrapped.getGoal().getClass().getEnclosingClass() == MorphRelationGoals.class);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void zombieDisguiseAndMorphUseTheSameAllyDecision(GameTestHelper helper) {
        var scene = new Scene(helper);
        var zombie = scene.mob(EntityType.ZOMBIE, 4, 3);
        PowerClass.PLAYER_POWER.attachGet(scene.player).setPowerType(ModPlayerPowers.ZOMBIE.get());
        var disguise = PlayerPower.getPowerData(scene.player, ModPlayerPowers.ZOMBIE).orElseThrow();
        disguise.setDisguiseEnabled(true, scene.player);
        zombie.setTarget(scene.player);
        helper.assertTrue(zombie.getTarget() == null, "Zombie disguise did not use the morph ally refusal");
        scene.form(EntityType.SKELETON);
        disguise.setDisguiseEnabled(false, scene.player);
        zombie.setTarget(scene.player);
        helper.assertTrue(zombie.getTarget() == null, "Turning disguise off also disabled the active form alliance");
        ConversionMorphs.clear(scene.player);
        zombie.setTarget(scene.player);
        helper.assertTrue(zombie.getTarget() == scene.player, "Ally refusal survived clearing both sources");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void morphIronGolemAggroUsesTheCoreWeaknessAndSuppression(GameTestHelper helper) {
        var scene = new Scene(helper);
        var golem = scene.mob(EntityType.IRON_GOLEM, 5, 3);
        scene.form(EntityType.ZOMBIE);
        helper.assertTrue(VampirismUtil.hasIronGolemWeakness(scene.player),
                "Zombie morph must expose the existing iron-golem weakness");
        var targetFilter = golem.targetSelector.getAvailableGoals().stream()
                .map(WrappedGoal::getGoal)
                .filter(NearestAttackableTargetGoalAccessor.class::isInstance)
                .map(NearestAttackableTargetGoalAccessor.class::cast)
                .map(NearestAttackableTargetGoalAccessor::jojo_ripples$getTargetConditions)
                .map(conditions -> ((TargetingConditionsAccessor) conditions).jojo_ripples$getSelector())
                .filter(Objects::nonNull)
                .filter(selector -> selector.test(scene.player))
                .findFirst().orElseThrow();
        helper.assertTrue(EntityWeaknesses.setSuppression(scene.player, CoreWeaknesses.IRON_GOLEM_AGGRO, CoreWeaknesses.FULL),
                "C13 could not suppress the same iron-golem weakness on a morphed player");
        helper.assertTrue(!targetFilter.test(scene.player), "The native iron-golem goal ignored C13 suppression");
        helper.assertTrue(MorphRelations.relation(golem, scene.player) == MorphRelations.Relation.NEUTRAL,
                "Morph relation ignored the core iron-golem suppression");
        EntityWeaknesses.clearSuppression(scene.player, CoreWeaknesses.IRON_GOLEM_AGGRO);
        helper.assertTrue(targetFilter.test(scene.player)
                        && MorphRelations.relation(golem, scene.player) == MorphRelations.Relation.HOSTILE,
                "Restoring the weakness did not restore native targeting and the morph relation");
        helper.succeed();
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final List<Mob> mobs = new ArrayList<>();
        private final EmbeddedChannel channel;
        private final WatchedPlayer player;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            var identity = UUID.randomUUID();
            var info = ClientInformation.createDefault();
            var profile = new GameProfile(identity, "morph" + identity.toString().substring(0, 8));
            player = new WatchedPlayer(level, profile, info);
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            NetworkRegistry.configureMockConnection(transport);
            level.getServer().getPlayerList().placeNewPlayer(transport, player,
                    new CommonListenerCookie(profile, 0, info, false, ConnectionType.NEOFORGE));
            TwohTestIsolation.of(helper).guard(player);
            helper.testInfo.addListener(this);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.setPos(helper.absoluteVec(new Vec3(2.5, 2, 3.5)));
        }

        void floor() {
            for (int x = -7; x <= 14; x++) {
                for (int z = -6; z <= 12; z++) {
                    var pos = helper.absolutePos(new BlockPos(x, 1, z));
                    if (level.getBlockState(pos).isAir()) {
                        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                    }
                }
            }
        }

        <T extends Mob> T mob(EntityType<T> type, int x, int z) {
            return mobAt(type, helper.absoluteVec(new Vec3(x + 0.5, 2, z + 0.5)));
        }

        <T extends Mob> T brainMobInFixtureChunk(EntityType<T> type, int x, int z) {
            // The empty structure forces only its own chunk. A local offset can cross its edge.
            var chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
            var pos = helper.absoluteVec(new Vec3(x + 0.5, 2, z + 0.5));
            return mobAt(type, new Vec3(Mth.clamp(pos.x, chunk.getMinBlockX() + 0.5, chunk.getMaxBlockX() + 0.5),
                    pos.y, Mth.clamp(pos.z, chunk.getMinBlockZ() + 0.5, chunk.getMaxBlockZ() + 0.5)));
        }

        private <T extends Mob> T mobAt(EntityType<T> type, Vec3 pos) {
            var mob = Objects.requireNonNull(type.create(level));
            mob.moveTo(pos.x, pos.y, pos.z, 0, 0);
            mob.setNoGravity(false);
            mobs.add(mob);
            helper.assertTrue(level.addFreshEntity(mob), "Could not add the native AI fixture");
            TwohTestIsolation.of(helper).allow(mob);
            return mob;
        }

        void form(EntityType<?> type) {
            helper.assertTrue(ConversionMorphs.apply(player, type, false), "Could not apply form " + EntityType.getKey(type));
        }

        private void close() {
            try {
                mobs.forEach(Mob::discard);
                ConversionMorphs.clear(player);
                level.getServer().getPlayerList().remove(player);
            } finally {
                channel.finishAndReleaseAll();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }

    /** Counts how often the goals and brain behaviours of this package consider the player. */
    private static final class WatchedPlayer extends ServerPlayer {
        private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
        private final Map<String, Integer> looks = new TreeMap<>();

        private WatchedPlayer(ServerLevel level, GameProfile profile, ClientInformation information) {
            super(level.getServer(), level, profile, information);
        }

        @Override
        public boolean isCreative() {
            Class<?> caller = WALKER.getCallerClass();
            if (caller.getPackage() == MorphRelations.class.getPackage()) {
                looks.merge(caller.getSimpleName(), 1, Integer::sum);
            }
            return super.isCreative();
        }
    }
}

