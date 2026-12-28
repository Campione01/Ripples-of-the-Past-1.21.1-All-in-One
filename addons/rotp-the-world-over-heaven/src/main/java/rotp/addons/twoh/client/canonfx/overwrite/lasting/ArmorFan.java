package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import org.joml.Vector3f;

import net.minecraft.util.Mth;
import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * How the Aura Armor meets a blow, by the ticks since. The Stand is out while it works, so the aura burns round the body and
 * would swallow another flame: where the blow struck, the aura draws back and is dark for a moment, in it stands a small dense
 * core of the aura's lightest hue, and out of that tongues shoot past the aura's edge towards the blow. A weakened blow leaves
 * the core and very few tongues. Lengths in blocks, for a player's body, times {@code size}.
 */
public final class ArmorFan {
    private static final float COMES_TICKS = 0.6F;
    private static final float CORE_FULL_TICKS = 2.0F;
    private static final float CORE_TICKS = 3.5F;
    private static final float DARK_FULL_TICKS = 3.0F;
    private static final float STOPPED_TICKS = 5.0F;
    private static final float WEAKENED_TICKS = 4.0F;

    private static final int CORE_TONGUES = 9;
    private static final float CORE_LENGTH = 0.30F;
    private static final float CORE_WIDE = 0.11F;
    /** They lie over one another: at their full light they would burn to white. */
    private static final float CORE_MUCH = 0.55F;
    /** From its middle to the end of an arm: what stands farther before the struck point than this hides the dark. */
    private static final float BODY_REACH = 0.45F;
    /** The golden angle, so that the tongues fill the cone evenly. */
    private static final double TURN = 2.399963;

    private ArmorFan() {}

    /**
     * @param tongues for the core and the tongues, {@code dark} for what takes the aura back round them: its haze is where
     * @param struck  where the blow struck, camera-relative; {@code towards}: the unit direction it came from
     * @param endOn   the size of the tongues where they point at the viewer, as a multiple of theirs from the side
     * @param seed    the body's own
     * @param now     the frame's clock, in ticks
     */
    public static void lay(TongueSink tongues, TongueSink dark, Vector3f struck, Vector3f towards, float size, float endOn, boolean stopped,
                           float age, long seed, float now) {
        float ends = stopped ? STOPPED_TICKS : WEAKENED_TICKS;
        if (age <= 0.0F || age >= ends) {
            return;
        }
        float less = stopped ? 1.0F : 0.6F;
        // seen end-on the tongues lie over one another and the aura's light on the body: less light then, and more of the dark
        float facing = Math.max(new Vector3f(struck).normalize().dot(towards) * -1.0F, 0.0F);
        dark.add(struck, struck, struck, size * BODY_REACH, much(age, DARK_FULL_TICKS, ends), 0.13F * (seed % 31), struck,
                (stopped ? 0.72F : 0.40F) * size * (1.0F + 0.45F * facing));
        float seen = size * Mth.lerp(facing, 1.0F, endOn);
        float flung = seen * (stopped ? 0.95F + 0.40F * Math.min(age, 1.0F) : 0.85F);
        fan(tongues, stopped ? 14 : 3, struck, towards, less * seen, flung, seen * 0.13F,
                (1.0F - 0.75F * facing) * much(age, CORE_FULL_TICKS, ends), seed, now);
        // from the side the roots of the tongues keep the place lit once the core goes; end-on it has to last as long as the dark
        float coreFull = Mth.lerp(facing, CORE_FULL_TICKS, DARK_FULL_TICKS);
        float coreEnds = Mth.lerp(facing, CORE_TICKS, ends);
        fan(tongues, CORE_TONGUES, struck, towards, 0.5F * less * size, less * size * CORE_LENGTH, less * size * CORE_WIDE,
                CORE_MUCH * much(age, coreFull, coreEnds), seed + 7919L, now);
    }

    /** 0 to 1. */
    private static float much(float age, float full, float ends) {
        return age >= ends ? 0.0F : (float) Math.sqrt(Math.min(Math.min(age / COMES_TICKS, 1.0F), (ends - age) / (ends - full)));
    }

    /**
     * A short dense fan that licks out towards whatever struck.
     *
     * @param count   of its tongues
     * @param at      where it struck
     * @param towards the unit direction it came from
     * @param spread  how far apart the roots stand: 1 is 0.20 to each side of {@code at}
     * @param length  of its longest tongue
     * @param wide    half the width of a tongue at its root
     * @param sway    a clock in ticks
     */
    private static void fan(TongueSink tongues, int count, Vector3f at, Vector3f towards, float spread, float length, float wide, float much,
                            long seed, float sway) {
        Vector3f across = new Vector3f(towards).cross(0.0F, 1.0F, 0.0F);
        if (across.lengthSquared() < 1.0E-4F) {
            across.set(1.0F, 0.0F, 0.0F);
        }
        across.normalize();
        Vector3f above = new Vector3f(across).cross(towards).normalize();
        for (int i = 0; i < count; i++) {
            CanonRandom random = new CanonRandom(seed * 6151L + i * 104729L + 53L);
            double out = Math.sqrt((i + 0.5) / count);
            double turn = i * TURN + 0.6 * random.f();
            float side = (float) (out * Math.cos(turn));
            float up = (float) (out * Math.sin(turn));
            Vector3f root = new Vector3f(at).fma(0.20F * spread * side, across).fma(0.20F * spread * up, above);
            float far = length * (1.0F - 0.30F * (float) out) * (0.55F + 0.45F * random.f());
            Vector3f lean = new Vector3f(towards).fma(0.75F * side, across).fma(0.70F * up + 0.15F, above).normalize();
            Vector3f mid = new Vector3f(root).fma(0.5F * far, lean)
                    .fma(0.07F * far * (float) Math.sin(0.9 * sway + 6.28 * random.f()), above);
            // the tips bend up, as those of any flame
            Vector3f tip = new Vector3f(root).fma(far, lean).add(0.0F, 0.16F * far, 0.0F);
            tongues.add(root, mid, tip, wide * (0.8F + 0.4F * random.f()), much * (0.75F + 0.25F * random.f()),
                    0.37F * i + 0.13F * (seed % 31));
        }
    }
}
