package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import net.minecraft.util.FastColor;

/** The tones the red stone in our guard is painted in, dull and lit. By them it is found in the picture, wherever that has it. */
final class StoneTones {
    private static final int[] LIT = {0xFFD2C6, 0xE2394D, 0xB4283C};
    private static final int[] DULL = {0x87545A, 0x5E2A33, 0x451D26};
    /** The same stone in plain daylight, as the item pictures show it. */
    private static final int[] DAYLIGHT = {0xEE9096, 0xBF2F42, 0x701D2C};
    private static final int DIFFERS_PER_CHANNEL = 10;

    private StoneTones() {}

    @Nullable
    static BladeCell.Stone of(int rgb) {
        for (BladeCell.Stone part : BladeCell.Stone.values()) {
            int i = part.ordinal();
            if (isNear(rgb, LIT[i]) || isNear(rgb, DULL[i]) || isNear(rgb, DAYLIGHT[i])) {
                return part;
            }
        }
        return null;
    }

    private static boolean isNear(int rgb, int tone) {
        return Math.abs(FastColor.ARGB32.red(rgb) - FastColor.ARGB32.red(tone)) <= DIFFERS_PER_CHANNEL
                && Math.abs(FastColor.ARGB32.green(rgb) - FastColor.ARGB32.green(tone)) <= DIFFERS_PER_CHANNEL
                && Math.abs(FastColor.ARGB32.blue(rgb) - FastColor.ARGB32.blue(tone)) <= DIFFERS_PER_CHANNEL;
    }

    /** @param lit 0 for a stone without life, 1 for one with the spirit behind it */
    static int tone(BladeCell.Stone part, float lit) {
        return Tones.mix(DULL[part.ordinal()], LIT[part.ordinal()], lit);
    }
}
