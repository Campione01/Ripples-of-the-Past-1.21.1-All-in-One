package rotp.addons.lonesomeme;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Comparator;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.lonesomeme.LonesomeMeGameTests.Scene;
import rotp.addons.lonesomeme.arm.ArmPose;
import rotp.addons.lonesomeme.arm.RopeArmEntity;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.rope.RopeCurve;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;

/** Body Travel and the arm follow the rope as it hangs. */
@GameTestHolder(LonesomeMeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LonesomeRopeTravelGameTests {
    private static final int ROPE_FLIGHT_TICKS = 7;
    private static final int ROPE_AT_REST_TICK = 110;
    // Later than the cooldown of the arm's press.
    private static final int ARM_RETURN_TICK = 12;

    private LonesomeRopeTravelGameTests() {}

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 200)
    public static void aSlackRopeCarriesTheBodyAlongItsCurve(GameTestHelper helper) {
        BodyTravelEffect[] journey = new BodyTravelEffect[1];
        Vec3[] lowest = new Vec3[1];
        double[] nearest = {Double.MAX_VALUE};
        double[] offTheStraightLine = {0.0};
        overAnEdge(helper, 215, (scene, now) -> {
            if (now == 0) {
                Vec3[] line = scene.anchor().getLine();
                lowest[0] = lowest(line);
                scene.check(lowest[0].y < Math.min(line[0].y, line[line.length - 1].y) - 3.0,
                        "Setup: the rope does not hang down over the edge, its lowest point is " + lowest[0]);
                journey[0] = setOff(scene);
                double speed = LonesomeMeAddon.bodyTravelSpeed();
                double straight = journey[0].getFeetStart().distanceTo(journey[0].getFeetEnd());
                double travelled = journey[0].getTravelTicks() * speed;
                scene.check(travelled > 1.5 * straight && Math.abs(travelled - length(line)) < 3.5, "A journey along "
                        + length(line) + " blocks of rope with its ends " + straight + " apart takes " + journey[0].getTravelTicks() + " ticks");
                return;
            }
            if (BodyTravelEffect.isTravelling(scene.user)) {
                Vec3 feet = scene.user.position();
                nearest[0] = Math.min(nearest[0], feet.add(0.0, 1.0, 0.0).distanceTo(lowest[0]));
                offTheStraightLine[0] = Math.max(offTheStraightLine[0], offLine(journey[0], feet));
                return;
            }
            scene.check(now >= journey[0].getTotalTicks() - 1 && scene.user.position().distanceTo(journey[0].getFeetEnd()) < 0.001,
                    "The journey ended after " + now + " ticks at " + scene.user.position() + " instead of " + journey[0].getFeetEnd());
            scene.check(nearest[0] < 1.5 && offTheStraightLine[0] > 3.0, "The body came no nearer than " + nearest[0]
                    + " to the lowest point of the rope and no further than " + offTheStraightLine[0] + " from the straight line");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 80)
    public static void aTautRopeCarriesTheBodyStraight(GameTestHelper helper) {
        Scene scene = new Scene(helper, 230, false);
        scene.wall();
        scene.press("throw_rope", true);
        BodyTravelEffect[] journey = new BodyTravelEffect[1];
        int[] tick = {0};
        helper.onEachTick(() -> {
            int now = tick[0]++ - ROPE_FLIGHT_TICKS;
            if (now < 0) return;
            if (now == 0) {
                scene.check(scene.anchor().getLine().length == 2, "Setup: the rope is not taut");
                journey[0] = setOff(scene);
                int ticks = Math.max(4, Mth.ceil(journey[0].getFeetStart().distanceTo(journey[0].getFeetEnd())
                        / LonesomeMeAddon.bodyTravelSpeed()));
                scene.check(journey[0].getTravelTicks() == ticks, "The straight journey takes " + journey[0].getTravelTicks()
                        + " ticks instead of " + ticks);
                return;
            }
            scene.check(offLine(journey[0], scene.user.position()) < 0.001, "The body left the straight line of a taut rope");
            if (!BodyTravelEffect.isTravelling(scene.user)) {
                scene.check(scene.user.position().distanceTo(journey[0].getFeetEnd()) < 0.001, "The straight journey did not arrive");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 200)
    public static void aBentJourneyBrokenOffOrLoadedLeavesTheBodyFree(GameTestHelper helper) {
        BodyTravelEffect[] journey = new BodyTravelEffect[1];
        overAnEdge(helper, 245, (scene, now) -> {
            if (now == 0) {
                scene.user.setNoGravity(false);
                journey[0] = setOff(scene);
            }
            if (now != BodyTravelEffect.SPLIT_TICKS + journey[0].getTravelTicks() / 2) return;
            Vec3 middle = scene.user.position();
            scene.check(BodyTravelEffect.isTravelling(scene.user) && offLine(journey[0], middle) > 2.0,
                    "Setup: the body is not in the middle of the bent way but at " + middle);
            CompoundTag saved = scene.power.userStandEffects.serializeNBT(scene.level.registryAccess());
            CompoundTag savedJourney = saved.getList("Effects", Tag.TAG_COMPOUND).getCompound(0);
            scene.check(savedJourney.getList("TravelRopePath", Tag.TAG_COMPOUND).size() > 2, "The save has no bent way: " + savedJourney);

            scene.putStone(BlockPos.containing(middle.add(0.0, 1.0, 0.0)));
            BodyTravelEffect.end(scene.user);
            assertFree(scene, "broken off");

            scene.user.setPos(middle);
            scene.user.noPhysics = true;
            scene.user.setNoGravity(true);
            scene.power.userStandEffects.deserializeNBT(scene.level.registryAccess(), saved);
            scene.power.userStandEffects.tick();
            assertFree(scene, "loaded");
            helper.succeed();
        });
    }

    // What a client is sent, through the effect's own packet data.
    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 200)
    public static void theBentWayIsSentAndABrokenOneIsStraight(GameTestHelper helper) {
        overAnEdge(helper, 260, (scene, now) -> {
            BodyTravelEffect sent = setOff(scene);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            sent.writeAdditionalPacketData(buf, true);
            BodyTravelEffect received = received(scene, buf);
            scene.check(received.followsRope() && !buf.isReadable(), "The client did not read the whole way");
            for (int i = 0; i <= 20; i++) {
                double place = i / 20.0;
                scene.check(received.getFeet(place).distanceTo(sent.getFeet(place)) < 0.001
                        && received.getRope(place).distanceTo(sent.getRope(place)) < 0.001, "The client has another way at " + place);
            }
            buf.readerIndex(0);
            buf.setFloat(buf.writerIndex() - Float.BYTES, Float.NaN);
            BodyTravelEffect broken = received(scene, buf);
            Vec3 half = sent.getFeetStart().lerp(sent.getFeetEnd(), 0.5);
            scene.check(broken.isConfigured() && !broken.followsRope() && broken.getFeet(0.5).distanceTo(half) < 0.001,
                    "A broken way did not fall back to the straight one");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 200)
    public static void aSlackRopeCarriesTheArmAlongItsCurve(GameTestHelper helper) {
        RopeArmEntity[] arm = new RopeArmEntity[1];
        double[] offTheStraightWay = {0.0, 0.0};
        overAnEdge(helper, 275, true, (scene, now) -> {
            if (now == 0) {
                arm[0] = sendArm(scene);
                scene.check(!arm[0].goesStraight(), "The arm goes straight although all of its rope is loaded");
                return;
            }
            LonesomeRopeEntity rope = arm[0].getRope();
            if (now <= RopeArmEntity.TRAVEL_TICKS) {
                assertOnRope(scene, arm[0], (double) now / RopeArmEntity.TRAVEL_TICKS);
                offTheStraightWay[0] = Math.max(offTheStraightWay[0], offStraightWay(arm[0]));
            }
            else if (now <= ARM_RETURN_TICK) {
                scene.check(arm[0].isActive() && arm[0].position().distanceTo(rope.position()) < 0.001, "The arm is not at the hook but at "
                        + arm[0].position());
                if (now == ARM_RETURN_TICK) scene.press("rope_arm", true);
            }
            else if (now <= ARM_RETURN_TICK + RopeArmEntity.TRAVEL_TICKS) {
                double place = 1.0 - (double) (now - ARM_RETURN_TICK) / RopeArmEntity.TRAVEL_TICKS;
                assertOnRope(scene, arm[0], place);
                offTheStraightWay[1] = Math.max(offTheStraightWay[1], offStraightWay(arm[0]));
                // The user walks, and the rope with them.
                scene.user.setPos(scene.user.position().add(0.1, 0.0, 0.0));
            }
            else {
                scene.check(arm[0].isRemoved(), "The arm is still out at " + arm[0].position());
                scene.check(offTheStraightWay[0] > 2.0 && offTheStraightWay[1] > 2.0, "The arm came no further from the straight way than "
                        + offTheStraightWay[0] + " going out and " + offTheStraightWay[1] + " coming back");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 80)
    public static void aTautRopeCarriesTheArmStraightAndBackFromWhereItIs(GameTestHelper helper) {
        Scene scene = new Scene(helper, 290, true);
        scene.wall();
        scene.press("throw_rope", true);
        RopeArmEntity[] arm = new RopeArmEntity[1];
        int turnBack = RopeArmEntity.TRAVEL_TICKS / 2;
        int[] tick = {0};
        helper.onEachTick(() -> {
            int now = tick[0]++ - ROPE_FLIGHT_TICKS;
            if (now < 0) return;
            if (now == 0) {
                scene.check(scene.anchor().getLine().length == 2, "Setup: the rope is not taut");
                arm[0] = sendArm(scene);
                return;
            }
            int back = now - turnBack;
            if (back > RopeArmEntity.TRAVEL_TICKS) {
                scene.check(arm[0].isRemoved(), "The arm is still out at " + arm[0].position());
                helper.succeed();
                return;
            }
            double place = back <= 0 ? (double) now / RopeArmEntity.TRAVEL_TICKS : 0.5 - 0.5 * back / RopeArmEntity.TRAVEL_TICKS;
            Vec3[] line = arm[0].getRope().getLine();
            scene.check(arm[0].position().distanceTo(line[0].lerp(line[1], place)) < 0.001,
                    "On a taut rope the arm is at " + arm[0].position() + " in tick " + now + ", not at place " + place);
            // As Body Travel calls it back.
            if (back == 0) arm[0].beginReturn();
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 80)
    public static void aWorldKnowsItsArmsAsLongAsTheyAreThere(GameTestHelper helper) {
        Scene scene = new Scene(helper, 236, true);
        scene.wall();
        scene.press("throw_rope", true);
        helper.runAfterDelay(ROPE_FLIGHT_TICKS, () -> {
            var here = scene.level.getData(LonesomeMeAddon.ARMS);
            var there = scene.level.getServer().getLevel(Level.NETHER).getData(LonesomeMeAddon.ARMS);
            RopeArmEntity arm = sendArm(scene);
            scene.check(here.contains(arm) && !there.contains(arm), "The arm is not known to its world alone");
            // One of the same id that was never in the world takes nobody along.
            RopeArmEntity other = new RopeArmEntity(LonesomeMeAddon.ARM.get(), scene.level);
            other.setId(arm.getId());
            scene.check(!here.contains(other), "Two arms of one id are taken for one");
            arm.beginReturn();
            helper.runAfterDelay(RopeArmEntity.TRAVEL_TICKS + 2, () -> {
                scene.check(arm.isRemoved() && !here.contains(arm), "The arm is gone, and its world still knows it");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 80)
    public static void thePalmKeepsToTheRopeAndTheArmOutOfTheBlocks(GameTestHelper helper) {
        Scene scene = new Scene(helper, 320, false);
        scene.wall();
        BlockPos stone = scene.user.blockPosition().south(6);
        Vec3 face = new Vec3(stone.getX() + 0.5, stone.getY() + 1.5, stone.getZ());
        Vec3 top = new Vec3(stone.getX() + 0.5, stone.getY() + 4, stone.getZ() + 0.5);
        double thick = 0.15;
        for (float pitch : new float[] {-90.0F, -50.0F, -10.0F, 0.0F, 35.0F, 90.0F}) {
            for (float yaw : new float[] {0.0F, 70.0F, 180.0F}) {
                Vec3 look = Vec3.directionFromRotation(pitch, yaw);
                String how = " with the look at " + pitch + ", " + yaw;
                // A taut rope in the air, one that lies on a floor, one down a wall, the hook in the wall.
                Vec3 free = face.add(0.0, 0.0, -3.0);
                scene.check(ArmPose.palm(scene.level, free).equals(free) && ArmPose.aim(scene.level, free, look) == look,
                        "In the air the arm is not as its owner looks" + how);
                assertClear(scene, top.add(0.0, 0.04, 0.0), top.add(0.0, thick, 0.0), look, how);
                assertClear(scene, face.add(0.0, 0.0, -0.04), face.add(0.0, 0.0, -thick), look, how);
                assertClear(scene, face, face.add(0.0, 0.0, -thick), look, how);
            }
        }
        helper.succeed();
    }

    private static void assertClear(Scene scene, Vec3 onRope, Vec3 wanted, Vec3 look, String how) {
        Vec3 palm = ArmPose.palm(scene.level, onRope);
        scene.check(palm.distanceTo(wanted) < 1.0E-6, "The palm for " + onRope + " is at " + palm + how);
        Vec3 aim = ArmPose.aim(scene.level, palm, look);
        // A look is as long as vanilla's table of sines makes it.
        scene.check(Math.abs(aim.length() - 1.0) < 1.0E-3, "The aim is no direction: " + aim + how);
        for (int i = 0; i <= 11; i++) {
            Vec3 point = palm.subtract(aim.scale(i / 16.0));
            scene.check(RopeCurve.clearOf(scene.level, point, 0.149).equals(point), "The arm on " + onRope + " is in a block at " + point + how);
        }
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 200)
    public static void anArmIsDrawnOnItsRopeAndNeverLitFromInsideABlock(GameTestHelper helper) {
        RopeArmEntity[] arm = new RopeArmEntity[1];
        overAnEdge(helper, 335, true, (scene, now) -> {
            if (now == 0) {
                arm[0] = sendArm(scene);
                scene.check(RopeCurve.isSolid(scene.level, BlockPos.containing(arm[0].getRope().position())),
                        "Setup: the hook is not in the block of the wall");
                return;
            }
            LonesomeRopeEntity rope = arm[0].getRope();
            for (float partial = 0.0F; partial <= 1.0F; partial += 0.25F) {
                Vec3 palm = arm[0].getPalm(partial);
                Vec3[] line = rope.getLine(partial);
                double off = Double.MAX_VALUE;
                for (int i = 1; i < line.length; i++) off = Math.min(off, offPiece(line[i - 1], line[i], palm));
                scene.check(off < 0.22, "In tick " + now + " and " + partial + " the palm is " + off + " from the rope");
                scene.check(!RopeCurve.isSolid(scene.level, BlockPos.containing(arm[0].getLightProbePosition(partial))),
                        "The arm takes its light from inside a block in tick " + now);
                scene.check(!RopeCurve.isSolid(scene.level, BlockPos.containing(rope.getLightProbePosition(partial))),
                        "The rope takes its light from inside a block");
            }
            if (now == ARM_RETURN_TICK) scene.press("rope_arm", true);
            if (now == ARM_RETURN_TICK + RopeArmEntity.TRAVEL_TICKS) helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 200)
    public static void theEyeOnTheArmFollowsTheRopeAroundABlock(GameTestHelper helper) {
        RopeArmEntity[] arm = new RopeArmEntity[1];
        boolean[] cutThrough = {false};
        overAnEdge(helper, 350, true, (scene, now) -> {
            if (now == 0) {
                arm[0] = sendArm(scene);
                return;
            }
            for (float partial = 0.0F; partial <= 1.0F; partial += 0.125F) {
                Vec3 straight = arm[0].getEyePosition(partial);
                Vec3 eye = arm[0].getDrawnEye(straight, partial);
                Vec3 overTheRope = arm[0].getDrawnPosition(partial).add(0.0, arm[0].getEyeHeight(), 0.0);
                cutThrough[0] |= RopeCurve.isSolid(scene.level, BlockPos.containing(straight));
                scene.check(RopeCurve.clearOf(scene.level, eye, 0.149).equals(eye), "The eye is in a block or touches it at " + eye
                        + " in tick " + now + " and " + partial);
                scene.check(RopeCurve.isSolid(scene.level, BlockPos.containing(overTheRope)) || eye.distanceTo(overTheRope) < 0.3,
                        "The eye is at " + eye + ", not over the rope at " + overTheRope);
            }
            if (now == ARM_RETURN_TICK) {
                scene.check(cutThrough[0], "Setup: the straight way of the eye passes through no block");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 200)
    public static void anArmWhoseRopeIsNotAllLoadedGoesStraightToTheEnd(GameTestHelper helper) {
        RopeArmEntity[] arm = new RopeArmEntity[1];
        double[] rope = {0.0};
        overAnEdge(helper, 305, true, (scene, now) -> {
            if (now == 0) {
                // No chunk between two loaded ends can be missing here, so one node is somewhere else for the press.
                Vec3[] nodes = nodesOf(scene.anchor());
                Vec3 node = nodes[nodes.length / 2];
                nodes[nodes.length / 2] = node.add(1_000_000.0, 0.0, 0.0);
                arm[0] = sendArm(scene);
                nodes[nodes.length / 2] = node;
                scene.check(arm[0].goesStraight(), "The arm sets off along a rope that is not all loaded");
                return;
            }
            Vec3[] line = arm[0].getRope().getLine();
            if (now <= RopeArmEntity.TRAVEL_TICKS) {
                Vec3 straight = line[0].lerp(line[line.length - 1], (double) now / RopeArmEntity.TRAVEL_TICKS);
                scene.check(arm[0].goesStraight() && arm[0].position().distanceTo(straight) < 0.001,
                        "The arm left its straight way in tick " + now + " for " + arm[0].position());
                rope[0] = Math.max(rope[0], Arrays.stream(line).mapToDouble(point -> offWay(line, point)).max().orElseThrow());
            }
            else if (now == ARM_RETURN_TICK) {
                scene.check(rope[0] > 2.0, "Setup: the rope hung straight itself");
                scene.press("rope_arm", true);
                scene.check(!arm[0].goesStraight(), "The way back is straight although all of the rope is loaded again");
            }
            else if (now == ARM_RETURN_TICK + RopeArmEntity.TRAVEL_TICKS / 2) {
                assertOnRope(scene, arm[0], 0.5);
                helper.succeed();
            }
        });
    }

    private static Vec3[] nodesOf(LonesomeRopeEntity rope) {
        try {
            Field position = RopeCurve.class.getDeclaredField("position");
            position.setAccessible(true);
            return (Vec3[]) position.get(rope.getCurve());
        }
        catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static RopeArmEntity sendArm(Scene scene) {
        LonesomeRopeEntity rope = scene.anchor();
        scene.press("rope_arm", true);
        RopeArmEntity arm = RopeArmEntity.getArmOf(scene.user);
        scene.check(arm != null && arm.getRope() == rope, "The arm did not set off along its rope");
        return arm;
    }

    /** On the rope as it lies now, and as far along it as the place says: 0 at the hand, 1 at the hook. */
    private static void assertOnRope(Scene scene, RopeArmEntity arm, double place) {
        Vec3[] line = arm.getRope().getLine();
        double wanted = length(line) * place;
        double before = 0.0;
        double nearest = Double.MAX_VALUE;
        for (int i = 1; i < line.length; i++) {
            double piece = line[i].distanceTo(line[i - 1]);
            if (wanted >= before - 0.3 && wanted <= before + piece + 0.3) {
                nearest = Math.min(nearest, offPiece(line[i - 1], line[i], arm.position()));
            }
            before += piece;
        }
        scene.check(line.length > 2 && nearest < 0.1, "The arm is at " + arm.position() + ", " + nearest + " from place " + place
                + " of a rope of " + line.length + " points");
    }

    private static double offStraightWay(RopeArmEntity arm) {
        return offWay(arm.getRope().getLine(), arm.position());
    }

    private static double offWay(Vec3[] line, Vec3 point) {
        return offPiece(line[0], line[line.length - 1], point);
    }

    private static BodyTravelEffect received(Scene scene, FriendlyByteBuf buf) {
        BodyTravelEffect effect = LonesomeMeAddon.BODY_TRAVEL.get().create(scene.level);
        effect.readAdditionalPacketData(buf, true);
        return effect;
    }

    private interface AtRest {
        void tick(Scene scene, int now);
    }

    // The user stands on a ledge, lets out five blocks more of rope and comes back: it hangs down over the edge. Everything
    // runs from one task a tick, as the tasks of one tick have no order among each other.
    private static void overAnEdge(GameTestHelper helper, int height, AtRest atRest) {
        overAnEdge(helper, height, false, atRest);
    }

    private static void overAnEdge(GameTestHelper helper, int height, boolean serverPlayer, AtRest atRest) {
        Scene scene = new Scene(helper, height, serverPlayer);
        scene.wall();
        BlockPos under = scene.user.blockPosition().below();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) scene.putStone(under.offset(dx, 0, dz));
        }
        scene.press("throw_rope", true);
        int[] tick = {0};
        helper.onEachTick(() -> {
            int now = tick[0]++;
            if (now == ROPE_FLIGHT_TICKS) {
                scene.anchor();
                scene.user.setPos(scene.origin.add(0.0, 0.0, -5.0));
            }
            else if (now == ROPE_FLIGHT_TICKS + 3) {
                scene.check(scene.anchor().getDeployedLength() > 9.0F, "Setup: no more rope was let out");
                scene.user.setPos(scene.origin);
            }
            else if (now >= ROPE_AT_REST_TICK) {
                atRest.tick(scene, now - ROPE_AT_REST_TICK);
            }
        });
    }

    private static BodyTravelEffect setOff(Scene scene) {
        LonesomeRopeEntity rope = scene.anchor();
        scene.press("body_travel", true);
        BodyTravelEffect journey = BodyTravelEffect.current(scene.user);
        scene.check(journey != null && journey.followsRope() && scene.anchor() == rope, "The body did not set off along its rope");
        return journey;
    }

    private static void assertFree(Scene scene, String how) {
        scene.check(!BodyTravelEffect.isTravelling(scene.user) && scene.level.noCollision(scene.user),
                "A journey " + how + " in the middle left the body at " + scene.user.position() + ", in a block or still travelling");
        scene.check(!scene.user.noPhysics && !scene.user.isNoGravity(), "A journey " + how + " in the middle kept the body's physics");
    }

    private static Vec3 lowest(Vec3[] line) {
        return Arrays.stream(line).min(Comparator.comparingDouble(Vec3::y)).orElseThrow();
    }

    private static double length(Vec3[] line) {
        double length = 0.0;
        for (int i = 1; i < line.length; i++) length += line[i].distanceTo(line[i - 1]);
        return length;
    }

    /** How far the feet are from the straight line between start and landing, in blocks. */
    private static double offLine(BodyTravelEffect journey, Vec3 feet) {
        return offPiece(journey.getFeetStart(), journey.getFeetEnd(), feet);
    }

    private static double offPiece(Vec3 from, Vec3 to, Vec3 point) {
        Vec3 way = to.subtract(from);
        if (way.lengthSqr() < 1.0E-9) return point.distanceTo(from);
        double along = Mth.clamp(point.subtract(from).dot(way) / way.lengthSqr(), 0.0, 1.0);
        return point.distanceTo(from.add(way.scale(along)));
    }
}
