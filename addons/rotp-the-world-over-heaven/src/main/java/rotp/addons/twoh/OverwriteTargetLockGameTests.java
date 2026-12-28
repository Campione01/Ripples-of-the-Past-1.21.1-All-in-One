package rotp.addons.twoh;

import java.util.List;
import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteTargetLockGameTests {
    private static final double REACH = 2.0;

    private OverwriteTargetLockGameTests() {}

    @GameTest(template = "empty", batch = "twohObjectTargetLock")
    public static void o43LockedBlockAndFrontUseSavedFaceAndCurrentStandBox(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var player = new TwohMockPlayer(helper);
        StandEntity stand = summon(helper, player);
        BlockPos position = helper.absolutePos(BlockPos.ZERO).offset(8, 12, 0);
        BlockPos front = position.west();
        var oldAnchor = level.getBlockState(position);
        var oldFront = level.getBlockState(front);
        Vec3 hit = Vec3.atCenterOf(position).add(-0.5, -0.3, 0);
        try {
            level.setBlockAndUpdate(position, Blocks.OAK_LOG.defaultBlockState());
            level.setBlockAndUpdate(front, Blocks.AIR.defaultBlockState());
            placeEye(stand, hit.add(-2.1 - stand.getBbWidth() / 2, 0, 0), -90);
            var far = OverwriteTargetLock.capture(level, player, stand);
            helper.assertTrue(far != null && !far.initialHitInReach(REACH) && far.initialHitInReach(4),
                    "Initial object reach did not honor the selected hit distance and current limit");

            placeEye(stand, hit.add(-1.9 - stand.getBbWidth() / 2, 0, 0), -90);
            var lock = OverwriteTargetLock.capture(level, player, stand);
            helper.assertTrue(lock != null && lock.initialHitInReach(REACH) && lock.selection().kind() == CrosshairKind.BLOCK
                    && lock.dimension().equals(level.dimension()) && position.equals(lock.selection().position())
                    && lock.selection().face() == Direction.WEST && front.equals(lock.front()),
                    "The lock did not retain the selected block identity and adjacent west cell");

            // A later release must not pick anything underneath this new look direction.
            placeEye(stand, hit.add(-11.9 - stand.getBbWidth() / 2, 0, 0), 90);
            var away = lock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH);
            double expected = OverwriteReach.distance(stand.getBoundingBox(), new AABB(position));
            helper.assertTrue(away.code() == Code.OUT_OF_REACH && away.present()
                    && position.equals(away.position()) && Math.abs(away.distance() - expected) < 0.0001
                    && away.status(null, List.of()).present() && away.status(null, List.of()).distance() == away.distance(),
                    "The locked block did not report the live reach distance");

            placeEye(stand, hit.add(-1.9 - stand.getBbWidth() / 2, 0, 0), 90);
            level.setBlockAndUpdate(position, Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            var returned = lock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH);
            var empty = lock.revalidate(level, stand, TargetKind.CROSSHAIR_FRONT, REACH);
            helper.assertTrue(returned.code() == Code.OK && position.equals(returned.position())
                    && returned.state().getValue(RotatedPillarBlock.AXIS) == Direction.Axis.X
                    && empty.code() == Code.OK && front.equals(empty.position()),
                    "The original lock failed after returning or reset the saved front position");
            helper.assertTrue(OverwriteTargetLock.capture(level, player, null) == null
                    && lock.revalidate(level, null, TargetKind.CROSSHAIR, REACH).code() == Code.DISABLED,
                    "A missing Stand allowed a new or existing lock to act");

            level.setBlockAndUpdate(front, Blocks.STONE.defaultBlockState());
            helper.assertTrue(lock.revalidate(level, stand, TargetKind.CROSSHAIR_FRONT, REACH).code() == Code.TARGET_LOST,
                    "The locked front cell accepted an occupied position");
            level.setBlockAndUpdate(position, Blocks.GOLD_BLOCK.defaultBlockState());
            var changed = lock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH);
            helper.assertTrue(changed.code() == Code.TARGET_LOST && !changed.status(null, List.of()).present(),
                    "A replacement block was treated as the original lock");
        } finally {
            level.setBlockAndUpdate(front, oldFront);
            level.setBlockAndUpdate(position, oldAnchor);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohObjectTargetLock")
    public static void o43FlowingFluidLockUsesExactLoadedDimensionAndType(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var player = new TwohMockPlayer(helper);
        StandEntity stand = summon(helper, player);
        BlockPos position = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
        BlockPos wall = position.east(2);
        var oldFluid = level.getBlockState(position);
        var oldWall = level.getBlockState(wall);
        Vec3 eye = Vec3.atCenterOf(position).add(-2.3, -0.3, 0);
        try {
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(position, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 4));
            placeEye(stand, eye, -90);
            var lock = OverwriteTargetLock.capture(level, player, stand);
            var flowingWater = ResourceLocation.withDefaultNamespace("flowing_water");
            helper.assertTrue(lock != null && lock.selection().kind() == CrosshairKind.FLUID
                    && position.equals(lock.selection().position()) && lock.selection().face() == Direction.WEST
                    && flowingWater.equals(lock.selection().type()),
                    "The lock lost the flowing fluid's type or face");

            level.setBlockAndUpdate(position, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 2));
            helper.assertTrue(lock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH).code() == Code.OK,
                    "A property change within the same fluid type invalidated the lock");
            var otherDimension = new OverwriteTargetLock(Level.NETHER, lock.selection(), lock.front());
            helper.assertTrue(otherDimension.revalidate(level, stand, TargetKind.CROSSHAIR, REACH).code() == Code.TARGET_LOST,
                    "Matching coordinates in another dimension were accepted");

            BlockPos unloaded = new BlockPos(24_000_000, position.getY(), 24_000_000);
            helper.assertTrue(!level.hasChunkAt(unloaded), "The unloaded-cell fixture unexpectedly has a chunk");
            var elsewhere = new OverwriteReach.Target(CrosshairKind.FLUID, flowingWater, unloaded, Direction.WEST,
                    null, Vec3.atCenterOf(unloaded), lock.selection().distance());
            var unloadedLock = new OverwriteTargetLock(level.dimension(), elsewhere, null);
            helper.assertTrue(unloadedLock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH).code() == Code.TARGET_LOST
                    && !level.hasChunkAt(unloaded), "Revalidating a missing chunk loaded or accepted it");

            level.setBlockAndUpdate(position, Blocks.WATER.defaultBlockState());
            helper.assertTrue(lock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH).code() == Code.TARGET_LOST,
                    "A water source was substituted for a locked flowing fluid");
        } finally {
            level.setBlockAndUpdate(position, oldFluid);
            level.setBlockAndUpdate(wall, oldWall);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohObjectTargetLock")
    public static void o43EntityLockFollowsTheOriginalBoxWithoutRetargeting(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var player = new TwohMockPlayer(helper);
        StandEntity stand = summon(helper, player);
        var original = Objects.requireNonNull(EntityType.ARMOR_STAND.create(level));
        var replacement = Objects.requireNonNull(EntityType.ARMOR_STAND.create(level));
        Vec3 eye = helper.absoluteVec(new Vec3(3.5, 12.2, 1.5));
        Vec3 foot = eye.add(1.7, -0.7, 0);
        try {
            placeEye(stand, eye, -90);
            original.setPos(foot);
            helper.assertTrue(level.addFreshEntity(original), "The original object did not spawn");
            var lock = OverwriteTargetLock.capture(level, player, stand);
            helper.assertTrue(lock != null && lock.selection().kind() == CrosshairKind.ENTITY
                    && original.getUUID().equals(lock.selection().entity()) && lock.front() == null,
                    "The object entity was not locked by UUID without a front cell");
            helper.assertTrue(lock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH).code() == Code.OK,
                    "The original object's box was initially out of reach");

            original.setPos(foot.add(0, 0, 5));
            replacement.setPos(foot);
            helper.assertTrue(level.addFreshEntity(replacement), "The replacement object did not spawn");
            var moved = lock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH);
            double expected = OverwriteReach.distance(stand.getBoundingBox(), original.getBoundingBox());
            helper.assertTrue(moved.code() == Code.OUT_OF_REACH && moved.entity() == original
                    && Math.abs(moved.distance() - expected) < 0.0001,
                    "The lock did not measure the original entity's moved bounding box");

            original.discard();
            helper.assertTrue(lock.revalidate(level, stand, TargetKind.CROSSHAIR, REACH).code() == Code.TARGET_LOST,
                    "The live replacement was substituted for the discarded UUID");
        } finally {
            original.discard();
            replacement.discard();
        }
        helper.succeed();
    }

    private static StandEntity summon(GameTestHelper helper, TwohMockPlayer player) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "Could not summon the test Stand");
        StandEntity stand = power.getSummonedStandEntity();
        stand.setManuallyControlled(true);
        return stand;
    }

    private static void placeEye(Entity entity, Vec3 eye, float yaw) {
        entity.setPos(eye.subtract(0, entity.getEyeHeight(), 0));
        entity.setXRot(0);
        entity.setYRot(yaw);
        entity.setYHeadRot(yaw);
    }
}
