package rotp.addons.twoh;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteReachGameTests {
    private OverwriteReachGameTests() {}

    @GameTest(template = "empty", batch = "twohObjectReach")
    public static void overwriteReachUsesRemoteLookAndTheSurfaceOfTheStandBox(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos block = helper.absolutePos(BlockPos.ZERO).offset(6, 12, 0);
        Vec3 hit = Vec3.atCenterOf(block).add(-0.5, -0.3, 0);
        TwohMockPlayer caster = new TwohMockPlayer(helper);
        placeEye(caster, hit.add(-4, 0, 0), 90);
        StandEntity stand = summon(helper, caster);
        var previous = level.getBlockState(block);
        try {
            level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
            placeEye(stand, hit.add(-1.9 - stand.getBbWidth() / 2, 0, 0), -90);
            helper.assertTrue(OverwriteReach.pick(level, caster, stand, 1.0F) == null,
                    "Before manual control the same crosshair ray must start at the caster");
            stand.setManuallyControlled(true);
            var target = OverwriteReach.pick(level, caster, stand, 1.0F);
            helper.assertTrue(target != null && target.kind() == CrosshairKind.BLOCK
                    && target.position().equals(block) && target.face() == Direction.WEST
                    && Math.abs(target.distance() - 1.9) < 0.0001
                    && stand.getBoundingBox().getCenter().distanceTo(target.hit()) > 2.0,
                    "Remote aim must use the Stand's view and measure to its bounding-box surface");

            placeEye(stand, hit.add(-2.1 - stand.getBbWidth() / 2, 0, 0), -90);
            var farther = OverwriteReach.pick(level, caster, stand, 1.0F);
            helper.assertTrue(farther != null && Math.abs(farther.distance() - 2.1) < 0.0001,
                    "Beyond-reach preview must retain the actual distance");
            helper.assertTrue(OverwriteReach.pick(level, caster, null, 1.0F) == null,
                    "A recalled Stand must give no object target");
            helper.assertTrue(OverwriteReach.distance(stand.getBoundingBox(), stand.getBoundingBox()) == 0,
                    "Overlapping target and Stand boxes must have distance zero");
            helper.assertTrue(OverwriteReach.distance(new AABB(0, 0, 0, 1, 1, 1),
                    new AABB(4, 5, 0, 5, 6, 1)) == 5,
                    "Locked target reach must measure the gap between the two boxes");
        } finally {
            level.setBlockAndUpdate(block, previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohObjectReach")
    public static void overwriteReachPicksFluidsAndObjectsAndStopsAtLivingEntities(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos wall = helper.absolutePos(BlockPos.ZERO).offset(8, 12, 0);
        BlockPos fluid = wall.west(3);
        Vec3 eye = Vec3.atCenterOf(wall.west(7)).add(0, -0.3, 0);
        TwohMockPlayer caster = new TwohMockPlayer(helper);
        placeEye(caster, eye, -90);
        StandEntity stand = summon(helper, caster);
        placeEye(stand, eye.add(0.5, 0, 0), -90);
        var zombie = EntityType.ZOMBIE.create(level);
        var armorStand = EntityType.ARMOR_STAND.create(level);
        var previousWall = level.getBlockState(wall);
        var previousFluid = level.getBlockState(fluid);
        try {
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(fluid, Blocks.WATER.defaultBlockState());
            expectFluid(helper, caster, stand, fluid, "water");
            level.setBlockAndUpdate(fluid, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 4));
            expectFluid(helper, caster, stand, fluid, "flowing_water");
            level.setBlockAndUpdate(fluid, Blocks.LAVA.defaultBlockState());
            expectFluid(helper, caster, stand, fluid, "lava");

            zombie.setPos(eye.add(2, -0.75, 0));
            helper.assertTrue(level.addFreshEntity(zombie), "Could not spawn the living occluder");
            helper.assertTrue(OverwriteReach.pick(level, caster, stand, 1.0F) == null,
                    "A living entity in front must terminate the object ray");
            zombie.discard();
            armorStand.setPos(eye.add(2, -0.75, 0));
            helper.assertTrue(level.addFreshEntity(armorStand), "Could not spawn the tagged object");
            var selected = OverwriteReach.pick(level, caster, stand, 1.0F);
            helper.assertTrue(selected != null && selected.kind() == CrosshairKind.ENTITY
                    && armorStand.getUUID().equals(selected.entity()),
                    "An armour stand's tagged object must win before the fluid");
        } finally {
            zombie.discard();
            armorStand.discard();
            level.setBlockAndUpdate(fluid, previousFluid);
            level.setBlockAndUpdate(wall, previousWall);
        }
        helper.succeed();
    }

    private static void expectFluid(GameTestHelper helper, TwohMockPlayer caster, StandEntity stand,
            BlockPos position, String path) {
        var target = OverwriteReach.pick(helper.getLevel(), caster, stand, 1.0F);
        helper.assertTrue(target != null && target.kind() == CrosshairKind.FLUID && position.equals(target.position())
                && target.type().equals(ResourceLocation.withDefaultNamespace(path)),
                "The expected fluid must win before the wall: " + path);
    }

    private static StandEntity summon(GameTestHelper helper, TwohMockPlayer caster) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(caster);
        power.setStand(type);
        helper.assertTrue(type.summon(caster, power), "Could not summon the test Stand");
        return power.getSummonedStandEntity();
    }

    private static void placeEye(net.minecraft.world.entity.Entity entity, Vec3 eye, float yaw) {
        entity.setPos(eye.subtract(0, entity.getEyeHeight(), 0));
        entity.setXRot(0);
        entity.setYRot(yaw);
        entity.setYHeadRot(yaw);
    }
}
