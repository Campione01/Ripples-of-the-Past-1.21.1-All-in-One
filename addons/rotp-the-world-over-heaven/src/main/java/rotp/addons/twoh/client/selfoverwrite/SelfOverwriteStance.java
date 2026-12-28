package rotp.addons.twoh.client.selfoverwrite;

import javax.annotation.Nullable;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Lays the user's clip over the pose Minecraft gave the body, so that walking, sneaking, riding, swimming and gliding go
 * on under it: the arm of the hand on the chest follows the chest wherever it is, the head and the other arm only lean.
 * Arithmetic only; the tests run it for every stance. Pivots are model pixels with y down, turns are radians, as
 * Minecraft's model parts hold them.
 */
final class SelfOverwriteStance {
    /** A shoulder of an upright body, from the middle: the clip's offsets count from here. */
    private static final float SHOULDER_X = 5.0F;
    private static final float SHOULDER_Y = 2.0F;
    /** Further down the chin would sink into the chest, further up the back of the head into the back. */
    private static final float HEAD_LOWEST = (float) Math.toRadians(45.0);
    private static final float HEAD_HIGHEST = (float) Math.toRadians(-80.0);
    /** A sneaking body is bent already. */
    private static final float SNEAKING_CHEST_SHARE = 0.4F;
    /**
     * An arm held out in front. No arm of Minecraft's, not even a swimmer's, and none of the clip's is turned as much as
     * half a turn away from it: measured from here the way from one to the other never flips to its other side.
     */
    private static final Quaternionf AHEAD = new Quaternionf().rotationX((float) (-Math.PI / 2.0));

    private SelfOverwriteStance() {}

    /** One part's pivot and turn. */
    static final class Joint {
        float x;
        float y;
        float z;
        float xRot;
        float yRot;
        float zRot;

        Joint at(float newX, float newY, float newZ) {
            x = newX;
            y = newY;
            z = newZ;
            return this;
        }

        Joint turned(float newXRot, float newYRot, float newZRot) {
            xRot = newXRot;
            yRot = newYRot;
            zRot = newZRot;
            return this;
        }

        Matrix4f matrix() {
            return new Matrix4f().translation(x, y, z).rotateZYX(zRot, yRot, xRot);
        }

        private Quaternionf rotation() {
            return new Quaternionf().rotationZYX(zRot, yRot, xRot);
        }
    }

    /** The body as Minecraft posed it; after {@link #lay} as it is drawn. The trunk is only read. */
    static final class Body {
        final Joint trunk = new Joint();
        final Joint head = new Joint();
        /** The arm whose hand lies on the chest, and its item's bone (offsets from where it rests). */
        final Joint arm = new Joint();
        final Joint item = new Joint();
        /** The other arm. */
        final Joint free = new Joint();
        /** The hinges of the laid arm's elbow and of the chest, X turns. */
        float elbow;
        float chest;
    }

    /** What the body is doing. {@code swimming} and {@code gliding} say how far it has turned flat for it, 0 to 1. */
    record Stance(boolean rightHand, float swimming, float gliding, boolean sneaking) {}

    /** A bone of the clip at one time: turn in radians, offset in model pixels with y down. */
    record Bone(float xRot, float yRot, float zRot, float x, float y, float z) {}

    /** The clip at one time; null for a bone it does not move. */
    interface Clip {
        @Nullable
        Bone bone(String name);
    }

