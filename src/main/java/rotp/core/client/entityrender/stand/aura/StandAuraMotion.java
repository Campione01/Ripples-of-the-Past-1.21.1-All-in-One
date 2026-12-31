package rotp.core.client.entityrender.stand.aura;

import java.util.IdentityHashMap;
import java.util.Map;

import org.joml.Vector3f;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.MathUtil;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * How a body moves, as its aura takes it: its way through the world, smoothed. The band is longer behind the body by 22 % at a
 * walk, 37 % at a sprint and 42 % at full speed (STRENGTH), and shorter ahead of it by TRAIL_FRONT of that
 * (stand_aura_composite.fsh). It goes by the body's own ticks, as the aura's patterns do, so it is the same at any frame rate
 * and stands still with the body in a pause or in stopped time. Client, render thread.
 */
final class StandAuraMotion {
    /** At rest, always: no uniform differs from an aura that knows nothing of movement. */
    static final StandAuraMotion REST = new StandAuraMotion();

    /** How much longer the band is behind the movement at full speed, as a share of its width. */
    static final float STRENGTH = 0.42F;
    /** How much stronger the band's edge is at full speed. */
    static final float EDGE_GAIN = 0.2F;
    /** How much faster the patterns flow at full speed. */
    static final float FLOW_GAIN = 0.4F;
    /**
     * Up to the first speed nothing answers, from the second on it grows no more, with a smooth curve between them. Sneaking is
     * 0.065, walking 0.216, sprinting 0.281, sprinting with Speed II 0.393. That sprinting is told from standing at a glance and
     * walking stays slight, both have to lie on its steep part.
     */
    private static final double REST_BLOCKS_PER_TICK = 0.09D;
    private static final double FULL_BLOCKS_PER_TICK = 0.33D;
    /** Farther in one tick than a run, a flight, a dash or the longest fall (3.92) takes a body: a teleport or a rewind. */
    static final double JUMP_BLOCKS_PER_TICK = 5.0D;
    /** What is left of the way to the goal after a tick, in each of two steps: 0.1 s to answer, 0.2 s to settle. */
    private static final double KEPT_RISING = Math.exp(-0.05D / 0.1D);
    private static final double KEPT_SETTLING = Math.exp(-0.05D / 0.2D);
    private static final double NOTHING_LEFT = 0.002D;
    /** A body not drawn for this long has moved out of what is known of it. */
    private static final int LOST_TICKS = 20;
    /** A Stand glides out of its user as it is called. */
    private static final int CALLED_TICKS = 10;
    /** A block's size on the screen, in shape units, from which a body answers wholly, and below which not at all. */
    private static final float NEAR_BLOCK_SCALE = 0.07F;
    private static final float FAR_BLOCK_SCALE = 0.025F;
    private static final int FORGET_AFTER_FRAMES = 240;

    private static final Map<Entity, StandAuraMotion> BY_BODY = new IdentityHashMap<>();
    private static long frame;

    private Vec3 lagging = Vec3.ZERO;
    private Vec3 before = Vec3.ZERO;
    private Vec3 now = Vec3.ZERO;
    private double flowBefore;
    private double flowNow;

    private long seenFrame;
    private int tick = Integer.MIN_VALUE;
    private Vec3 place = Vec3.ZERO;
    /** Whom a Stand follows, where they stood, and its place beside them as they look; null for a body by itself. */
    private LivingEntity user;
    private Vec3 userPlace = Vec3.ZERO;
    private Vec3 beside = Vec3.ZERO;

    StandAuraMotion() {}

