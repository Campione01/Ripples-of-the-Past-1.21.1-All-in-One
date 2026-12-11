package rotp.addons.twoh.blackhole;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleAimGameTests {
    private BlackHoleAimGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleAim")
    public static void blackHoleAimStopsAtSolidColliderAndIgnoresWater(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = eyePosition(helper);
        ArmorStand caster = aimingCaster(level, eye);
        BlockPos water = BlockPos.containing(eye.add(2, 0, 0));
        BlockPos wall = BlockPos.containing(eye.add(7, 0, 0));
        var previousWater = level.getBlockState(water);
        var previousWall = level.getBlockState(wall);
        try {
            level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            var target = BlackHoleAim.compute(level, caster, null, 1.0F);
            helper.assertTrue(!target.clamped() && Math.abs(target.aimedDistance() - 6.5) < 0.001
                    && target.centre().distanceToSqr(eye.add(5, 0, 0)) < 0.001,
                    "Black hole aim must ignore water, stop at the wall, and pull its centre back 1.5 blocks");
        } finally {
            caster.discard();
            level.setBlockAndUpdate(wall, previousWall);
            level.setBlockAndUpdate(water, previousWater);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleAim")
    public static void blackHoleAimSelectsNearestEntityAndExcludesOwnStand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = eyePosition(helper);
        ArmorStand caster = aimingCaster(level, eye);
        ArmorStand ownStand = target(level, eye.add(2, 0, 0));
        ArmorStand other = target(level, eye.add(5, 0, 0));
        BlockPos wall = BlockPos.containing(eye.add(8, 0, 0));
        var previousWall = level.getBlockState(wall);
        try {
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            helper.assertTrue(level.addFreshEntity(ownStand) && level.addFreshEntity(other), "Could not spawn aim fixtures");
            var target = BlackHoleAim.compute(level, caster, ownStand, 1.0F);
            double distance = other.getBoundingBox().minX - eye.x;
            helper.assertTrue(!target.clamped() && Math.abs(target.aimedDistance() - distance) < 0.001
                    && target.centre().distanceToSqr(eye.add(distance, 0, 0)) < 0.001,
                    "Black hole aim must hit the nearer entity before the wall, ignoring the caster's Stand");
        } finally {
            other.discard();
            ownStand.discard();
            caster.discard();
            level.setBlockAndUpdate(wall, previousWall);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleAim")
    public static void blackHoleAimCapsAt24Blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = eyePosition(helper);
        ArmorStand caster = aimingCaster(level, eye);
        BlockPos farWall = BlockPos.containing(eye.add(26, 0, 0));
        var previousWall = level.getBlockState(farWall);
        try {
            level.setBlockAndUpdate(farWall, Blocks.STONE.defaultBlockState());
            var target = BlackHoleAim.compute(level, caster, null, 1.0F);
            helper.assertTrue(target.clamped() && target.centre().distanceToSqr(eye.add(24, 0, 0)) < 0.001,
                    "Black hole aim must clamp past-range targets to the 24-block ray endpoint");
        } finally {
            caster.discard();
            level.setBlockAndUpdate(farWall, previousWall);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleAim")
    public static void blackHoleAimUsesOriginWhenInsideAnotherEntity(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = eyePosition(helper);
        ArmorStand caster = aimingCaster(level, eye);
        ArmorStand surrounding = target(level, eye);
        try {
            helper.assertTrue(level.addFreshEntity(surrounding) && surrounding.getBoundingBox().contains(eye),
                    "Could not place the ray origin inside an entity");
            var result = BlackHoleAim.compute(level, caster, null, 1.0F);
            helper.assertTrue(!result.clamped() && result.aimedDistance() == 0.0F
                    && result.centre().distanceToSqr(eye) < 0.000001,
                    "A ray starting inside the other entity must report its original point");
        } finally {
            surrounding.discard();
            caster.discard();
        }
        helper.succeed();
    }

    private static Vec3 eyePosition(GameTestHelper helper) {
        return Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)).add(0, 12, 0);
    }

    private static ArmorStand aimingCaster(ServerLevel level, Vec3 eye) {
        ArmorStand caster = EntityType.ARMOR_STAND.create(level);
        caster.setPos(eye.subtract(0, caster.getEyeHeight(), 0));
        caster.setYRot(-90);
        caster.setYHeadRot(-90);
        caster.setXRot(0);
        return caster;
    }

    private static ArmorStand target(ServerLevel level, Vec3 eye) {
        ArmorStand target = EntityType.ARMOR_STAND.create(level);
        target.setPos(eye.subtract(0, 0.75, 0));
        return target;
    }
}
