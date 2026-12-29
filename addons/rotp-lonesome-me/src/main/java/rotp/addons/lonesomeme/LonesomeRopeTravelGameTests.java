package rotp.addons.lonesomeme;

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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.lonesomeme.LonesomeMeGameTests.Scene;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;

/** Body Travel follows the rope as it hangs. */
@GameTestHolder(LonesomeMeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LonesomeRopeTravelGameTests {
    private static final int ROPE_FLIGHT_TICKS = 7;
    private static final int ROPE_AT_REST_TICK = 110;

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
        Scene scene = new Scene(helper, height, false);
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
        Vec3 way = journey.getFeetEnd().subtract(journey.getFeetStart());
        double along = Mth.clamp(feet.subtract(journey.getFeetStart()).dot(way) / way.lengthSqr(), 0.0, 1.0);
        return feet.distanceTo(journey.getFeetStart().add(way.scale(along)));
    }
}
