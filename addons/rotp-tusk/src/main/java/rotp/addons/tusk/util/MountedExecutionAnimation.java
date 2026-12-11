package rotp.addons.tusk.util;

public final class MountedExecutionAnimation {
    public static final int FLIP_START = 4;
    public static final int HOVER_START = 16;
    public static final int POSE2_END = 38;
    public static final int READY = 42;
    public static final int FIRE = 54;
    public static final int RECOIL_END = 58;
    public static final int RETURN_START = 60;
    public static final int RETURN_ROLL_START = 63;
    public static final int END = 79;
    private static final float[] ROT_T = new float[]{0.0F, 4.0F, 7.0F, 10.0F, 13.0F, 16.0F, 60.0F, 79.0F};
    private static final float[] ROT = new float[]{0.0F, 0.0F, -40.0F, -185.0F, -310.0F, -360.0F, -360.0F, -360.0F};
    private static final float[] LIFT_T = new float[]{0.0F, 2.0F, 4.0F, 7.0F, 10.0F, 13.0F, 16.0F, 20.0F, 60.0F, 79.0F};
    private static final float[] LIFT = new float[]{0.0F, -0.035F, 0.0F, 0.16F, 0.74F, 1.35F, 1.5F, 1.46F, 1.46F, 0.0F};
    private static final float[] TUCK_T = new float[]{0.0F, 4.0F, 7.0F, 10.0F, 13.0F, 16.0F, 60.0F, 79.0F};
    private static final float[] TUCK = new float[]{0.4F, 0.5F, 1.0F, 1.45F, 1.05F, 0.9F, 0.9F, 0.4F};
    private static final float[] FORWARD_T = new float[]{0.0F, 4.0F, 7.0F, 10.0F, 13.0F, 16.0F, 79.0F};
    private static final float[] FORWARD = new float[]{0.0F, 0.0F, 0.08F, 0.28F, 0.52F, 0.65F, 0.65F};
    private static final float[] TURN_T = new float[]{0.0F, 4.0F, 7.0F, 10.0F, 13.0F, 16.0F, 60.0F, 79.0F};
    private static final float[] TURN = new float[]{0.0F, 0.0F, 50.0F, 180.0F, 315.0F, 360.0F, 360.0F, 360.0F};

    private static float track(float tick, float[] times, float[] values) {
        if (tick <= times[0]) {
            return values[0];
        } else if (tick >= times[times.length - 1]) {
            return values[values.length - 1];
        } else {
            int i = 0;

            while (tick > times[i + 1]) {
                i++;
            }

            float span = times[i + 1] - times[i];
            float u = (tick - times[i]) / span;
            float u2 = u * u;
            float u3 = u2 * u;
            return (2.0F * u3 - 3.0F * u2 + 1.0F) * values[i]
                + (u3 - 2.0F * u2 + u) * span * slope(i, times, values)
                + (-2.0F * u3 + 3.0F * u2) * values[i + 1]
                + (u3 - u2) * span * slope(i + 1, times, values);
        }
    }

    private static float slope(int i, float[] times, float[] values) {
        if (i != 0 && i != times.length - 1) {
            float a = (values[i] - values[i - 1]) / (times[i] - times[i - 1]);
            float b = (values[i + 1] - values[i]) / (times[i + 1] - times[i]);
            return a * b <= 0.0F ? 0.0F : 2.0F * a * b / (a + b);
        } else {
            return 0.0F;
        }
    }

    private static float smooth(float value) {
        float p = Math.max(0.0F, Math.min(1.0F, value));
        return p * p * (3.0F - 2.0F * p);
    }

    public static float unfold(float tick) {
        return smooth((tick - 10.0F) / 8.0F);
    }

    public static float returnFold(float tick) {
        return smooth((tick - 60.0F) / 3.0F);
    }

    public static float skinWeight(float tick) {
        return smooth(tick / 4.0F) * (1.0F - smooth((tick - 77.0F) / 2.0F));
    }

    public static float ready(float tick) {
        return smooth((tick - 38.0F) / 4.0F);
    }

    public static float recoil(float tick) {
        float t = Math.max(0.0F, Math.min(1.0F, (tick - 54.0F) / 4.0F));
        return 1.0F - (float)Math.pow((double)(1.0F - t), 8.0);
    }

    public static float bank(float tick) {
        return (38.0F - 26.0F * ready(tick) + 12.0F * recoil(tick)) * unfold(tick) * (1.0F - smooth((tick - 60.0F) / 19.0F));
    }

    public static float standTurn(float tick) {
        return track(tick, TURN_T, TURN);
    }

    public static Pose at(float tick) {
        float settle = smooth((tick - 60.0F) / 19.0F);
        float weight = smooth(tick / 4.0F) * (1.0F - settle);
        if (!(tick >= 79.0F) && !(tick < 0.0F)) {
            float lift = track(tick, LIFT_T, LIFT);
            float roll = track(tick, ROT_T, ROT);
            float tuck = track(tick, TUCK_T, TUCK);
            if (tick >= 60.0F) {
                float reversed = Math.min(16.0F, 16.0F * (79.0F - tick) / 16.0F);
                lift = track(reversed, LIFT_T, LIFT) * 0.97333336F;
                roll = track(reversed, ROT_T, ROT);
                tuck = track(reversed, TUCK_T, TUCK);
            }

            return new Pose(lift, track(tick, FORWARD_T, FORWARD) * (1.0F - recoil(tick)), roll, tuck * weight, weight);
        } else {
            return new Pose(0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        }
    }

    private MountedExecutionAnimation() {
    }

    public static record Pose(float lift, float back, float roll, float tuck, float weight) {
    }
}
