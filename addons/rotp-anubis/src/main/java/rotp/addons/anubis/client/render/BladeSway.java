package rotp.addons.anubis.client.render;

import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.google.common.collect.MapMaker;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.client.fx.Moment;
import rotp.addons.anubis.client.fx.Mood;

/**
 * What moves the blade in the hand without its holder's doing: it trembles, turns to the one it wants, looks at the one from whom it has
 * learnt something, gives way to a blow, and hangs when it is tired.
 */
final class BladeSway {
    private static final float HANGS_DEGREES = 10;
    private static final Vector3f TO_GROUND = new Vector3f(0, -1, 0);
    private static final float STUCK_TREMBLES_FROM_TICKS = 3;
    private static final float CROSSED_TREMBLES_DEGREES = 0.8F;
    private static final float CROSSED_TREMBLES_AFTER_TICKS = 10;
    private static final float PULL_DEGREES = 8;
    /** In a fit: a blade at a right angle to an arm stretched out would stand like a torch. */
    private static final float LED_DEGREES = 62;
    /** So far the wrist turns the edge to whoever has struck; before one's own eyes to the middle of the picture. */
    private static final float LOOKS_DEGREES = 40;
    private static final float LOOKS_BEFORE_OWN_EYES_DEGREES = 25;
    private static final float LOOKS_THERE_TICKS = 2;
    private static final float LOOKS_STILL_TICKS = 3;
    private static final float LOOKS_BACK_TICKS = 3;
    private static final float GIVES_WAY_DEGREES = 10;
    private static final float GIVES_WAY_TICKS = 1;
    private static final float COMES_BACK_TICKS = 5;
    private static final float TAMED_TREMBLES_TICKS = 8;
    /** Two that never meet, so that no eye finds a rhythm in it. */
    private static final float TREMBLE_TICKS = 2.1F;
    private static final float TREMBLE_SIDEWAYS_TICKS = 1.3F;
    private static final int KNOWN_FOR_TICKS = 3;

    /** @param paintedAt in the ticks of the body */
    private record Last(@Nullable Matrix4f turn, int paintedAt) {}

    /** By identity: a player who comes back out of another world is another being with the same number. */
    private static final Map<LivingEntity, Last> LAST = new MapMaker().weakKeys().makeMap();

    private BladeSway() {}

    /**
     * A turn about the fist in the space of the model, or null while the blade lies still. The shadow of a body and its picture in a
     * window know nothing of the directions of the world; they show what the body itself has shown last.
     *
     * @param toWorld from the space of the model to the world as seen from the camera, if it is the body itself
     */
    @Nullable
    static Matrix4f turn(LivingEntity body, BladeShape shape, Mood mood, boolean firstPerson, float partialTick, Matrix4f toWorld) {
        if (firstPerson) {
            return turn(shape, mood, true, partialTick, toWorld);
        }
        if (WorldPass.isOn()) {
            Matrix4f turn = turn(shape, mood, false, partialTick, toWorld);
            LAST.put(body, new Last(turn, body.tickCount));
            return turn;
        }
        Last last = LAST.get(body);
        return last == null || Math.abs(body.tickCount - last.paintedAt) > KNOWN_FOR_TICKS ? null : last.turn;
    }

    @Nullable
    private static Matrix4f turn(BladeShape shape, Mood mood, boolean firstPerson, float partialTick, Matrix4f toWorld) {
        if (mood.since(Moment.CAUGHT, partialTick) >= 0) {
            return null;
        }
        float ticks = mood.ticks(partialTick);
        float trembles = trembleDegrees(mood, partialTick) * Mth.DEG_TO_RAD;
        float givesWay = givesWay(mood.since(Moment.PARRIED, partialTick)) * GIVES_WAY_DEGREES * Mth.DEG_TO_RAD;
        float pulls = mood.pull(partialTick) * PULL_DEGREES * Mth.DEG_TO_RAD;
        float hangs = mood.hangs(partialTick) * HANGS_DEGREES * Mth.DEG_TO_RAD;
        float led = firstPerson ? 0 : mood.led(partialTick) * LED_DEGREES * Mth.DEG_TO_RAD;
        float looks = looks(mood.since(Moment.LEARNT, partialTick) - Moment.STRIKER_KNOWN_AFTER_TICKS);
        if (trembles == 0 && givesWay == 0 && pulls == 0 && hangs == 0 && led == 0 && looks == 0) {
            return null;
        }
        Quaternionf turn = new Quaternionf();
        if (pulls != 0) {
            turnToWanted(turn, shape, mood.pullsTo(partialTick), pulls, toWorld);
        }
        if (led != 0) {
            turnToWanted(turn, shape, mood.ledTo(partialTick), led, toWorld);
        }
        if (hangs != 0) {
            turnToward(turn, shape, TO_GROUND, hangs, toWorld);
        }
        // Toward the back: that is where a blow that meets the edge drives it.
        turn.rotateAxis(trembles * Mth.sin(ticks * Mth.TWO_PI / TREMBLE_TICKS) - givesWay, shape.across());
        turn.rotateAxis(0.6F * trembles * Mth.sin(ticks * Mth.TWO_PI / TREMBLE_SIDEWAYS_TICKS + 1), shape.toEdge());
        if (looks != 0) {
            // Last, for a turn about the blade's own length must not carry the point anywhere.
            turnEdge(turn, shape, firstPerson ? toMiddleOfPicture(shape, toWorld) : toStriker(shape, mood.learntFrom(partialTick), toWorld),
                    (firstPerson ? LOOKS_BEFORE_OWN_EYES_DEGREES : LOOKS_DEGREES) * Mth.DEG_TO_RAD, looks, toWorld);
        }
        return new Matrix4f().rotateAround(turn, shape.grip().x, shape.grip().y, shape.grip().z);
    }

