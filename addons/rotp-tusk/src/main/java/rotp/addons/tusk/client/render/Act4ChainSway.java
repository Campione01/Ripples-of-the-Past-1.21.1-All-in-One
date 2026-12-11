package rotp.addons.tusk.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 0.8.2fix Act4IdlePose.apply lines 25-31: once the template holds ACT4, every segment of the twelve skirt chains
 * turns from hanging straight into a bell. It leans out from the middle of the two thigh pivots, sways sideways, and is
 * then pushed off the thigh-knee-foot axes of both legs. Everything is in model space, in blocks, from body_rot down
 * (0.8.2fix starts at its body, which is this rig's body_rot); each segment keeps its pivot and gets new angles.
 */
public final class Act4ChainSway {
    public static final float RADIUS = 0.235F;
    public static final float GAIN = 2.5F;
    public static final float REACH = 0.25F;
    public static final int ROUNDS = 3;
    private static final float[] ALONG = { 0.4F, 0.8F, 1.0F };
    private static final String[][] LEGS = {
            { "left_leg", "left_leg_bend", "leftleg3" }, { "right_leg", "right_leg_bend", "rifhtleg3" } };
    private static final Pattern CHAIN = Pattern.compile("act4_chain_(\\d+)_(\\w+)");

    private final ModelPart[] bones;
    private final int[] parents;
    private final int[] chains;
    private final int[] segments;
    private final float[][] held;
    private final int[][] legs;
    private final Matrix4f[] frames;
    private final Vector3f[][] joints = { { new Vector3f(), new Vector3f(), new Vector3f() },
            { new Vector3f(), new Vector3f(), new Vector3f() } };

    private Act4ChainSway(List<ModelPart> bones, List<Integer> parents, List<String> names,
            Map<String, float[]> template, int[][] legs) {
        int n = bones.size();
        this.bones = bones.toArray(ModelPart[]::new);
        this.parents = parents.stream().mapToInt(Integer::intValue).toArray();
        this.chains = new int[n];
        this.segments = new int[n];
        this.held = new float[n][];
        this.legs = legs;
        this.frames = new Matrix4f[n];
        for (int i = 0; i < n; i++) {
            frames[i] = new Matrix4f();
            Matcher m = CHAIN.matcher(names.get(i));
            float[] angles = template.get(names.get(i));
            chains[i] = m.matches() && angles != null && this.parents[i] >= 0 ? Integer.parseInt(m.group(1)) : -1;
            if (chains[i] >= 0) {
                String segment = m.group(2);
                segments[i] = segment.equals("root") ? 0 : segment.equals("mid") ? 1 : 2;
                held[i] = angles;
            }
        }
    }

    /**
     * The rig under top (this rig's body_rot) with the template's angles by bone name, or null when it has no chain
     * segment the template poses or lacks a leg bone.
     */
    @Nullable
    public static Act4ChainSway of(ModelPart top, Map<String, float[]> template) {
        List<ModelPart> bones = new ArrayList<>();
        List<Integer> parents = new ArrayList<>();
        List<String> names = new ArrayList<>();
        visit(top, "body_rot", -1, bones, parents, names);
        int[][] legs = new int[2][3];
        for (int side = 0; side < 2; side++) {
            for (int bone = 0; bone < 3; bone++) {
                legs[side][bone] = names.indexOf(LEGS[side][bone]);
                if (legs[side][bone] < 0) {
                    return null;
                }
            }
        }
        Act4ChainSway sway = new Act4ChainSway(bones, parents, names, template, legs);
        for (int chain : sway.chains) {
            if (chain >= 0) {
                return sway;
            }
        }
        return null;
    }

    private static void visit(ModelPart part, String name, int parent, List<ModelPart> bones, List<Integer> parents,
            List<String> names) {
        int index = bones.size();
        bones.add(part);
        parents.add(parent);
        names.add(name);
        part.children.forEach((childName, child) -> visit(child, childName, index, bones, parents, names));
    }

    /** Turns every chain segment as 0.8.2fix does, on the pose the rig holds now (template and breath applied). */
    public void apply(float age) {
        for (int i = 0; i < bones.length; i++) {
            ModelPart bone = bones[i];
            Matrix4f frame = parents[i] < 0 ? frames[i].identity() : frames[i].set(frames[parents[i]]);
            frame.translate(bone.x / 16.0F, bone.y / 16.0F, bone.z / 16.0F).rotateZYX(bone.zRot, bone.yRot, bone.xRot);
        }
        for (int side = 0; side < 2; side++) {
            for (int bone = 0; bone < 3; bone++) {
                frames[legs[side][bone]].getTranslation(joints[side][bone]);
            }
        }
        Vector3f hips = new Vector3f(joints[0][0]).add(joints[1][0]).mul(0.5F);
        for (int i = 0; i < bones.length; i++) {
            if (chains[i] < 0) {
                continue;
            }
            ModelPart bone = bones[i];
            float[] rest = held[i];
            Matrix4f frame = new Matrix4f(frames[parents[i]])
                    .translate(bone.x / 16.0F, bone.y / 16.0F, bone.z / 16.0F)
                    .rotateZYX(rest[2], rest[1], rest[0]);
            Vector3f start = frame.getTranslation(new Vector3f());
            Vector3f down = frame.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize();
            Vector3f direction = direction(start, down, hips, joints, age, chains[i], segments[i]);
            Quaternionf rotation = new Quaternionf().rotationTo(down, direction);
            Matrix4f desired = new Matrix4f().translation(start).rotate(rotation)
                    .translate(new Vector3f(start).negate()).mul(frame);
            Matrix4f local = new Matrix4f(frames[parents[i]]).invert().mul(desired);
            float[] angles = Act4IdlePose.euler(local.getNormalizedRotation(new Quaternionf()).normalize());
            bone.xRot = angles[0];
            bone.yRot = angles[1];
            bone.zRot = angles[2];
            frames[i].set(desired);
        }
    }

    /** The segment's direction: the bell's lean and sway from down, then off the legs. */
    public static Vector3f direction(Vector3f start, Vector3f down, Vector3f hips, Vector3f[][] legs, float age,
            int chain, int segment) {
        Vector3f away = away(start, down, hips, chain);
        return avoid(start, sway(down, away, age, chain, segment), away, legs);
    }

    public static float phase(float age, int chain, int segment) {
        return age * 0.065F + chain * 1.19F - segment * 0.65F;
    }

    /** How far the segment leans out from the hips, per unit of its hanging direction. */
    public static float outward(float phase) {
        return 0.2F + 0.055F * (float) Math.sin(phase);
    }

    /** How far it swings sideways; the lower the segment, the wider. */
    public static float swing(float phase, int segment) {
        return (0.035F + segment * 0.015F) * (float) Math.sin(phase * 0.73F);
    }

    /** Out from the hips across down, unit length; straight back or forward when the segment hangs over them. */
    public static Vector3f away(Vector3f start, Vector3f down, Vector3f hips, int chain) {
        Vector3f away = new Vector3f(start).sub(hips);
        away.fma(-away.dot(down), down);
        if (away.lengthSquared() < 1.0E-6F) {
            away.set(0.0F, 0.0F, chain < 6 ? -1.0F : 1.0F);
        }
        return away.normalize();
    }

    public static Vector3f sway(Vector3f down, Vector3f away, float age, int chain, int segment) {
        Vector3f tangent = new Vector3f(down).cross(away).normalize();
        float phase = phase(age, chain, segment);
        return new Vector3f(down).fma(outward(phase), away).fma(swing(phase, segment), tangent).normalize();
    }

    /**
     * Three rounds over both legs' thigh-knee and knee-foot axes: each of three points along the first REACH of the
     * segment that comes within RADIUS of an axis turns the direction away from it, GAIN times the overlap. The
     * direction changes in place, so later points see the turned one.
     */
    public static Vector3f avoid(Vector3f start, Vector3f direction, Vector3f away, Vector3f[][] legs) {
        for (int round = 0; round < ROUNDS; round++) {
            for (int side = 0; side < 2; side++) {
                for (int bone = 0; bone < 2; bone++) {
                    Vector3f a = legs[side][bone];
                    Vector3f ab = new Vector3f(legs[side][bone + 1]).sub(a);
                    for (float along : ALONG) {
                        Vector3f point = new Vector3f(start).fma(REACH * along, direction);
                        float t = Math.max(0.0F, Math.min(1.0F,
                                new Vector3f(point).sub(a).dot(ab) / Math.max(1.0E-6F, ab.lengthSquared())));
                        Vector3f correction = point.sub(new Vector3f(a).fma(t, ab));
                        float distance = correction.length();
                        if (distance < RADIUS) {
                            if (distance < 1.0E-6F) {
                                correction.set(away);
                            } else {
                                correction.div(distance);
                            }
                            direction.fma((RADIUS - distance) * GAIN, correction).normalize();
                        }
                    }
                }
            }
        }
        return direction;
    }
}
