package rotp.addons.tusk.util;

import java.util.Arrays;

import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ExecutionPlayerPose {
    private static final ThreadLocal<Sample> SAMPLES = new ThreadLocal<>();
    private static final Quaternionf BASIS = new Quaternionf(0.0F, (float)Math.sqrt(0.5), -((float)Math.sqrt(0.5)), 0.0F);
    private static final Vector3f WAIST = new Vector3f(0.0F, 12.0F, 0.0F);

    private static Vector3f minecraft(Vector3f p) {
        return new Vector3f(-p.x, -p.z, -p.y);
    }

    private static Quaternionf minecraft(Quaternionf q) {
        return new Quaternionf(BASIS).mul(q).mul(new Quaternionf(BASIS).conjugate()).normalize();
    }

    private static Frame[] frames(float age) {
        Sample cached = SAMPLES.get();
        if (cached != null && cached.age() == age) {
            return cached.frames();
        } else {
            int from = age < MountedExecutionAnimation.FIRE ? 0 : 1;
            int to = age < MountedExecutionAnimation.FIRE ? 1 : 2;
            float blend = age < MountedExecutionAnimation.FIRE ? MountedExecutionAnimation.ready(age) : MountedExecutionAnimation.recoil(age);
            Frame[] result = new Frame[ExecutionPoseKeyframes.NAMES.length];

            for (int i = 0; i < result.length; i++) {
                float[] a = ExecutionPoseKeyframes.VALUES[from][i];
                float[] b = ExecutionPoseKeyframes.VALUES[to][i];
                Vector3f p = new Vector3f(a[0], a[1], a[2]).lerp(new Vector3f(b[0], b[1], b[2]), blend);
                Quaternionf q = new Quaternionf(a[3], a[4], a[5], a[6]).slerp(new Quaternionf(b[3], b[4], b[5], b[6]), blend).normalize();
                if (age < 18.0F || age >= MountedExecutionAnimation.RETURN_START) {
                    String name = ExecutionPoseKeyframes.NAMES[i];

                    Vector3f start = switch (name) {
                        case "head" -> new Vector3f(0.0F, 0.0F, 12.0F);
                        case "rightArm" -> new Vector3f(5.0F, 0.0F, 10.0F);
                        case "leftArm" -> new Vector3f(-5.0F, 0.0F, 10.0F);
                        case "rightLeg" -> new Vector3f(1.9F, 0.0F, 0.0F);
                        case "leftLeg" -> new Vector3f(-1.9F, 0.0F, 0.0F);
                        default -> name.endsWith("Lower") ? new Vector3f(0.0F, 0.0F, -6.0F) : new Vector3f();
                    };

                    float rx = switch (name) {
                        case "rightArm", "leftArm" -> 1.4F;
                        case "rightArmLower", "leftArmLower" -> 1.2F;
                        case "rightLeg", "leftLeg" -> 1.6F;
                        case "rightLegLower", "leftLegLower" -> -1.8F;
                        default -> 0.0F;
                    };
                    float unfold = age < 18.0F ? MountedExecutionAnimation.unfold(age) : 1.0F - MountedExecutionAnimation.returnFold(age);
                    p = start.lerp(p, unfold);
                    q = new Quaternionf().rotationX(rx).slerp(q, unfold);
                }

                int parent = ExecutionPoseKeyframes.PARENTS[i];
                if (parent >= 0) {
                    Frame f = result[parent];
                    p = f.rotation().transform(p).add(f.position());
                    q = new Quaternionf(f.rotation()).mul(q).normalize();
                }

                result[i] = new Frame(p, q);
            }

            SAMPLES.set(new Sample(age, result));
            return result;
        }
    }

    public static Exact exact(String name, float age) {
        Frame[] f = frames(age);

        for (int i = 0; i < f.length; i++) {
            if (ExecutionPoseKeyframes.NAMES[i].equals(name)) {
                return new Exact(minecraft(f[i].position()).add(WAIST), minecraft(f[i].rotation()));
            }
        }

        throw new IllegalArgumentException(name);
    }

    private static Frame keyFrame(String name, int key) {
        Frame[] frames = new Frame[ExecutionPoseKeyframes.NAMES.length];

        for (int i = 0; i < frames.length; i++) {
            float[] a = ExecutionPoseKeyframes.VALUES[key][i];
            Vector3f p = new Vector3f(a[0], a[1], a[2]);
            Quaternionf q = new Quaternionf(a[3], a[4], a[5], a[6]);
            int parent = ExecutionPoseKeyframes.PARENTS[i];
            if (parent >= 0) {
                p = frames[parent].rotation().transform(p).add(frames[parent].position());
                q = new Quaternionf(frames[parent].rotation()).mul(q);
            }

            frames[i] = new Frame(p, q);
            if (ExecutionPoseKeyframes.NAMES[i].equals(name)) {
                return frames[i];
            }
        }

        throw new IllegalArgumentException(name);
    }

    /** 0.8.0 skinRotation: a leg's frame for the drawn skin, turned about its own axis so its front faces the torso's. */
    public static Quaternionf skinRotation(String name, float age) {
        Quaternionf q = exact(name, age).rotation();
        int index = name.contains("Leg") ? Arrays.asList(Facing.NAMES).indexOf(name) : -1;
        if (index < 0) {
            return q;
        }
        float a = Facing.TWISTS[index][0];
        float b = Facing.TWISTS[index][1];
        float c = Facing.TWISTS[index][2];
        float twist = age < 54.0F ? angle(a, b, MountedExecutionAnimation.ready(age)) : angle(b, c, MountedExecutionAnimation.recoil(age));
        twist *= MountedExecutionAnimation.unfold(age);
        twist *= 1.0F - MountedExecutionAnimation.returnFold(age);
        return q.rotateY(twist);
    }

    private static float frontTwist(String name, int key) {
        Quaternionf q = minecraft(keyFrame(name, key).rotation());
        Vector3f axis = q.transform(new Vector3f(0.0F, 1.0F, 0.0F));
        Vector3f front = q.transform(new Vector3f(0.0F, 0.0F, -1.0F));
        Vector3f desired = new Vector3f(0.0F, 0.0F, -1.0F);
        if (key == 0) {
            minecraft(keyFrame("torso", key).rotation()).transform(desired);
        }

        desired.sub(new Vector3f(axis).mul(desired.dot(axis)));
        if (desired.lengthSquared() < 1.0E-6F) {
            return 0.0F;
        }
        desired.normalize();
        return (float)Math.atan2((double)axis.dot(new Vector3f(front).cross(desired)), (double)front.dot(desired));
    }

    private static float angle(float from, float to, float t) {
        return from + (float)Math.atan2(Math.sin((double)(to - from)), Math.cos((double)(to - from))) * t;
    }

    private ExecutionPlayerPose() {
    }

    private static final class Facing {
        static final String[] NAMES = new String[]{"rightLeg", "rightLegLower", "leftLeg", "leftLegLower"};
        static final float[][] TWISTS = new float[4][3];

        static {
            for (int i = 0; i < NAMES.length; i++) {
                for (int key = 0; key < 3; key++) {
                    TWISTS[i][key] = frontTwist(NAMES[i], key);
                }
            }
        }
    }

    public static record Exact(Vector3f position, Quaternionf rotation) {
    }

    private static record Frame(Vector3f position, Quaternionf rotation) {
    }

    private static record Sample(float age, Frame[] frames) {
    }
}
