package rotp.addons.ger.client.evolution.real;

import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A box model as plain numbers, in the space of Minecraft's model parts: blocks, y down, the front at -z, the model's own
 * left at +x. Whoever has the real model fills it in; nothing here knows Minecraft.
 *
 * @param bones parents before their children
 */
public record EvoModel(List<Bone> bones, List<Face> faces) {
    /**
     * @param parent its index, -1 for none
     * @param rest   from the bone's space into the model's, unposed
     * @param fixed  it never moves on its parent: it only holds a cube that stands askew
     */
    public record Bone(String name, int parent, Matrix4f rest, boolean fixed) {}

    /**
     * A rectangle of a cube in its bone's space: the corner {@code at} of the lowest texel and the two edges from there, with
     * the texture's part it shows (0 to 1; the edges run along u and v, which may go backwards).
     */
    public record Face(int bone, Vector3f at, Vector3f alongU, Vector3f alongV, Vector3f normal, float u0, float v0, float u1,
            float v1) {}

    /** The texture, by texel. */
    public interface Skin {
        int width();

        int height();

        /** Whether anything is drawn of this texel. */
        boolean opaque(int x, int y);

        /** Whether a crack of the last stage runs over this texel. */
        boolean cracked(int x, int y);
    }

    /** The rigid pieces of a humanoid Stand, each by the bone that carries it. */
    public enum Part {
        HEAD("head_rot"), CHEST("torso_no_arms"), WAIST("torso_lower"),
        RIGHT_ARM("right_arm"), RIGHT_FOREARM("right_arm_bend"), LEFT_ARM("left_arm"), LEFT_FOREARM("left_arm_bend"),
        RIGHT_THIGH("right_leg"), RIGHT_SHIN("right_leg_bend"), LEFT_THIGH("left_leg"), LEFT_SHIN("left_leg_bend");

        final String bone;

        Part(String bone) {
            this.bone = bone;
        }
    }

    int bone(String name) {
        for (int i = 0; i < bones.size(); i++) {
            if (bones.get(i).name.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** The bone that carries this part, -1 when the model has none of that name. */
    public int carrier(Part part) {
        return bone(part.bone);
    }

    /** How long a part is from its joint to the next one, in blocks; 1 for one whose length does not matter. */
    float length(Part part) {
        return switch (part) {
            case RIGHT_THIGH, RIGHT_SHIN -> joint(Part.RIGHT_THIGH, Part.RIGHT_SHIN);
            case LEFT_THIGH, LEFT_SHIN -> joint(Part.LEFT_THIGH, Part.LEFT_SHIN);
            default -> 1.0F;
        };
    }

    // both of a leg's pieces are as long as each other
    private float joint(Part upper, Part lower) {
        return between(carrier(lower), carrier(upper)).getTranslation(new Vector3f()).length();
    }

    /** The part a bone moves with: its own, or the nearest above it; null for a bone above all of them. */
    Part partOf(int bone) {
        for (int b = bone; b >= 0; b = bones.get(b).parent) {
            for (Part part : Part.values()) {
                if (part.bone.equals(bones.get(b).name)) {
                    return part;
                }
            }
        }
        return null;
    }

    /** The bone itself, or the nearest above it that moves. */
    int moving(int bone) {
        int b = bone;
        while (bones.get(b).fixed && bones.get(b).parent >= 0) {
            b = bones.get(b).parent;
        }
        return b;
    }

    /** From one bone's space into another's, unposed. */
    Matrix4f between(int from, int into) {
        return new Matrix4f(bones.get(into).rest).invert().mul(bones.get(from).rest);
    }
}
