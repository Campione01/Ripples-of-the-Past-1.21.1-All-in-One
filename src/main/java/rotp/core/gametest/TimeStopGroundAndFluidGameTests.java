package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopGroundAndFluidGameTests {
    private static final double EPSILON = 1.0E-5;

    private TimeStopGroundAndFluidGameTests() {}

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void stoppedTimeWalkAndSprintKeepGroundContactAndFriction(GameTestHelper helper) {
        BlockPos floor = new BlockPos(0, 7, 0);
        Player mover = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        Player reference = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        TimeStopState state = state(helper);
        try {
            helper.setBlock(floor, Blocks.STONE);
            helper.setBlock(floor.east(), Blocks.STONE);
            helper.setBlock(floor.east(2), Blocks.STONE);
            landOn(helper, mover, floor, 1);
            landOn(helper, reference, floor, 1);
            // Settle under ordinary travel so both actors enter the comparison with native ground motion.
            for (int i = 0; i < 2; i++) {
                mover.travel(Vec3.ZERO);
                reference.travel(Vec3.ZERO);
            }
            beginStop(helper, state, mover, mover.chunkPosition(), 2);
            helper.assertTrue(TimeStopTravel.gravityOff(mover) && !TimeStopTravel.gravityOff(reference),
                    "The fixture did not isolate the caster's no-gravity permission");

            for (int tick = 0; tick < 7; tick++) {
                boolean sprinting = tick >= 4;
                mover.setSprinting(sprinting);
                reference.setSprinting(sprinting);
                Vec3 input = tick < 2 ? Vec3.ZERO : new Vec3(0.5, 0, 0);
                mover.travel(input);
                reference.travel(input);
                helper.assertTrue(mover.onGround() && mover.isSupportedBy(reference.getOnPos()),
                        "Caster lost native floor contact during ground travel tick " + tick);
                helper.assertTrue(mover.position().distanceTo(reference.position()) < EPSILON,
                        "Ground displacement differed from ordinary walk/sprint at tick " + tick);
                helper.assertTrue(Math.abs(mover.getDeltaMovement().x - reference.getDeltaMovement().x) < EPSILON,
                        "Ground friction differed from ordinary walk/sprint at tick " + tick);
            }
            helper.assertTrue(mover.getX() > helper.absolutePos(floor).getX() + 0.7,
                    "The walk/sprint comparison did not move across the floor");
        }
        finally {
            state.removeInstance(mover.getId());
            mover.discard();
            reference.discard();
            helper.setBlock(floor, Blocks.AIR);
            helper.setBlock(floor.east(), Blocks.AIR);
            helper.setBlock(floor.east(2), Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void stoppedTimeStepCrouchAndJumpTransitionToHoverAtLedge(GameTestHelper helper) {
        BlockPos floor = new BlockPos(0, 7, 0);
        BlockPos step = floor.east().above();
        Player mover = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        TimeStopState state = state(helper);
        try {
            helper.setBlock(floor, Blocks.STONE);
            helper.setBlock(floor.east(), Blocks.STONE);
            helper.setBlock(step, Blocks.STONE_SLAB);
            landOn(helper, mover, floor, 1);
            beginStop(helper, state, mover, mover.chunkPosition(), 2);

            double floorHeight = mover.getY();
            mover.setDeltaMovement(0.55, 0, 0);
            mover.travel(Vec3.ZERO);
            helper.assertTrue(Math.abs(mover.getY() - floorHeight - 0.5) < EPSILON
                            && mover.onGround() && mover.isSupportedBy(helper.absolutePos(step)),
                    "Caster did not step onto the slab with native support");

            double stepHeight = mover.getY();
            mover.setShiftKeyDown(true);
            mover.setDeltaMovement(1.0, 0, 0);
            mover.travel(Vec3.ZERO);
            helper.assertTrue(mover.onGround() && mover.isSupportedBy(helper.absolutePos(step))
                            && Math.abs(mover.getY() - stepHeight) < EPSILON,
                    "Grounded Sneak failed to keep the caster on the slab at the ledge");

            mover.setShiftKeyDown(false);
            mover.setJumping(true);
            mover.setDeltaMovement(Vec3.ZERO);
            mover.aiStep();
            helper.assertTrue(!mover.onGround()
                            && Math.abs(mover.getY() - stepHeight - mover.getAttributeValue(Attributes.JUMP_STRENGTH)) < EPSILON,
                    "Jump did not use native ground takeoff");

            mover.setJumping(false);
            double jumpHeight = mover.getY();
            mover.travel(Vec3.ZERO);
            helper.assertTrue(Math.abs(mover.getY() - jumpHeight) < EPSILON,
                    "The caster did not hover after releasing Jump");

            mover.setShiftKeyDown(true);
            for (int tick = 0; tick < 3 && !mover.onGround(); tick++) {
                mover.travel(Vec3.ZERO);
            }
            helper.assertTrue(mover.onGround() && mover.isSupportedBy(helper.absolutePos(step))
                            && Math.abs(mover.getY() - stepHeight) < EPSILON && mover.fallDistance == 0,
                    "Airborne Sneak did not land on the slab without fall distance");

            mover.setShiftKeyDown(false);
            mover.setDeltaMovement(1.0, 0, 0);
            mover.travel(Vec3.ZERO);
            mover.travel(Vec3.ZERO);
            helper.assertTrue(!mover.onGround() && !mover.isSupportedBy(helper.absolutePos(step))
                            && Math.abs(mover.getY() - stepHeight) < EPSILON,
                    "Walking off the ledge did not enter neutral hover");
        }
        finally {
            state.removeInstance(mover.getId());
            mover.discard();
            helper.setBlock(step, Blocks.AIR);
            helper.setBlock(floor.east(), Blocks.AIR);
            helper.setBlock(floor, Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void stoppedTimeSuppressesNeoForgeCurrentAndKeepsSwimSteering(GameTestHelper helper) {
        BlockPos current = new BlockPos(1, 7, 0);
        Player mover = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        TimeStopState state = state(helper);
        try {
            helper.setBlock(current.west(), Blocks.WATER);
            helper.setBlock(current, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1));
            helper.setBlock(current.east(), Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 3));
            Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(current)).add(0, 0.1, 0);
            mover.moveTo(start.x, start.y, start.z, 0, 0);
            mover.setDeltaMovement(Vec3.ZERO);
            mover.updateFluidHeightAndDoFluidPushing();
            Vec3 currentVelocity = mover.getDeltaMovement();
            helper.assertTrue(currentVelocity.x > 0.004 && mover.isInFluidType(NeoForgeMod.WATER_TYPE.value()),
                    "The native NeoForge fluid path did not find the fixture's flowing water");

            ChunkPos center = mover.chunkPosition();
            beginStop(helper, state, mover, center, 1);
            helper.assertTrue(state.isTimeStopped(mover) && TimeStopTravel.gravityOff(mover),
                    "The current fixture is not in a live no-gravity stop");
            Vec3 initialMotion = new Vec3(0.1, 0, 0.04);
            mover.setDeltaMovement(initialMotion);
            mover.updateFluidHeightAndDoFluidPushing();
            helper.assertTrue(mover.getDeltaMovement().distanceTo(initialMotion) < EPSILON,
                    "NeoForge's active fluid method added a current during the stop");
            helper.assertTrue(mover.isInFluidType(NeoForgeMod.WATER_TYPE.value()),
                    "Suppressing the current also erased fluid contact");

            mover.setDeltaMovement(Vec3.ZERO);
            mover.setSwimming(true);
            mover.travel(new Vec3(0, 0, 1));
            helper.assertTrue(mover.getZ() > start.z + 0.01 && Math.abs(mover.getY() - start.y) < EPSILON,
                    "The caster could not steer horizontally through the water");
            mover.setPos(start);

            state.removeInstance(mover.getId());
            assertCurrent(helper, mover, currentVelocity, "after the stop resumed");
            beginStop(helper, state, mover, new ChunkPos(center.x + 1, center.z), 1);
            helper.assertTrue(!state.isTimeStopped(mover), "The remote stop unexpectedly covered the current");
            assertCurrent(helper, mover, currentVelocity, "outside the active stop's coverage");
        }
        finally {
            state.removeInstance(mover.getId());
            mover.discard();
            helper.setBlock(current.west(), Blocks.AIR);
            helper.setBlock(current, Blocks.AIR);
            helper.setBlock(current.east(), Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void stoppedTimeFallAndLandingCountFromThawHeight(GameTestHelper helper) {
        BlockPos floor = new BlockPos(0, 7, 0);
        Player mover = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        Player reference = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        TimeStopState state = state(helper);
        try {
            helper.setBlock(floor, Blocks.STONE);
            Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(floor)).add(0, 13, 0);
            mover.moveTo(start.x, start.y, start.z, 0, 0);
            beginStop(helper, state, mover, mover.chunkPosition(), 1);
            float startingHealth = mover.getHealth();
            mover.setShiftKeyDown(true);
            for (int tick = 0; tick < 24; tick++) {
                mover.travel(Vec3.ZERO);
                helper.assertTrue(!mover.onGround() && mover.fallDistance == 0,
                        "Stopped-time descent accumulated fall distance before thaw");
            }
            mover.setShiftKeyDown(false);
            mover.travel(Vec3.ZERO);
            Vec3 thaw = mover.position();
            helper.assertTrue(Math.abs(start.y - thaw.y - 6) < EPSILON,
                    "The caster did not descend six blocks and then hover during the stop");
            state.removeInstance(mover.getId());

            reference.moveTo(thaw.x, thaw.y, thaw.z, 0, 0);
            for (int tick = 0; tick < 30 && !mover.onGround(); tick++) {
                mover.travel(Vec3.ZERO);
                reference.travel(Vec3.ZERO);
                helper.assertTrue(Math.abs(mover.getY() - reference.getY()) < EPSILON
                                && Math.abs(mover.fallDistance - reference.fallDistance) < EPSILON,
                        "Native fall after thaw differed from a fall started at the same height");
            }
            helper.assertTrue(mover.onGround() && reference.onGround() && mover.isSupportedBy(helper.absolutePos(floor))
                            && mover.fallDistance == 0 && mover.getHealth() < startingHealth
                            && mover.getHealth() == reference.getHealth(),
                    "The caster did not land with ordinary support and damage measured from the thaw height");
        }
        finally {
            state.removeInstance(mover.getId());
            mover.discard();
            reference.discard();
            helper.setBlock(floor, Blocks.AIR);
        }
        helper.succeed();
    }

    private static void landOn(GameTestHelper helper, Player player, BlockPos support, double blockHeight) {
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(support)).add(0, blockHeight + 0.25, 0);
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.move(MoverType.SELF, new Vec3(0, -0.5, 0));
        helper.assertTrue(player.onGround() && player.isSupportedBy(helper.absolutePos(support)),
                "Native downward movement did not establish the fixture's support");
    }

    private static void assertCurrent(GameTestHelper helper, Player player, Vec3 current, String timing) {
        player.setDeltaMovement(Vec3.ZERO);
        player.updateFluidHeightAndDoFluidPushing();
        helper.assertTrue(player.getDeltaMovement().distanceTo(current) < EPSILON,
                "The ordinary NeoForge current was missing " + timing);
    }

    private static TimeStopState state(GameTestHelper helper) {
        return helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
    }

    private static void beginStop(GameTestHelper helper, TimeStopState state, Player user, ChunkPos center, int range) {
        user.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 100, 0, false, false));
        helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(user.getId(), 100, 100,
                center, range, user.getId(), "time_stop_ground_and_fluid_test")), "Could not start the fixture's stop");
    }
}
