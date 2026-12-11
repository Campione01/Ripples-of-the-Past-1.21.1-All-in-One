package rotp.addons.tusk.util;

public final class ExecutionCombatTiming {
    public static final int WINDUP = 0;
    public static final int BARRAGE = 1;
    public static final int HEAVY_WINDUP = 2;
    public static final int HEAVY_HIT = 3;
    public static final int HOLD = 4;
    public static final int DRILL = 5;
    public static final int HEAD = 6;
    public static final int RETURN = 7;
    public static final float HEAVY_IMPACT_CUE = 123.83333F;
    public static final float HEAVY_START_CUE = 117.83333F;
    public static final float DRILL_CUE = 123.83333F;
    public static final float HEAD_CUE = 160.6F;
    public static final float BURST_CUE = 162.2F;
    public static final float AUDIO_END_CUE = 229.17334F;
    public static final float HEAD_REVEAL_TICK = 0.6F;
    public static final float HEAD_LIFE_TICKS = 20.666666F;
    public static final float HEAD_SLOW_TICKS = 12.0F;
    public static final int HEAD_LAUNCH_TICK = 3;
    public static final float DRILL_VISUAL_TICKS = 18.0F;
    public static final float BUBBLE_CUE = 141.83333F;
    public static final float BREACH_HEAVY_IMPACT_CUE = LoveTrainBreachTiming.timecode(6, 11);
    public static final float BREACH_DRILL_CUE = LoveTrainBreachTiming.timecode(8, 1);

    public static int length(int stage) {
        return switch (stage) {
            case 0 -> 14;
            case 1 -> 117;
            case 2 -> 6;
            case 3 -> 1;
            case 4 -> 0;
            case 5 -> 36;
            case 6 -> 12;
            default -> 4;
        };
    }

    public static int length(int stage, boolean breach) {
        if (!breach) {
            return length(stage);
        } else {
            return switch (stage) {
                case 0 -> 0;
                case 1 -> 132;
                default -> length(stage);
                case 4 -> 23;
            };
        }
    }

    public static float bubbleStart(boolean breach) {
        return breach ? BREACH_DRILL_CUE + 18.0F : 141.83333F;
    }

    public static float bubbleBurst(boolean breach) {
        return breach ? LoveTrainBreachTiming.timecode(9, 5) : 162.2F;
    }

    public static float cueTicks(int stage, float age, boolean breach) {
        if (!breach) {
            return cueTicks(stage, age);
        } else if (stage == 0) {
            return age;
        } else {
            float base = 0.0F;

            for (int i = 1; i < stage; i++) {
                base += (float)length(i, true);
            }

            return base + age;
        }
    }

    public static float visualCue(int stage, float age, boolean breach) {
        float cue = cueTicks(stage, age, breach);
        if (!breach) {
            return cue;
        } else if (cue >= BREACH_DRILL_CUE) {
            return 123.83333F + cue - BREACH_DRILL_CUE;
        } else if (cue >= BREACH_HEAVY_IMPACT_CUE) {
            return 123.83333F;
        } else {
            float start = BREACH_HEAVY_IMPACT_CUE - 6.0F;
            return cue >= start ? 117.83333F + (cue - start) * 6.0F / 6.0F : cue * 117.83333F / start;
        }
    }

    public static float poseAge(int stage, float age, boolean breach) {
        return breach ? visualCue(stage, age, true) - cueTicks(stage, 0.0F) : age;
    }

    public static int headLaunchTick(boolean breach) {
        return 3;
    }

    public static float cueTicks(int stage, float age) {
        if (stage == 0) {
            return age - (float)length(0);
        } else {
            float base = 0.0F;

            for (int i = 1; i < stage; i++) {
                base += (float)length(i);
            }

            return base + age;
        }
    }

    public static float drillAge(int stage, float age) {
        return cueTicks(stage, age) - 123.83333F;
    }

    public static float entryBlend(float ticks) {
        float p = Math.max(0.0F, Math.min(1.0F, ticks / 2.4F));
        return p * p * (3.0F - 2.0F * p);
    }

    public static float progress(int stage, float ticks) {
        return Math.max(0.0F, Math.min(1.0F, ticks / (float)length(stage)));
    }

    public static float drillProgress(float ticks) {
        return Math.max(0.0F, Math.min(1.0F, ticks / 18.0F));
    }

    public static float shrink(float ticks) {
        float p = drillProgress(ticks);
        return 1.0F - p * p * (3.0F - 2.0F * p);
    }

    public static float drillAngle(float ticks) {
        float p = drillProgress(ticks);
        return (float)((Math.PI * 3) * (double)p * (double)p * (double)(2.0F - p));
    }

    public static boolean headVisible(float ticks) {
        return ticks >= 0.6F;
    }

    public static float headProgress(float ticks) {
        return Math.max(0.0F, Math.min(1.0F, (ticks - 0.6F) / 12.0F));
    }

    public static float headBurst(float ticks) {
        return Math.max(0.0F, Math.min(1.0F, (ticks - 0.6F - 12.0F) / 8.666666F));
    }

    public static float headScale(float ticks) {
        float p = headBurst(ticks);
        return 1.0F + 0.15F * headProgress(ticks) + 2.85F * p * p * (3.0F - 2.0F * p);
    }

    public static float headAlpha(float ticks) {
        if (!headVisible(ticks)) {
            return 0.0F;
        } else {
            float appear = Math.min(1.0F, (ticks - 0.6F) / 8.0F);
            float p = headBurst(ticks);
            return appear * (1.0F - p * p * (3.0F - 2.0F * p));
        }
    }

    public static boolean headAlive(float cue) {
        return cue >= 160.6F && cue < 181.26668F;
    }

    public static boolean exitRingDue(int age) {
        return age >= 1 && (float)age <= 18.0F;
    }

    public static boolean exitRingDue(int stage, int age) {
        return stage == 5 && exitRingDue(age);
    }

    public static float exitRingRadius(float p) {
        return 0.18F + 1.22F * p;
    }

    public static float exitRingAlpha(float p) {
        return 1.0F - p * p;
    }

    private ExecutionCombatTiming() {
    }
}
