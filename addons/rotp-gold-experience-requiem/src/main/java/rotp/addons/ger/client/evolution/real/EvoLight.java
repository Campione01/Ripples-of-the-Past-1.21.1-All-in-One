package rotp.addons.ger.client.evolution.real;

/**
 * How strong each part of the evolution's picture is, by the tick of GerEvolutionTimeline. The warm light is inside him, gets
 * out, and comes to rest in Requiem; it swells at every chime of the cracks. The cold one belongs to the two in the air.
 */
public final class EvoLight {
    /** The ticks of the chimes (GerEvolutionClient plays them). */
    public static final int[] CHIMES = {56, 70, 82, 92, 100, 106, 110, 114, 117};
    private static final float IMPACT = 28.0F;
    private static final float BREAKS = 120.0F;

    private EvoLight() {}

    /** The light at the wound that falls on everything round it. */
    public static float wound(float t) {
        if (t < IMPACT) {
            return 0.0F;
        }
        float held = along(t, 28, 2.8F, 31, 1.35F, 38, 1.15F, 52, 1.35F, 118, 1.6F, 120, 2.2F, 130, 1.2F, 160, 1.0F, 205, 0.7F, 232, 0.25F, 270, 0.0F);
        return held + 0.5F * swell(t);
    }

    /** What glows in the depth of the cracks. */
    public static float cracks(float t) {
        return along(t, 28, 0.0F, 34, 0.8F, 104, 1.0F, 119, 1.3F, 135, 1.0F, 190, 0.8F, 205, 0.5F) + 0.5F * swell(t);
    }

    /** The arrow's light that goes up the raised forearm, and how far up it is, 0 at the wrist. */
    public static float vein(float t) {
        return along(t, 158, 0.0F, 166, 1.0F, 188, 0.85F, 202, 0.0F);
    }

    static float veinWay(float t) {
        return along(t, 163, 0.0F, 198, 1.0F);
    }

    /** By day: how much clearer the light in the cracks is while the face opens, 0 to 1. */
    static float clear(float t) {
        return along(t, 122, 0.0F, 127, 1.0F, 156, 1.0F, 164, 0.0F);
    }

    /** By day: how much more of the wound's light his chin and arms throw back while he is bent over it, 0 to 1. */
    static float reflex(float t) {
        return along(t, 44, 0.0F, 54, 1.0F, 80, 0.8F, 112, 0.0F);
    }

    /** The haze about him that takes the light. */
    public static float haze(float t) {
        return along(t, 30, 0.0F, 52, 0.2F, 118, 0.45F, 126, 0.7F, 160, 0.55F, 205, 0.4F, 235, 0.0F);
    }

    /** How many of the golden dust's grains are about. */
    public static float dust(float t) {
        return along(t, 30, 0.0F, 46, 0.22F, 110, 0.6F, 124, 1.0F, 200, 1.0F, 244, 0.0F);
    }

    /** The light that streams out of the gaps. */
    public static float shafts(float t) {
        return along(t, 28, 1.3F, 32, 0.9F, 52, 0.85F, 116, 1.0F, 121, 1.35F, 132, 0.7F, 165, 0.45F, 205, 0.15F, 225, 0.0F);
    }

    /** How far whatever glows or drifts before the face keeps away from it: the mask opens there. */
    public static float face(float t) {
        return along(t, 40, 0.0F, 60, 0.45F, 126, 0.55F, 134, 1.0F, 200, 1.0F, 240, 0.8F);
    }

    /** Thin white smoke out of the cracks. */
    public static float smoke(float t) {
        return along(t, 58, 0.0F, 76, 0.55F, 118, 1.0F, 165, 0.9F, 196, 0.25F, 208, 0.0F);
    }

    /** The mist that lies about their feet. */
    public static float mist(float t) {
        return along(t, 28, 0.0F, 60, 1.0F, 200, 1.0F, 230, 0.0F);
    }

    /** The flame round the two who rise. */
    public static float flame(float t) {
        return along(t, 209, 0.0F, 234, 1.0F, 284, 1.0F, 299, 0.0F);
    }

    /** How high that flame reaches, 0 to 1: it catches low and grows. */
    public static float reach(float t) {
        return along(t, 212, 0.35F, 244, 1.0F, 280, 1.0F, 300, 0.65F);
    }

    /** What has become of the warm light in it: 0 as it catches, gold like the light before it, 1 cold and white. */
    public static float cold(float t) {
        return along(t, 217, 0.0F, 241, 1.0F);
    }

    /** One of {@code count} golden clouds beside and behind them: they come one after the other and go together. */
    public static float cloud(int band, int count, float t) {
        float from = 218.0F + 14.0F * band / count;
        return along(t, from, 0.0F, from + 24.0F, 1.0F, 278, 1.0F, 298, 0.0F);
    }

    /** The pale dust that rises past them, how much of it there is. */
    public static float motes(float t) {
        return along(t, 212, 0.0F, 240, 1.0F, 276, 1.0F, 298, 0.0F);
    }

    /** How far the splinters of the ground have sunk back to it, 0 to 1. */
    public static float sunk(float t) {
        return along(t, 278, 0.0F, 300, 1.0F);
    }

    /** 1 at a chime, gone six ticks later. */
    public static float swell(float t) {
        float most = 0.0F;
        for (int chime : CHIMES) {
            if (t >= chime) {
                most = Math.max(most, (float) Math.exp(-(t - chime) / 3.0F) * Math.min(1.0F, (t - chime) * 1.5F + 0.25F));
            }
        }
        return t < BREAKS + 6 ? most : 0.0F;
    }

    /** Between pairs of a tick and a value, eased; the first and the last value hold outside. */
    static float along(float t, float... keys) {
        if (t <= keys[0]) {
            return keys[1];
        }
        for (int k = 2; k < keys.length; k += 2) {
            if (t < keys[k]) {
                float x = (t - keys[k - 2]) / (keys[k] - keys[k - 2]);
                return keys[k - 1] + (keys[k + 1] - keys[k - 1]) * x * x * (3.0F - 2.0F * x);
            }
        }
        return keys[keys.length - 1];
    }
}
