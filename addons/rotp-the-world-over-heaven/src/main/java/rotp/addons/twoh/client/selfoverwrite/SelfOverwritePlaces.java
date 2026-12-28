package rotp.addons.twoh.client.selfoverwrite;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteLight.Place;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteLight.RimPoint;

/** Where the light is in the world: on the drawn chest, before a body that was not drawn, or before the user's own eyes. */
final class SelfOverwritePlaces {
    /** A player's model pixel in the world, in blocks, at scale 1. */
    static final double PIXEL_BLOCKS = 0.9375 / 16.0;
    /** The middle of the hand on the chest, in the body's pixels from between the shoulders: aside, down, out of the chest. */
    static final float PALM_ASIDE_PX = 0.6F;
    static final float PALM_DOWN_PX = 4.4F;
    static final float PALM_OUT_PX = 2.6F;
    /** The hand's outline on the chest for the right hand, in the body's pixels, with the light's strength there. */
    private static final float[][] OUTLINE = {
            {-3.4F, 2.0F, 0.0F}, {-1.6F, 2.0F, 0.55F}, {-0.1F, 2.3F, 0.9F}, {0.75F, 3.3F, 1.0F}, {0.8F, 4.6F, 1.0F},
            {0.4F, 5.7F, 0.95F}, {-0.9F, 6.5F, 0.7F}, {-2.6F, 7.0F, 0.35F}, {-4.0F, 7.4F, 0.0F}};
    /** The same along the arm the user sees themself, in blocks back from the hand's end. */
    private static final float[][] OWN_OUTLINE = {{0.10F, 1.0F}, {0.32F, 0.85F}, {0.60F, 0.0F}};
    private static final List<RimPoint> RIGHT_RIM = rim(1.0F);
    private static final List<RimPoint> LEFT_RIM = rim(-1.0F);

    /** An upright body that was not drawn: the chest's height as a share of its own, the light before a skin and a player's chest. */
    private static final double CHEST_HEIGHT_SHARE = 0.638;
    private static final double BEFORE_SKIN_BLOCKS = 0.04;
    private static final double PLAYER_CHEST_BLOCKS = 0.152;
    private static final double PLAYER_HEIGHT_BLOCKS = 1.8;

    /** The user sees a blow on their own body no lower than this: slopes from the middle of the view, and the nearest depth. */
    private static final double SEEN_DOWN = 0.50;
    private static final double SEEN_ASIDE = 0.55;
    private static final double SEEN_FROM_BLOCKS = 0.45;
    private static final double FULL_SIZE_FROM_BLOCKS = 1.6;

    private SelfOverwritePlaces() {}

    /**
     * The user's eyes in one frame.
     *
     * @param right       unit axes of the view
     * @param handToWorld a length across the view in the hands' pass times this covers as much of the screen in the
     *                    world's: the two fields of view differ
     */
    record Eyes(Vec3 at, Vec3 right, Vec3 up, Vec3 forward, double handToWorld) {
        /** From half the fields of view's tangents. */
        static double handToWorld(double worldTangent, double handTangent) {
            return worldTangent / handTangent;
        }

        private Vec3 world(double x, double y, double ahead) {
            return at.add(right.scale(x)).add(up.scale(y)).add(forward.scale(ahead));
        }

        /** A point of the hands' pass (view space) as a place of the world's: behind the same pixel, as far away. */
        Place ofHand(Vector3f view) {
            return new Place(world(view.x * handToWorld, view.y * handToWorld, -view.z), right, up, forward, handToWorld);
        }

        /** The user's own light falls on what is before them from here. */
        Vec3 lamp() {
            return world(0.0, -0.35, 0.45);
        }

        /** Where the user sees a blow on their own body: there, or at the lower part of their view when it is below it. */
        Place ofBlow(Vec3 point) {
            Vec3 d = point.subtract(at);
            double ahead = Math.max(d.dot(forward), SEEN_FROM_BLOCKS);
            double x = clamp(d.dot(right), ahead * SEEN_ASIDE);
            double y = clamp(d.dot(up), ahead * SEEN_DOWN);
            return new Place(world(x, y, ahead), right, up, forward, Math.min(1.0, ahead / FULL_SIZE_FROM_BLOCKS));
        }