    /** The body's motion up to its last tick. The one the camera looks out of is at rest: nothing of its aura may cross the view. */
    static StandAuraMotion of(Entity body) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (!camera.isDetached() && camera.getEntity() == body) {
            return REST;
        }
        StandAuraMotion motion = BY_BODY.computeIfAbsent(body, key -> new StandAuraMotion());
        motion.seenFrame = frame;
        motion.follow(body);
        return motion;
    }

    private void follow(Entity body) {
        int ticks = body.tickCount - tick;
        if (ticks == 0) {
            return;
        }
        boolean called = body instanceof StandEntity && body.tickCount < CALLED_TICKS;
        boolean known = ticks > 0 && ticks <= LOST_TICKS && !called;
        LivingEntity follows = body instanceof StandEntity stand && stand.isFollowingUser() ? stand.getUser() : null;
        Vec3 way;
        if (follows != null) {
            // Its place turns with the user's look, which is no movement: only what changes beside the user counts.
            float look = follows.getYRot() * MathUtil.DEG_TO_RAD;
            Vec3 at = follows.position();
            Vec3 besideNow = body.position().subtract(at).yRot(look);
            way = follows == user
                    ? overGround(follows, at.subtract(userPlace)).add(besideNow.subtract(beside).yRot(-look))
                    : overGround(body, body.position().subtract(place));
            userPlace = at;
            beside = besideNow;
        }
        else {
            way = overGround(body, body.position().subtract(place));
        }
        user = follows;
        place = body.position();
        tick = body.tickCount;
        if (known) {
            advance(ticks, way);
        }
        else {
            rest();
        }
    }

    /** On the ground a way up or down is a step or a slab, not a jump. */
    private static Vec3 overGround(Entity body, Vec3 way) {
        return body.getRootVehicle().onGround() ? new Vec3(way.x, 0.0D, way.z) : way;
    }

    /** @param way what the body has gone in these ticks, in blocks */
    void advance(int ticks, Vec3 way) {
        double blocks = way.length() / ticks;
        if (blocks > JUMP_BLOCKS_PER_TICK) {
            rest();
            return;
        }
        double speed = Mth.clamp((blocks - REST_BLOCKS_PER_TICK) / (FULL_BLOCKS_PER_TICK - REST_BLOCKS_PER_TICK), 0.0D, 1.0D);
        Vec3 goal = way.normalize().scale(speed * speed * (3.0D - 2.0D * speed));
        for (int i = 0; i < ticks; i++) {
            before = now;
            flowBefore = flowNow;
            lagging = toward(goal, lagging);
            now = toward(lagging, now);
            if (goal.lengthSqr() == 0.0D && lagging.length() < NOTHING_LEFT && now.length() < NOTHING_LEFT) {
                lagging = Vec3.ZERO;
                now = Vec3.ZERO;
            }
            flowNow += now.length() * FLOW_GAIN;
        }
    }

    private static Vec3 toward(Vec3 goal, Vec3 from) {
        double kept = goal.lengthSqr() > from.lengthSqr() ? KEPT_RISING : KEPT_SETTLING;
        return goal.add(from.subtract(goal).scale(kept));
    }

    /** What it has flowed ahead of the clock stays, or the pattern would jump. */
    private void rest() {
        lagging = Vec3.ZERO;
        before = Vec3.ZERO;
        now = Vec3.ZERO;
        flowBefore = flowNow;
    }

    /** How fast it goes, 0 at rest to 1 at full speed and above. */
    float speed(float partialTick) {
        return (float) before.lerp(now, partialTick).length();
    }

    /** What the edge's opacity is multiplied by. */
    float edge(float partialTick) {
        return 1.0F + EDGE_GAIN * speed(partialTick);
    }

    /** How many ticks the patterns are ahead of the body's own clock. */
    double flowTicks(float partialTick) {
        return Mth.lerp(partialTick, flowBefore, flowNow);
    }

    /**
     * Where the band trails to on the screen, against the movement: x to the right, y up, the length how much longer it is
     * there, as a share of its width.
     *
     * @param left       the camera's, as {@link Camera#getLeftVector}
     * @param blockScale a block's size at the body, in shape units: far and small, the band has no texels for this
     */
    float[] trail(float partialTick, Vector3f left, Vector3f up, float blockScale) {
        Vec3 motion = before.lerp(now, partialTick);
        if (motion.lengthSqr() == 0.0D) {
            return new float[2];
        }
        double strength = STRENGTH * answer(blockScale);
        return new float[] {
                (float) (strength * (motion.x * left.x() + motion.y * left.y() + motion.z * left.z())),
                (float) (-strength * (motion.x * up.x() + motion.y * up.y() + motion.z * up.z()))};
    }

    /** What the band's width can be multiplied by at most, whichever way the camera looks, at any moment of this tick. */
    float longest(float blockScale) {
        double speed = Math.sqrt(Math.max(before.lengthSqr(), now.lengthSqr()));
        return (float) (1.0D + STRENGTH * answer(blockScale) * speed);
    }

    private static float answer(float blockScale) {
        float near = Mth.clamp((blockScale - FAR_BLOCK_SCALE) / (NEAR_BLOCK_SCALE - FAR_BLOCK_SCALE), 0.0F, 1.0F);
        return near * near * (3.0F - 2.0F * near);
    }

    static void endFrame() {
        frame++;
        BY_BODY.entrySet().removeIf(entry ->
                frame - entry.getValue().seenFrame > FORGET_AFTER_FRAMES || entry.getKey().isRemoved());
    }

    static void clear() {
        BY_BODY.clear();
    }
}
