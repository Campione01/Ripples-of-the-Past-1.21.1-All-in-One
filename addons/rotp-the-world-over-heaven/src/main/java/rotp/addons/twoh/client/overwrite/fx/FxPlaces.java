package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector4f;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Where a write shows on a body, and where it shows to the one whose own eyes are in that body: in front of them,
 * never on them. Pure, in blocks and degrees.
 */
public final class FxPlaces {
    /** The game draws the first-person hands at this field of view, whatever the option says. */
    private static final double HANDS_FOV = 70;
    /** A sign may come this near, as a part of its usual distance: any nearer and the game would cut it off. */
    private static final double NEAREST = 0.12;
    /** From the middle of an item's model along the diagonal on which the game's tools lie, each way in its widths. */
    private static final float UP_THE_BLADE = 0.1F;
    /** So far down ItemInHandRenderer takes an arm that changes what it holds. */
    private static final float ARM_DOWN = 0.6F;

    /** A part of the view as {@link #inView} counts it: its middle, half its size, and how far ahead it stands. */
    public record Area(double x, double y, double halfWidth, double halfHeight, double ahead) {}

    private FxPlaces() {}

    /** The flash of a written hand: beside the hand itself, which would cover it. */
    public static Area besideHand(int side) {
        return new Area(0.284 * side, -0.135, 0.1, 0.1, 0.54);
    }

    /** The middle of what a body holds: {@code side} 1 in its right hand, -1 in its left. */
    public static Vec3 hand(Vec3 feet, float height, float yaw, int side) {
        double scale = height / 1.8, ahead = 0.45 * scale, aside = 0.35 * scale * side;
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        return feet.add(-sin * ahead - cos * aside, 0.75 * scale, cos * ahead - sin * aside);
    }

    /**
     * On the axis of a body, as high as what it wears in this slot; anything else that it has is at its breast.
     *
     * @param eyes how high its eyes are
     */
    public static Vec3 worn(Vec3 feet, float height, float eyes, @Nullable EquipmentSlot slot) {
        return feet.add(0, switch (slot) {
            case HEAD -> eyes;
            case LEGS -> 0.25 * height;
            case FEET -> 0.06 * height;
            case null, default -> 0.6 * height;
        }, 0);
    }

    /**
     * Where a thing in the viewer's hand is on the screen, as the game begins to draw it: at a point that lies on the blade of a
     * sword a little above its guard, and on anything else a little above its middle. While the thing changes, the game lowers
     * the arm for some ticks: the point is where the thing is held before and after that.
     *
     * @param toClip  what the hands are drawn with, projection times model view
     * @param arms    the pose before the arm is moved to its place
     * @param item    the pose the item's model is drawn in, its middle at the origin
     * @param lowered how far down the arm is now, 0 to 1
     * @return from the middle of the picture to the right and up, in halves of its width and of its height; null behind the eye
     */
    @Nullable
    public static Vector2f onScreen(Matrix4f toClip, Matrix4f arms, Matrix4f item, float lowered) {
        Vector4f at = item.transform(new Vector4f(UP_THE_BLADE, UP_THE_BLADE, 0, 1));
        new Matrix4f(arms).invert().transform(at);
        at.y += ARM_DOWN * lowered;
        toClip.transform(arms.transform(at));
        return at.w <= 1e-4F ? null : new Vector2f(at.x / at.w, at.y / at.w);
    }

    /** A point {@code ahead} of the eye that keeps its place on the screen, and beside the hands, at any field of view. */
    public static Vec3 inView(Vec3 eye, Vec3 look, Vec3 right, Vec3 up, double fov, double x, double y, double ahead) {
        double spread = Math.tan(Math.toRadians(fov / 2)) / Math.tan(Math.toRadians(HANDS_FOV / 2));
        return eye.add(look.scale(ahead)).add(right.scale(x * spread)).add(up.scale(y * spread));
    }

    /**
     * How much nearer and smaller, up to 1, a sign must be so that no block stands before it. {@code points} are its middle and
     * its corners; seen from the eye it keeps its place and its size.
     */
    public static float clear(BlockGetter level, Vec3 eye, Vec3... points) {
        double free = 1;
        for (Vec3 point : points) {
            var hit = level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
                    CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.MISS) {
                free = Math.min(free, hit.getLocation().distanceTo(eye) / point.distanceTo(eye));
            }
        }
        return free == 1 ? 1 : (float) Math.max(NEAREST, 0.9 * free);
    }

    /** Where to put what is drawn {@code towardEye} nearer to the eye, at most half the way, so that it is seen at {@code at}. */
    public static Vec3 behind(Vec3 eye, Vec3 at, double towardEye) {
        Vec3 way = at.subtract(eye);
        double length = way.length();
        return at.add(way.scale(Math.min(towardEye, length) / length));
    }
}