        private static double clamp(double value, double limit) {
            return Math.max(-limit, Math.min(limit, value));
        }
    }

    /** The line of light round the hand on the chest, from its middle. */
    static List<RimPoint> chestRim(boolean rightHand) {
        return rightHand ? RIGHT_RIM : LEFT_RIM;
    }

    /** The line of light behind the hand the user sees, from their palm; {@code arm} and {@code palm} in view space. */
    static List<RimPoint> ownRim(Matrix4f arm, Vector3f palm) {
        Vector3f end = arm.transformPosition(new Vector3f(0.0F, SelfOverwriteHandView.HAND_END_PX / 16.0F, 0.0F));
        Vector3f along = arm.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F));
        List<RimPoint> rim = new ArrayList<>(OWN_OUTLINE.length);
        for (float[] p : OWN_OUTLINE) {
            rim.add(new RimPoint(end.x - along.x * p[0] - palm.x, end.y - along.y * p[0] - palm.y,
                    palm.z - end.z + along.z * p[0], p[1]));
        }
        return rim;
    }

    /**
     * Under the hand on the drawn chest.
     *
     * @param chest  from the body part's space (blocks, y down, the chest looks along -z) to the world round {@code origin}
     * @param size   the body's scale
     */
    static Place onChest(Matrix4f chest, Vec3 origin, boolean rightHand, double size) {
        Vector3f palm = chest.transformPosition(new Vector3f((rightHand ? PALM_ASIDE_PX : -PALM_ASIDE_PX) / 16.0F,
                PALM_DOWN_PX / 16.0F, -PALM_OUT_PX / 16.0F));
        return new Place(origin.add(palm.x, palm.y, palm.z), axis(chest, 1.0F, 0.0F, 0.0F), axis(chest, 0.0F, -1.0F, 0.0F),
                axis(chest, 0.0F, 0.0F, -1.0F), size);
    }

    /**
     * Before the chest of a body that was not drawn.
     *
     * @param bodyYRot degrees
     * @param player   a player's own shape: its chest is flatter than its box
     */
    static Place before(Vec3 feet, float bodyYRot, double width, double height, boolean player) {
        double size = size(height);
        Vec3 out = Vec3.directionFromRotation(0.0F, bodyYRot);
        double ahead = player ? PLAYER_CHEST_BLOCKS * size : width / 2.0 + BEFORE_SKIN_BLOCKS;
        return facing(feet.add(out.scale(ahead)).add(0.0, height * CHEST_HEIGHT_SHARE, 0.0), out, size);
    }

    /** Where the Stand's fist lands on its user. */
    static Place atFist(Vec3 fist, float standYRot, double userHeight) {
        return facing(fist, Vec3.directionFromRotation(0.0F, standYRot).reverse(), size(userHeight));
    }

    private static Place facing(Vec3 at, Vec3 out, double size) {
        return new Place(at, new Vec3(out.z, 0.0, -out.x), new Vec3(0.0, 1.0, 0.0), out, size);
    }

    /** The picture grows with the body, within what still reads as the same light. */
    private static double size(double height) {
        return Math.max(0.45, Math.min(1.6, height / PLAYER_HEIGHT_BLOCKS));
    }

    private static Vec3 axis(Matrix4f chest, float x, float y, float z) {
        Vector3f a = chest.transformDirection(new Vector3f(x, y, z)).normalize();
        return new Vec3(a.x, a.y, a.z);
    }

    private static List<RimPoint> rim(float side) {
        List<RimPoint> rim = new ArrayList<>(OUTLINE.length);
        for (float[] p : OUTLINE) {
            rim.add(new RimPoint(side * (p[0] - PALM_ASIDE_PX) * PIXEL_BLOCKS, (PALM_DOWN_PX - p[1]) * PIXEL_BLOCKS, 0.0, p[2]));
        }
        return List.copyOf(rim);
    }
}
