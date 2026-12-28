package rotp.addons.twoh;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.blackhole.BlackHoleAim;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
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

    @GameTest(template = "empty", batch = "twohObjectReach")
    public static void whatTheCrosshairMeetsOverALowWallIsInReach(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos block = helper.absolutePos(BlockPos.ZERO).offset(8, 12, 0);
        var barriers = List.of(Blocks.COBBLESTONE_WALL.defaultBlockState().setValue(WallBlock.UP, false)
                        .setValue(WallBlock.NORTH_WALL, WallSide.LOW).setValue(WallBlock.SOUTH_WALL, WallSide.LOW),
                Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.WEST)
                        .setValue(FenceGateBlock.IN_WALL, true));
        var caster = new TwohMockPlayer(helper);
        // Three blocks before the barrier, both look through the gap between its outline and the top of its block.
        placeEye(caster, Vec3.atBottomCenterOf(block.west(4)).add(0, 0.93, 0), -90);
        StandEntity stand = summon(helper, caster);
        placeEye(stand, caster.getEyePosition(), -90);
        try {
            level.setBlock(block, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (var barrier : barriers) {
                fill(level, block.west(), barrier, 0);
                var picked = OverwriteReach.pick(level, caster, stand, 1.0F);
                helper.assertTrue(picked != null && block.equals(picked.position()),
                        "The crosshair does not meet the block over " + barrier + ": " + picked);
                helper.assertTrue(OverwriteReach.reaches(stand, new AABB(block), 4.5), "Out of reach right behind " + barrier);
            }
            fill(level, block.west(), Blocks.STONE.defaultBlockState(), 0);
            helper.assertTrue(!OverwriteReach.reaches(stand, new AABB(block), 4.5), "The Stand reaches through a wall");
        } finally {
            fill(level, block.west(), Blocks.AIR.defaultBlockState(), 0);
            level.setBlock(block, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohObjectReach")
    public static void theFistMeetsWhatStandsBetweenADragonsPartsAndTheDragonByThem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = helper.absoluteVec(new Vec3(0.5, 16, 0.5));
        var caster = new TwohMockPlayer(helper);
        placeEye(caster, eye, 0);
        StandEntity stand = summon(helper, caster);
        placeEye(stand, eye.add(0, 0, 0.5), 0);
        var zombie = EntityType.ZOMBIE.create(level);
        var dragon = EntityType.ENDER_DRAGON.create(level);
        try {
            zombie.setNoGravity(true);
            zombie.setPos(eye.add(0, -1, 2.5));
            dragon.setPos(eye.add(0, -4, 0));
            helper.assertTrue(level.addFreshEntity(zombie) && level.addFreshEntity(dragon), "Could not spawn the bodies");
            for (var part : dragon.getParts()) part.setPos(eye.add(0, 20, 0));
            var runtime = new TwohOverwriteRuntime();
            helper.assertTrue(dragon.getBoundingBox().contains(eye) && runtime.strikeTarget(caster, TouchPress.PLAIN).getEntity() == zombie,
                    "The fist does not meet the zombie but " + runtime.strikeTarget(caster, TouchPress.PLAIN).getEntity());
            dragon.head.setPos(eye.add(0, -0.5, 1.2));
            helper.assertTrue(runtime.strikeTarget(caster, TouchPress.PLAIN).getEntity() == dragon,
                    "The fist does not meet the dragon by its head but " + runtime.strikeTarget(caster, TouchPress.PLAIN).getEntity());
            double reach = StandMeleeReach.baseReach(stand, caster);
            dragon.head.setPos(eye.add(0, -0.5, reach + 2));
            zombie.discard();
            helper.assertTrue(dragon.getBoundingBox().contains(eye) && runtime.strikeTarget(caster, TouchPress.PLAIN).getEntity() == null,
                    "With a reach of " + reach + " blocks the fist meets a head one block beyond it");
        } finally {
            zombie.discard();
            dragon.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohObjectReach")
    public static void thePageAndTheBlackHoleMeetADragonByItsPartsAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = helper.absoluteVec(new Vec3(0.5, 16, 0.5));
        var caster = new TwohMockPlayer(helper);
        placeEye(caster, eye, 0);
        StandEntity stand = summon(helper, caster);
        placeEye(stand, eye.add(-2, 0, 0), 0);
        var zombie = EntityType.ZOMBIE.create(level);
        var dragon = EntityType.ENDER_DRAGON.create(level);
        try {
            zombie.setNoGravity(true);
            zombie.setPos(eye.add(0, -1, 2.5));
            dragon.setPos(eye.add(0, -4, 0));
            helper.assertTrue(level.addFreshEntity(zombie) && level.addFreshEntity(dragon), "Could not spawn the bodies");
            helper.assertTrue(OverwriteMarks.contact(caster, zombie) && OverwriteMarks.contact(caster, dragon),
                    "Could not mark the bodies");
            for (var part : dragon.getParts()) part.setPos(eye.add(0, 20, 0));
            helper.assertTrue(dragon.getBoundingBox().contains(eye), "The dragon's box does not surround the eye");
            aimsAt(helper, caster, stand, zombie, zombie.getBoundingBox().minZ - eye.z);
            dragon.head.setPos(eye.add(0, -0.5, 1.2));
            aimsAt(helper, caster, stand, dragon, dragon.head.getBoundingBox().minZ - eye.z);
        } finally {
            zombie.discard();
            dragon.discard();
        }
        helper.succeed();
    }

    /** On a slow line both have moved on before his press arrives: what he saw before the fist counts a little beyond the reach. */
    @GameTest(template = "empty", batch = "twohObjectReach")
    public static void whatHeSawIsMetWhereverHeLooksByNowButNeverThroughAWall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = helper.absoluteVec(new Vec3(0.5, 16, 0.5));
        var caster = new TwohMockPlayer(helper);
        StandEntity stand = summon(helper, caster);
        stand.setManuallyControlled(true);
        placeEye(caster, eye, 180);
        placeEye(stand, eye, 180);
        var runtime = new TwohOverwriteRuntime();
        var wall = BlockPos.containing(eye).south(2);
        for (LivingEntity seen : List.of(EntityType.COW.create(level), EntityType.ARMOR_STAND.create(level))) {
            // a being counts from the Stand's eye, a thing from its box
            boolean being = !OverwriteReach.isObject(seen);
            double reach = being ? StandMeleeReach.baseReach(stand, caster) : OverwriteReach.objectReach() + stand.getBbWidth() / 2;
            try {
                seen.setNoGravity(true);
                placeAhead(seen, eye, 3);
                helper.assertTrue(level.addFreshEntity(seen), "Could not spawn " + seen);
                helper.assertTrue(runtime.strikeTarget(caster, TouchPress.PLAIN).getEntity() == null, "He looks at " + seen);
                for (double beyond : new double[] {-1, 1.4, 1.6}) {
                    placeAhead(seen, eye, reach + beyond);
                    var met = runtime.strikeTarget(caster, seeing(seen)).getEntity();
                    helper.assertTrue(met == (beyond < OverwriteReach.SLOW_LINE_BLOCKS ? seen : null),
                            beyond + " blocks beyond the reach the fist meets " + met + " for " + seen);
                }
                placeAhead(seen, eye, 3);
                for (int height = -1; height <= 1; height++) {
                    for (int x = -4; x <= 4; x++) level.setBlockAndUpdate(wall.offset(x, height, 0), Blocks.STONE.defaultBlockState());
                }
                helper.assertTrue(runtime.strikeTarget(caster, seeing(seen)).getEntity() == null, "The fist goes through a wall to " + seen);
            } finally {
                seen.discard();
                for (int height = -1; height <= 1; height++) {
                    for (int x = -4; x <= 4; x++) level.setBlockAndUpdate(wall.offset(x, height, 0), Blocks.AIR.defaultBlockState());
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohObjectReach")
    public static void aSmallThingIsMetJustBesideTheCrosshair(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = helper.absoluteVec(new Vec3(0.5, 16, 0.5));
        var caster = new TwohMockPlayer(helper);
        StandEntity stand = summon(helper, caster);
        placeEye(caster, eye, 0);
        placeEye(stand, eye, 0);
        var stone = BlockPos.containing(eye).south(4);
        var drop = new ItemEntity(level, 0, 0, 0, new ItemStack(Items.STICK));
        var boat = EntityType.BOAT.create(level);
        var cow = EntityType.COW.create(level);
        try {
            level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
            for (var entity : List.of(drop, boat, cow)) entity.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(drop), "Could not drop the stick");
            placeAhead(drop, eye.add(0.2 + drop.getBbWidth() / 2, 0, 0), 2);
            var met = OverwriteReach.contact(level, caster, stand);
            helper.assertTrue(met != null && drop.getUUID().equals(met.entity()), "The stick 0.2 blocks beside the crosshair, before a stone: " + met);
            placeAhead(cow, eye, 3);
            helper.assertTrue(level.addFreshEntity(cow), "Could not spawn the cow");
            met = OverwriteReach.contact(level, caster, stand);
            helper.assertTrue(met != null && cow.getUUID().equals(met.entity()), "The stick beside the crosshair, before a cow on it: " + met);
            cow.discard();
            placeAhead(drop, eye.add(0.3 + drop.getBbWidth() / 2, 0, 0), 2);
            met = OverwriteReach.contact(level, caster, stand);
            helper.assertTrue(met != null && stone.equals(met.position()), "The stick 0.3 blocks beside the crosshair: " + met);
            drop.discard();
            placeAhead(boat, eye.add(0.2 + boat.getBbWidth() / 2, 0, 0), 2);
            helper.assertTrue(level.addFreshEntity(boat), "Could not place the boat");
            met = OverwriteReach.contact(level, caster, stand);
            helper.assertTrue(met != null && stone.equals(met.position()), "A boat 0.2 blocks beside the crosshair: " + met);
        } finally {
            List.of(drop, boat, cow).forEach(Entity::discard);
            level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /** The press of a client that saw this before the fist. */
    private static TouchPress seeing(Entity seen) {
        return new TouchPress(false, false, TouchPress.NO_FACTS, null, TouchPress.Met.of(seen, seen.getBoundingBox().getCenter()));
    }

    /** At the height of the eye, its box beginning so many blocks south of it. */
    private static void placeAhead(Entity entity, Vec3 eye, double gap) {
        entity.setPos(eye.add(0, -entity.getBbHeight() / 2, gap + entity.getBbWidth() / 2));
    }

    /** The page opens on {@code body}, and the black hole would open where the crosshair meets it, {@code distance} blocks off. */
    private static void aimsAt(GameTestHelper helper, TwohMockPlayer caster, StandEntity stand, LivingEntity body, double distance) {
        helper.assertTrue(new TwohOverwriteRuntime().openPage(caster), "The page did not open");
        var state = TwohOverwriteRuntime.state(caster);
        var opensOn = state.session.resolve(state.session.open(caster, state).initialRow());
        helper.assertTrue(opensOn != null && body.getUUID().equals(opensOn.identity()), "The page does not open on " + body
                + " but on " + opensOn);
        var hole = BlackHoleAim.compute(helper.getLevel(), caster, stand, 1);
        helper.assertTrue(Math.abs(hole.aimedDistance() - distance) < 1.0E-3, "The black hole aims " + hole.aimedDistance()
                + " blocks far, " + body + " is " + distance + " away");
    }

    private static void fill(ServerLevel level, BlockPos middle, BlockState state, int height) {
        for (int z = -4; z <= 4; z++) {
            level.setBlock(middle.offset(0, height, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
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

    private static void placeEye(Entity entity, Vec3 eye, float yaw) {
        entity.setPos(eye.subtract(0, entity.getEyeHeight(), 0));
        entity.setXRot(0);
        entity.setYRot(yaw);
        entity.setYHeadRot(yaw);
    }
}