    /** @param weight 0 to 1, how much of the clip shows */
    static void lay(Body body, Clip clip, Stance stance, float weight) {
        if (weight <= 0.0F) {
            return;
        }
        String side = stance.rightHand() ? "right" : "left";
        String other = stance.rightHand() ? "left" : "right";
        float upright = (1.0F - stance.swimming()) * (1.0F - stance.gliding());
        layArm(body, clip.bone(side + "_arm"), stance.rightHand() ? -SHOULDER_X : SHOULDER_X, weight);
        Bone elbow = clip.bone(side + "_arm_bend");
        body.elbow = elbow == null ? 0.0F : elbow.xRot() * weight;
        Bone item = clip.bone(side + "Item");
        if (item != null) {
            body.item.at(item.x() * weight, item.y() * weight, item.z() * weight)
                    .turned(item.xRot() * weight, item.yRot() * weight, item.zRot() * weight);
        }
        float lean = weight * upright;
        Bone free = clip.bone(other + "_arm");
        if (free != null) {
            Joint arm = body.free;
            arm.at(arm.x + free.x() * lean, arm.y + free.y() * lean, arm.z + free.z() * lean)
                    .turned(arm.xRot + free.xRot() * lean, arm.yRot + free.yRot() * lean, arm.zRot + free.zRot() * lean);
        }
        Bone head = clip.bone("head");
        if (head != null) {
            body.head.xRot += headTurn(head.xRot(), body.head.xRot) * lean;
            body.head.zRot += head.zRot() * lean;
        }
        Bone chest = clip.bone("torso_bend");
        body.chest = chest == null ? 0.0F : chest.xRot() * lean * (stance.sneaking() ? SNEAKING_CHEST_SHARE : 1.0F);
    }

    /** From Minecraft's arm to the clip's; the clip's arm hangs on the chest. */
    private static void layArm(Body body, @Nullable Bone bone, float shoulderX, float weight) {
        if (bone == null) {
            return;
        }
        Joint arm = body.arm;
        Vector3f pivot = body.trunk.matrix()
                .transformPosition(new Vector3f(shoulderX + bone.x(), SHOULDER_Y + bone.y(), bone.z()));
        Quaternionf laid = body.trunk.rotation()
                .mul(new Quaternionf().rotationZYX(bone.zRot(), bone.yRot(), bone.xRot()));
        setTurn(arm, turned(fromAhead(arm.rotation()).lerp(fromAhead(laid), weight)));
        arm.x += (pivot.x - arm.x) * weight;
        arm.y += (pivot.y - arm.y) * weight;
        arm.z += (pivot.z - arm.z) * weight;
    }

    /** A turn as seen from {@link #AHEAD}: its axis, as long as its angle in radians. */
    private static Vector3f fromAhead(Quaternionf turn) {
        Quaternionf d = new Quaternionf(AHEAD).conjugate().mul(turn);
        float sign = d.w < 0.0F ? -1.0F : 1.0F;
        float sin = (float) Math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z);
        float length = sin < 1.0E-6F ? 2.0F : 2.0F * (float) Math.atan2(sin, sign * d.w) / sin;
        return new Vector3f(d.x, d.y, d.z).mul(sign * length);
    }

    private static Quaternionf turned(Vector3f fromAhead) {
        float angle = fromAhead.length();
        return angle < 1.0E-6F ? new Quaternionf(AHEAD) : new Quaternionf(AHEAD)
                .rotateAxis(angle, fromAhead.x / angle, fromAhead.y / angle, fromAhead.z / angle);
    }

    private static float headTurn(float wanted, float look) {
        return wanted > 0.0F ? Math.max(0.0F, Math.min(wanted, HEAD_LOWEST - look))
                : Math.min(0.0F, Math.max(wanted, HEAD_HIGHEST - look));
    }

    // the quaternion's own getEulerAnglesZYX is wrong in JOML 1.10.5 (core OfficialPlayerBones)
    private static void setTurn(Joint joint, Quaternionf turn) {
        Matrix3f m = new Matrix3f().rotation(turn);
        float sin = Math.min(1.0F, Math.max(-1.0F, -m.m02()));
        joint.yRot = (float) Math.asin(sin);
        if (Math.abs(sin) < 0.999999F) {
            joint.xRot = (float) Math.atan2(m.m12(), m.m22());
            joint.zRot = (float) Math.atan2(m.m01(), m.m00());
        }
        else {
            joint.xRot = 0.0F;
            joint.zRot = (float) Math.atan2(-m.m10(), m.m11());
        }
    }
}