    private static void turnToWanted(Quaternionf turn, BladeShape shape, @Nullable Vec3 wanted, float mostRadians, Matrix4f toWorld) {
        if (wanted != null) {
            turnToward(turn, shape, fromGrip(shape, wanted, toWorld), mostRadians, toWorld);
        }
    }

    /** From the fist to a place, in the world. */
    private static Vector3f fromGrip(BladeShape shape, Vec3 place, Matrix4f toWorld) {
        Vec3 fromCamera = place.subtract(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        return fromCamera.toVector3f().sub(toWorld.transformPosition(new Vector3f(shape.grip())));
    }

    /** @param there a direction in the world */
    private static void turnToward(Quaternionf turn, BladeShape shape, Vector3f there, float mostRadians, Matrix4f toWorld) {
        Vector3f points = toWorld.transformDirection(new Vector3f(shape.toPoint()));
        Vector3f axis = points.cross(there, new Vector3f());
        if (axis.lengthSquared() < 1e-8F) {
            return;
        }
        float radians = Math.min(mostRadians, points.angle(there));
        turn.rotateAxis(radians, new Matrix4f(toWorld).invert().transformDirection(axis).normalize());
    }

    @Nullable
    private static Vector3f toStriker(BladeShape shape, @Nullable Vec3 striker, Matrix4f toWorld) {
        return striker == null ? null : fromGrip(shape, striker, toWorld);
    }

    private static Vector3f toMiddleOfPicture(BladeShape shape, Matrix4f toWorld) {
        Vector3f grip = toWorld.transformPosition(new Vector3f(shape.grip()));
        Vector3f ahead = new Vector3f(Minecraft.getInstance().gameRenderer.getMainCamera().getLookVector());
        return ahead.mul(ahead.dot(grip)).sub(grip);
    }

    /**
     * About the blade's own length, until its edge looks there.
     *
     * @param there a direction in the world, or null when nobody knows it
     * @param share how much of that turn it makes now
     */
    private static void turnEdge(Quaternionf turn, BladeShape shape, @Nullable Vector3f there, float mostRadians, float share, Matrix4f toWorld) {
        if (there == null) {
            return;
        }
        Vector3f along = toWorld.transformDirection(new Vector3f(shape.toPoint())).normalize();
        Vector3f edge = toWorld.transformDirection(new Vector3f(shape.toEdge())).normalize();
        float radians = (float) Mth.atan2(edge.cross(there, new Vector3f()).dot(along), edge.dot(there));
        turn.rotateAxis(share * Mth.clamp(radians, -mostRadians, mostRadians), shape.toPoint());
    }

    /** 0 to 1, held there, and back. */
    private static float looks(float ticks) {
        if (ticks <= 0) {
            return 0;
        }
        float share = ticks < LOOKS_THERE_TICKS ? ticks / LOOKS_THERE_TICKS
                : Mth.clamp(1 - (ticks - LOOKS_THERE_TICKS - LOOKS_STILL_TICKS) / LOOKS_BACK_TICKS, 0, 1);
        return share * share * (3 - 2 * share);
    }

    private static float trembleDegrees(Mood mood, float partialTick) {
        float most = 0;
        if (mood.phase() == WillPhase.PULL) {
            most = 0.5F * mood.will(partialTick);
        } else if (mood.phase() == WillPhase.FIT) {
            most = 0.4F;
        }
        float stuck = mood.since(Moment.STUCK, partialTick);
        if (stuck >= STUCK_TREMBLES_FROM_TICKS) {
            most = Math.max(most, 1.5F * (1 - (stuck - STUCK_TREMBLES_FROM_TICKS) / (Moment.STUCK.ticks() - STUCK_TREMBLES_FROM_TICKS)));
        }
        if (mood.since(Moment.FIT_COMING, partialTick) >= 0 || mood.since(Moment.SHEATHED_AGAINST_ITS_WILL, partialTick) >= 0) {
            most = Math.max(most, 1.2F);
        }
        if (mood.since(Moment.CROSSING, partialTick) >= 0) {
            most = Math.max(most, CROSSED_TREMBLES_DEGREES);
        }
        float tamed = mood.since(Moment.TAMED, partialTick);
        if (tamed >= 0 && tamed < TAMED_TREMBLES_TICKS) {
            most = Math.max(most, 1.2F * (1 - tamed / TAMED_TREMBLES_TICKS));
        }
        float movedOver = mood.since(Moment.MOVED_OVER, partialTick);
        return movedOver < 0 ? most
                : Math.max(most, CROSSED_TREMBLES_DEGREES * Math.max(0, 1 - movedOver / CROSSED_TREMBLES_AFTER_TICKS));
    }

    /** 0 to 1 and back. */
    private static float givesWay(float ticks) {
        if (ticks < 0) {
            return 0;
        }
        float back = Mth.clamp((ticks - GIVES_WAY_TICKS) / COMES_BACK_TICKS, 0, 1);
        return Math.min(ticks / GIVES_WAY_TICKS, 1) * (1 - back * back * (3 - 2 * back));
    }
}
