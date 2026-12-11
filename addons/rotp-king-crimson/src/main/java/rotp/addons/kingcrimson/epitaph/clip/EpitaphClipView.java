package rotp.addons.kingcrimson.epitaph.clip;

import java.util.Locale;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * How the caster's client shows a clip of Epitaph: its timing, the strength of its overlay and its filter, and the
 * mapping from what the eye of the future sees to the screen of now. No client imports: the client reads these and a
 * server game test checks them.
 */
public final class EpitaphClipView {
    public static final int FADE_OUT_TICKS = 5;
    public static final int FILTER_FADE_IN_TICKS = 4;
    public static final int FILTER_RGB = 0xDC143C;
    public static final float FILTER_ALPHA = 0.20F;
    public static final int MIN_OPACITY = 10;
    public static final int MAX_OPACITY = 100;
    public static final int HINT_PERIOD_TICKS = 40;

    private EpitaphClipView() {}

    /**
     * Whether the faces of a phantom over the eye of the future are drawn in a clip: a shot's are, or the arrow of a
     * dodge would vanish as it passes his eye (revision 3, §11.7); a body's are not, they would fill the view.
     */
    public static boolean keepsNearTheEye(net.minecraft.world.entity.Entity puppet) {
        return puppet instanceof net.minecraft.world.entity.projectile.Projectile;
    }

    /**
     * The time of a clip being shown, in ticks from its first frame: frame k is applied in the client tick that makes the
     * age k + 1, and is shown until the next one. Negative before the first frame.
     */
    public static float playbackTime(int age, float partialTick) {
        return age - 1 + partialTick;
    }

    /** Whether a clip has been shown to its end: its last frame stays for its whole tick, the fade with it. */
    public static boolean played(int age, int length) {
        return age >= length + 1;
    }

    /** How many ticks after its decision a clip of this length has been shown to its end ({@link #played}). */
    public static int playedAfter(int length) {
        return length + 1;
    }

    /** The longest clip that has been shown to its end within this many ticks of its decision: the inverse of {@link #playedAfter}. */
    public static int longestPlayedWithin(int ticks) {
        return ticks - 1;
    }

    /** 1 while the clip plays, falling to 0 over its last ticks; 0 before it and after it. */
    public static float fade(float age, int length) {
        if (age < 0.0F || age >= length) {
            return 0.0F;
        }
        return Math.min(1.0F, (length - age) / FADE_OUT_TICKS);
    }

    /** The opacity of the overlay: the client's setting, as a share, with the fade. */
    public static float overlayAlpha(int opacityPercent, float age, int length) {
        int percent = Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, opacityPercent));
        return percent / 100.0F * fade(age, length);
    }

    /** The crimson filter: in over its first ticks, out with the clip. */
    public static float filterAlpha(float age, int length) {
        return FILTER_ALPHA * Math.min(1.0F, Math.max(0.0F, age) / FILTER_FADE_IN_TICKS) * fade(age, length);
    }

    /** The countdown to the clip's moment, in seconds of game time, one decimal; null once it would read 0.0. */
    public static String countdown(int dueInTicks, float age) {
        float left = dueInTicks - age;
        String seconds = String.format(Locale.ROOT, "%.1f", Math.max(0.0F, left) / 20.0F);
        return left > 0.0F && !"0.0".equals(seconds) ? seconds : null;
    }

    /**
     * The cheap test before a phantom is drawn from the eye of the future: not behind that eye and within the distance.
     * The look is a unit vector.
     */
    public static boolean inFront(Vec3 eye, Vec3 look, AABB box, double maxDistance) {
        Vec3 centre = box.getCenter();
        Vec3 to = centre.subtract(eye);
        double radius = 0.5D * Math.sqrt(box.getXsize() * box.getXsize() + box.getYsize() * box.getYsize()
                + box.getZsize() * box.getZsize());
        return to.dot(look) > -radius && to.length() - radius <= maxDistance;
    }

    /** The orientation of a camera with this yaw and pitch, as the game builds it (Camera.setRotation). */
    public static Quaterniond orientation(float yaw, float pitch) {
        return new Quaterniond().rotationYXZ(Math.PI - Math.toRadians(yaw), -Math.toRadians(pitch), 0.0D);
    }

    /**
     * Where a point the eye of the future sees must stand for the eye of now to see it at the same place on the screen:
     * now + R(now) · R(future)⁻¹ · (point − future).
     */
    public static Vec3 remap(Vec3 point, Vec3 futureEye, Quaterniond future, Vec3 eye, Quaterniond now) {
        Vector3d relative = new Vector3d(point.x - futureEye.x, point.y - futureEye.y, point.z - futureEye.z);
        future.transformInverse(relative);
        now.transform(relative);
        return new Vec3(eye.x + relative.x, eye.y + relative.y, eye.z + relative.z);
    }

    /** A direction turned the same way: a velocity. */
    public static Vec3 turn(Vec3 direction, Quaterniond future, Quaterniond now) {
        Vector3d turned = new Vector3d(direction.x, direction.y, direction.z);
        future.transformInverse(turned);
        now.transform(turned);
        return new Vec3(turned.x, turned.y, turned.z);
    }

    /** Whether the eye sees any of the box's feet, middle and top, past the blocks between: one that sees none is hidden. */
    public static boolean seen(BlockGetter level, Vec3 eye, AABB box) {
        Vec3 centre = box.getCenter();
        Vec3[] points = { new Vec3(centre.x, box.minY + 0.1D, centre.z), centre, new Vec3(centre.x, box.maxY - 0.1D, centre.z) };
        for (Vec3 point : points) {
            if (level.clip(new ClipContext(eye, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()))
                    .getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }
}
