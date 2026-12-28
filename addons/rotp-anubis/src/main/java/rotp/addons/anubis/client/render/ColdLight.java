package rotp.addons.anubis.client.render;

import java.util.List;

/**
 * The light that runs once along a cutting edge: white in front, and behind it a tail that goes out in violet. It goes in steps, for
 * it is made of the sword's own texels.
 */
final class ColdLight {
    /** From when its head leaves the guard until its tail has left the point. */
    static final float TICKS = 4;
    static final int NONE = -1;
    /** Of the blade. */
    private static final float TAIL_SHARE = 0.4F;
    /** From the head backward: how much of it lies over the sword's own tone, and the light it gives. */
    private static final float[] SHARE = {1, 1, 1, 1, 0.85F, 0.7F, 0.5F, 0.3F};
    private static final int[] LIGHT = {15, 14, 12, 11, 9, 7, 5, 0};

    private ColdLight() {}

    /**
     * @param along 0 where it sets out, 1 where it arrives
     * @param run how far it has got: 0 when it sets out, 1 when it is gone; anything else when there is none
     * @return which step of it lies there, or {@link #NONE}
     */
    static int step(float along, float run) {
        if (run < 0 || run > 1) {
            return NONE;
        }
        float behindHead = run * (1 + TAIL_SHARE) - along;
        return behindHead < 0 || behindHead >= TAIL_SHARE ? NONE : (int) (behindHead / TAIL_SHARE * SHARE.length);
    }

    static float share(int step) {
        return SHARE[step];
    }

    static int light(int step) {
        return LIGHT[step];
    }

    static int tone(List<Integer> tones, int step) {
        return tones.get(step);
    }
}
