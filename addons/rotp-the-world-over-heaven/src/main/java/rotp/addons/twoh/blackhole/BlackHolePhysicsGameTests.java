package rotp.addons.twoh.blackhole;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModDataAttachmentTypes;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHolePhysicsGameTests {
    private BlackHolePhysicsGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHolePhysics")
    public static void blackHoleFieldUsesSoftGravityAndBoundedStrength(GameTestHelper helper) {
        helper.assertValueEqual(BlackHolePhysics.acceleration(Vec3.ZERO, 1), Vec3.ZERO, "Field at the centre");
        helper.assertValueEqual(BlackHolePhysics.acceleration(new Vec3(Double.NaN, 0, 0), 1), Vec3.ZERO,
                "Non-finite field input");
        double near = BlackHolePhysics.acceleration(new Vec3(1.0E-8, 0, 0), 1).x;
        near(helper, near, 6.625E-9, 1.0E-13, "Near-zero softened acceleration");
        near(helper, BlackHolePhysics.acceleration(new Vec3(1, 0, 0), 1).length(), 0.18, 1.0E-12,
                "Peak acceleration clamp");
        near(helper, BlackHolePhysics.acceleration(new Vec3(8, 0, 0), 1).x, 0.07561, 0.0001,
                "Field strength eight blocks out");
        near(helper, BlackHolePhysics.acceleration(new Vec3(16, 0, 0), 1).x, 0.02022, 0.0001,
                "Field strength sixteen blocks out");
        near(helper, BlackHolePhysics.clampLength(new Vec3(Double.MAX_VALUE, 0, -Double.MAX_VALUE), 1).length(),
                1, 1.0E-12, "Length clamp with finite components whose squares overflow");
        near(helper, BlackHolePhysics.strength(0), 0.65, 1.0E-12, "Initial strength");
        near(helper, BlackHolePhysics.strength(5), 0.7046875, 1.0E-12, "Smooth strength ramp");
        near(helper, BlackHolePhysics.strength(20), 1, 1.0E-12, "Full strength");
        near(helper, BlackHolePhysics.strength(100), 1, 1.0E-12, "Strength cannot keep climbing with age");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHolePhysics")
    public static void blackHoleTidesCompareTheNearAndFarSides(GameTestHelper helper) {
        Vec3 centre = Vec3.ZERO;
        Vec3 middle = new Vec3(1.6, 0, 0);
        AABB narrow = AABB.ofSize(middle, 0.2, 2, 0.2);
        AABB wide = AABB.ofSize(middle, 1.4, 2, 0.2);
        double weak = BlackHolePhysics.tidalFactor(middle, narrow, centre, 2.5, 1, 1);
        double strong = BlackHolePhysics.tidalFactor(middle, wide, centre, 2.5, 1, 1);
        helper.assertTrue(weak > 0 && strong > weak && strong < 1, "Body depth must affect the tidal gradient");
        near(helper, BlackHolePhysics.tidalFactor(centre, AABB.ofSize(centre, 1, 1, 1), centre, 2.5, 1, 1),
                1, 1.0E-12, "Full damage at the centre");
        Vec3 outer = new Vec3(2.5, 0, 0);
        near(helper, BlackHolePhysics.tidalFactor(outer, AABB.ofSize(outer, 1, 1, 1), centre, 2.5, 1, 1),
                0, 1.0E-12, "Zero damage at the outside edge");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleSweep")
    public static void blackHoleSweptVolumesFindTheWallBeforeTheHorizon(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 from = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 30, 1)));
        BlockPos wall = BlockPos.containing(from).east(2);
        BlockState previous = level.getBlockState(wall);
        Vec3 centre = from.add(5, 0, 0);
        Vec3 motion = new Vec3(10, 0, 0);
        double horizon = BlackHolePhysics.firstHorizon(from, motion, centre, 1);
        near(helper, horizon, 0.4, 1.0E-12, "Fast pass through a sphere with both endpoints outside");
        near(helper, BlackHolePhysics.firstHorizon(from, motion, centre.add(0, 1, 0), 1), 0.5, 1.0E-12,
                "Tangent first contact");
        helper.assertTrue(Double.isInfinite(BlackHolePhysics.firstHorizon(from, motion, centre.add(0, 1.01, 0), 1)),
                "A near miss must remain a miss");
        near(helper, BlackHolePhysics.firstHorizon(centre, Vec3.ZERO, centre, 1), 0, 1.0E-12,
                "A stationary point inside starts captured");
        AABB body = AABB.ofSize(from, 0.2, 0.2, 0.2);
        try {
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            var blocked = BlackHolePhysics.firstBlock(level, body, motion, horizon);
            helper.assertValueEqual(blocked.obstruction(), BlackHolePhysics.Obstruction.BLOCK, "Solid wall");
            near(helper, blocked.fraction(), 0.14, 1.0E-10, "Contact uses the leading face of the moving volume");

            level.setBlock(wall, Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM),
                    Block.UPDATE_ALL);
            helper.assertValueEqual(BlackHolePhysics.firstBlock(level, body.move(0, 0.3, 0), motion, horizon).obstruction(),
                    BlackHolePhysics.Obstruction.NONE, "The open half of a slab is passable");
            helper.assertValueEqual(BlackHolePhysics.firstBlock(level, body.move(0, -0.3, 0), motion, horizon).obstruction(),
                    BlackHolePhysics.Obstruction.BLOCK, "The occupied half of a slab blocks the sweep");

            level.setBlock(wall, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
            var fence = BlackHolePhysics.firstBlock(level, body.move(0, 0.7, 0), motion, horizon);
            helper.assertValueEqual(fence.obstruction(), BlackHolePhysics.Obstruction.BLOCK, "A fence extends above its cell");
        }
        finally {
            level.setBlock(wall, previous, Block.UPDATE_ALL);
        }
        helper.assertValueEqual(BlackHolePhysics.firstBlock(level, body, new Vec3(200, 100, 0), 1).obstruction(),
                BlackHolePhysics.Obstruction.BUDGET, "An oversized sweep fails closed");
        var remote = new Vec3(20_000_000.5, 100, 20_000_000.5);
        BlockPos remotePos = BlockPos.containing(remote);
        var source = level.getChunkSource();
        helper.assertTrue(source.getChunkNow(remotePos.getX() >> 4, remotePos.getZ() >> 4) == null,
                "Fixture expects remote chunk to start unloaded");
        var unload = BlackHolePhysics.firstBlock(level, AABB.ofSize(remote, 0.2, 0.2, 0.2), motion, 1);
        helper.assertValueEqual(unload.obstruction(), BlackHolePhysics.Obstruction.UNLOADED, "Unloaded chunk stops the sweep");
        helper.assertTrue(source.getChunkNow(remotePos.getX() >> 4, remotePos.getZ() >> 4) == null,
                "The sweep must leave the remote chunk unloaded");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleDebris")
    public static void blackHoleDebrisStartsWithOneTiltedImpulseAndLosesAngularMomentum(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = highInsideChunk(helper);
        Vec3 start = Vec3.atCenterOf(origin);
        Vec3 centre = start.add(7, 0, 0);
        var states = new BlackHoleDebris();
        var wood = Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        var piece = states.spawn(origin, wood, 912L, 1, 20, centre, 0, 1, 308L);
        helper.assertTrue(piece != null, "One debris should spawn");
        helper.assertValueEqual(piece.state(), wood, "Spawn carries the complete original block state");
        helper.assertValueEqual(piece.birthTick(), 308L, "Spawn retains its original server tick");
        helper.assertTrue(Math.abs(piece.velocity().y) > 0.01 && Math.abs(piece.velocity().x) < 1.0E-12,
                "At this cast yaw the tilted tangent has vertical velocity and no radial velocity");
        Vec3 reverse = BlackHoleDebris.initialVelocity(start, centre, 0, -1, 1, piece.seed());
        near(helper, reverse.add(piece.velocity()).length(), 0, 1.0E-12, "Reverse spin reverses the launch velocity");
        double tilt = Math.toRadians(22);
        Vec3 axis = new Vec3(0, Math.cos(tilt), -Math.sin(tilt));
        Vec3 onAxis = BlackHoleDebris.initialVelocity(centre.add(axis.scale(2)), centre, 0, 1, 1, piece.seed());
        helper.assertTrue(BlackHolePhysics.finite(onAxis) && onAxis.length() > 0 && Math.abs(onAxis.dot(axis)) < 1.0E-12,
                "Axis-aligned debris gets a finite perpendicular fallback");
        helper.assertValueEqual(BlackHoleDebris.initialVelocity(centre, centre, 0, 1, 1, piece.seed()), Vec3.ZERO,
                "A zero-radius launch has zero circular speed");
        Vec3 position = piece.position();
        double angularMomentum = position.subtract(centre).cross(piece.velocity()).length();
        for (int age = 21; age <= 25; age++) {
            helper.assertTrue(states.advance(level, centre, 1, age).isEmpty(), "Fixture must remain in free flight");
            var next = states.snapshot().getFirst();
            double nextAngularMomentum = next.position().subtract(centre).cross(next.velocity()).length();
            helper.assertTrue(nextAngularMomentum < angularMomentum, "Free flight only loses angular momentum to drag");
            helper.assertTrue(next.velocity().length() <= 1 && position.distanceTo(next.position()) <= 1,
                    "Debris velocity and tick displacement remain bounded");
            angularMomentum = nextAngularMomentum;
            position = next.position();
        }
        for (int id = 2; id <= BlackHoleDebris.CAPACITY; id++) {
            helper.assertTrue(states.spawn(origin, wood, 912L, id, 25, centre, 0, 1, 309L) != null,
                    "The advertised capacity must be usable");
        }
        helper.assertTrue(states.spawn(origin, wood, 912L, 25, 25, centre, 0, 1, 309L) == null,
                "The first spawn beyond the cap must fail");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleDebrisImpact")
    public static void blackHoleDebrisStopsAtTheWallOrEntersAnOpenHorizon(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = highInsideChunk(helper);
        Vec3 start = Vec3.atCenterOf(origin);
        Vec3 centre = start.add(3, 0, 0);
        var wood = Blocks.OAK_LOG.defaultBlockState();
        var debris = new BlackHoleDebris();
        Map<BlockPos, BlockState> previous = new HashMap<>();
        try {
            for (int y = -2; y <= 2; y++) {
                for (int z = -2; z <= 2; z++) {
                    BlockPos wall = origin.offset(1, y, z);
                    previous.put(wall, level.getBlockState(wall));
                    level.setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
            var birth = debris.spawn(origin, wood, 1L, 1, 20, centre, 0, 1, 310L);
            var impact = terminal(helper, debris, centre);
            helper.assertValueEqual(impact.termination(), BlackHoleDebris.Termination.COLLISION,
                    "Solid wall must win before the event horizon");
            double expectedContactX = origin.getX() + 1.0 - birth.size() * 0.5;
            near(helper, impact.snapshot().position().x, expectedContactX, 0.000001,
                    "Terminal position is the wall's first swept contact");
            helper.assertValueEqual(impact.snapshot().velocity(), Vec3.ZERO, "The collided debris stops");
        }
        finally {
            previous.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_ALL));
        }
        debris.spawn(origin, wood, 1L, 2, 20, centre, 0, 1, 311L);
        var captured = terminal(helper, debris, centre);
        helper.assertValueEqual(captured.termination(), BlackHoleDebris.Termination.CAPTURED,
                "Low angular momentum in open air reaches the event horizon");
        near(helper, captured.snapshot().position().distanceTo(centre), 1, 1.0E-8, "The exact horizon point is retained");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleDebrisTime")
    public static void blackHoleDebrisUsesEffectiveStepsAndFreezesAtItsOwnPosition(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = highInsideChunk(helper);
        Vec3 centre = Vec3.atCenterOf(origin).add(64, 0, 0);
        ChunkPos stopped = new ChunkPos(origin);
        var held = GameTestTimeStops.hold(helper, stopped, 1, 60);
        var time = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        helper.assertTrue(time.isTimeStopped(stopped) && !time.isTimeStopped(new ChunkPos(BlockPos.containing(centre))),
                "Fixture freezes the debris, with the hole centre outside the stop");
        var debris = new BlackHoleDebris();
        var birth = debris.spawn(origin, Blocks.STONE.defaultBlockState(), 1L, 1, 3, centre, 0, 1, 400L);
        var pause = debris.advance(level, centre, 1, 4).getFirst();
        helper.assertTrue(!pause.terminal() && pause.snapshot().frozen(), "Own-position freeze is an update");
        for (int age = 5; age <= 10; age++) {
            helper.assertTrue(debris.advance(level, centre, 1, age).isEmpty(), "No repeated update while held");
        }
        var frozen = debris.snapshot().getFirst();
        helper.assertValueEqual(frozen.remaining(), birth.ttl(), "Frozen debris life cannot be spent");
        helper.assertValueEqual(frozen.position(), birth.position(), "Frozen debris cannot move");
        helper.assertValueEqual(frozen.velocity(), birth.velocity(), "Frozen debris cannot store extra impulse");
        held.release();
        var resume = debris.advance(level, centre, 1, 11).getFirst();
        helper.assertTrue(!resume.terminal() && !resume.snapshot().frozen(), "The first resumed step updates the frozen flag");
        helper.assertValueEqual(resume.snapshot().remaining(), birth.ttl() - 1, "Only the resumed step counts");
        helper.assertTrue(resume.snapshot().position().distanceTo(birth.position()) <= 1, "No catch-up displacement");
        helper.assertTrue(debris.advance(level, centre, 1, 11).isEmpty(), "Duplicate effective age must be ignored");
        helper.assertValueEqual(debris.snapshot().getFirst(), resume.snapshot(), "Duplicate age leaves all state intact");
        for (int i = 1; i < birth.ttl() - 1; i++) {
            helper.assertTrue(debris.advance(level, centre, 1, 11 + i).isEmpty(), "Debris must survive before its last step");
        }
        var expiry = debris.advance(level, centre, 1, 10 + birth.ttl()).getFirst();
        helper.assertValueEqual(expiry.termination(), BlackHoleDebris.Termination.EXPIRED, "Debris expires after 32 steps");
        helper.assertValueEqual(expiry.snapshot().remaining(), 0, "Terminal snapshot carries zero life");
        helper.assertValueEqual(debris.size(), 0, "Expiry removes the record");
        helper.succeed();
    }

    private static BlockPos highInsideChunk(GameTestHelper helper) {
        BlockPos position = helper.absolutePos(new BlockPos(1, 40, 1));
        return new BlockPos((position.getX() & ~15) + 8, position.getY(), (position.getZ() & ~15) + 8);
    }

    private static BlackHoleDebris.Change terminal(GameTestHelper helper, BlackHoleDebris debris, Vec3 centre) {
        for (int age = 21; age <= 20 + BlackHoleDebris.LIFETIME; age++) {
            for (var change : debris.advance(helper.getLevel(), centre, 1, age)) {
                if (change.terminal()) {
                    helper.assertValueEqual(debris.size(), 0, "Terminal debris is removed immediately");
                    return change;
                }
            }
        }
        throw new AssertionError("Expected the debris to terminate within its lifetime");
    }

    private static void near(GameTestHelper helper, double actual, double expected, double tolerance, String message) {
        helper.assertTrue(Math.abs(actual - expected) <= tolerance, message + " expected " + expected + " but was " + actual);
    }
}
