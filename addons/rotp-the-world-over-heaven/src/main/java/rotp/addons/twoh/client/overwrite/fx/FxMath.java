package rotp.addons.twoh.client.overwrite.fx;

/**
 * The numbers of the overwrite's world effects (as passed at the 2026-11-26 gate review), kept
 * free of rendering so FxLogicCheck can hold them: the link's squares, arc and flowing dashes, how a broken link falls,
 * the release timings, the shell that makes the Aura Armor flash, the revive's build line and the erase's dissolve.
 * Sizes are in blocks; one model texel is a sixteenth.
 */
public final class FxMath {
    public static final float PX = 1F / 16F;

    /** Without the server's hold time an observer's link grows over this many ticks and never shows ready. */
    public static final int LINK_GROW_FALLBACK_TICKS = 40;
    public static final int LINK_BREAK_TICKS = 10;
    public static final int LINK_FADE_TICKS = 4;
    public static final int MAX_LINKS = 8;
    public static final double LINK_RANGE = 32.0;
    /** A broken link falls in pieces of this many squares; the last square of each piece is the gap. */
    public static final int PIECE = 6;

    public static final int REVIVE_TICKS = 24;
    public static final int REVIVE_BUILD_FROM = 3;
    public static final int REVIVE_FLASH_AT = 12;
    public static final int REVIVE_DROPS_FROM = 14;
    public static final int ERASE_TICKS = 18;
    public static final int ERASE_FLASH_TICKS = 2;
    public static final int AURA_BLOCKED_TICKS = 6;
    public static final int AURA_REDUCED_TICKS = 4;

    private FxMath() {}

    public static float clamp01(float x) {
        return x < 0 ? 0 : x > 1 ? 1 : x;
    }

    public static float easeOut(float x) {
        float k = 1 - clamp01(x);
        return 1 - k * k * k;
    }

    /** Hard tone steps, as the add-on's pixel art does: {@code x} rounded down to one of {@code n} levels. */
    public static float steps(float x, int n) {
        return n <= 1 ? clamp01(x) : (float) Math.floor(clamp01(x) * n) / n;
    }

    /** A stable value in [0, 1) for a cell, a piece or a mote. */
    public static float hash(int a, int b, int c) {
        int h = 0x811C9DC5;
        h = (h ^ a) * 16777619;
        h = (h ^ b) * 16777619;
        h = (h ^ c) * 16777619;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return (h >>> 8) / (float) (1 << 24);
    }

    // ---------------------------------------------------------------------------------------------- the charge link
    /** Squares along a link: one per 1.6 sixteenths, at least 10. */
    public static int linkSquares(double length) {
        return Math.max(10, (int) (length / (1.6 * PX)));
    }

    /** How high the link's arc rises in its middle. */
    public static double linkBow(double length) {
        return Math.min(0.7, 0.07 * length);
    }

    /** The lift of square {@code i} of {@code n} above the straight line. */
    public static double arcLift(int i, int n, double bow) {
        return bow * Math.sin(Math.PI * i / n);
    }

    /** The last square drawn: the link grows from the fist and reaches the target exactly at full progress. */
    public static int linkHead(int n, float progress) {
        return Math.min(n, (int) (n * clamp01(progress)));
    }

    /** Whether square {@code i} carries a warm-white dash; the dashes flow toward the target. */
    public static boolean dash(int i, float age) {
        double x = i * 1.6 * PX * 3.0 - age * 0.35;
        return x - Math.floor(x) < 0.34;
    }

    /** Charge progress of an observer's link: the server's hold time when known, else the fallback growth. */
    public static float linkProgress(float sinceStart, int heldTicks, int requiredTicks) {
        if (requiredTicks > 0) {
            return clamp01((heldTicks + sinceStart) / requiredTicks);
        }
        return clamp01(sinceStart / LINK_GROW_FALLBACK_TICKS);
    }

    /** How far a broken piece has fallen {@code k} ticks after the break. */
    public static double brokenDrop(float k) {
        double t = k / 20.0;
        return 0.5 * 9.8 * t * t * 0.6;
    }

    /** 0 gold .. 1 grey, a broken link greys out over 8 ticks. */
    public static float brokenGrey(float k) {
        return clamp01(k / 8F);
    }

    public static float brokenAlpha(float k) {
        return clamp01(1 - k / LINK_BREAK_TICKS);
    }

    /** Pieces vanish one after another while they fall; the last square of each piece is always the gap. */
    public static boolean brokenSquareShown(int i, float k) {
        int piece = i / PIECE;
        return i % PIECE != PIECE - 1 && hash(piece, 3, 0) >= 0.15F * k / 4F;
    }

    // ---------------------------------------------------------------------------------------------- the shell
    /**
     * One quad of a model's box, grown as the box would be when inflated by {@code w}: moved out along its normal and
     * widened in its own plane on both axes. {@code q} and {@code out} hold four corners, x y z each.
     */
    public static void growQuad(float[] q, float nx, float ny, float nz, float w, float[] out) {
        float cx = (q[0] + q[3] + q[6] + q[9]) / 4;
        float cy = (q[1] + q[4] + q[7] + q[10]) / 4;
        float cz = (q[2] + q[5] + q[8] + q[11]) / 4;
        float ax = q[3] - q[0], ay = q[4] - q[1], az = q[5] - q[2];
        float bx = q[9] - q[0], by = q[10] - q[1], bz = q[11] - q[2];
        float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        float bl = (float) Math.sqrt(bx * bx + by * by + bz * bz);
        if (al > 1e-6F) {
            ax /= al;
            ay /= al;
            az /= al;
        }
        if (bl > 1e-6F) {
            bx /= bl;
            by /= bl;
            bz /= bl;
        }
        for (int v = 0; v < 4; v++) {
            int o = v * 3;
            float dx = q[o] - cx, dy = q[o + 1] - cy, dz = q[o + 2] - cz;
            float sa = al > 1e-6F ? Math.signum(dx * ax + dy * ay + dz * az) : 0;
            float sb = bl > 1e-6F ? Math.signum(dx * bx + dy * by + dz * bz) : 0;
            out[o] = q[o] + w * (nx + sa * ax + sb * bx);
            out[o + 1] = q[o + 1] + w * (ny + sa * ay + sb * by);
            out[o + 2] = q[o + 2] + w * (nz + sa * az + sb * bz);
        }
    }

    /** With the camera at the origin, a quad faces away from it: only those make the shell's outline. */
    public static boolean facesAway(float[] q, float nx, float ny, float nz) {
        float cx = (q[0] + q[3] + q[6] + q[9]) / 4;
        float cy = (q[1] + q[4] + q[7] + q[10]) / 4;
        float cz = (q[2] + q[5] + q[8] + q[11]) / 4;
        return nx * cx + ny * cy + nz * cz > 0;
    }

    /** The shell's width: one model texel on a fully blocked hit, a little over half of it on a reduced one. */
    public static float shellWidth(boolean blocked, float entityScale) {
        return PX * (blocked ? 1F : 0.6F) * Math.max(0.5F, entityScale);
    }

    public static int auraTicks(boolean blocked) {
        return blocked ? AURA_BLOCKED_TICKS : AURA_REDUCED_TICKS;
    }

    /** The flash's strength {@code age} ticks after the hit: 0.95 blocked, 0.85 reduced, then linearly out. */
    public static float auraAlpha(boolean blocked, float age) {
        float k = 1 - age / auraTicks(blocked);
        return k <= 0 ? 0 : (blocked ? 0.95F : 0.85F) * k;
    }

    // ---------------------------------------------------------------------------------------------- the revive
    /** The world height up to which the revived body shows; below the feet before the build, all of it after. */
    public static double reviveBuildTop(float age, double feetY, double height) {
        if (age < REVIVE_BUILD_FROM) {
            return feetY - 1;
        }
        if (age >= REVIVE_FLASH_AT) {
            return Double.POSITIVE_INFINITY;
        }
        return feetY + (age - REVIVE_BUILD_FROM) / (REVIVE_FLASH_AT - REVIVE_BUILD_FROM) * height * 1.05;
    }

    /**
     * Keeps the part of a polygon at or below {@code top} (Sutherland-Hodgman against one horizontal plane). Vertices are
     * {@code stride} floats each with y at index 1; every attribute is interpolated. Returns the count written to out.
     */
    public static int clipBelow(float[] in, int count, int stride, float top, float[] out) {
        int written = 0;
        for (int i = 0; i < count; i++) {
            int a = i * stride;
            int b = ((i + 1) % count) * stride;
            boolean aIn = in[a + 1] <= top;
            boolean bIn = in[b + 1] <= top;
            if (aIn) {
                System.arraycopy(in, a, out, written * stride, stride);
                written++;
            }
            if (aIn != bIn) {
                float t = (top - in[a + 1]) / (in[b + 1] - in[a + 1]);
                int o = written * stride;
                for (int k = 0; k < stride; k++) {
                    out[o + k] = in[a + k] + (in[b + k] - in[a + k]) * t;
                }
                out[o + 1] = top;
                written++;
            }
        }
        return written;
    }

    // ---------------------------------------------------------------------------------------------- the erase
    /**
     * 0 during the negative flash, then one unit per 8 ticks: a cell starts to leave when the progress passes its
     * threshold (ticks 2 to 10) and flies for 8 ticks, so the last one is gone by tick 18.
     */
    public static float dissolveProgress(float age) {
        return age < ERASE_FLASH_TICKS ? 0 : (age - ERASE_FLASH_TICKS) / 8F;
    }

    /** When a cell goes: by its distance from the touched point (0..1) and a little of its own chance. */
    public static float dissolveThreshold(float distance01, float hash01) {
        return 0.65F * clamp01(distance01) + 0.35F * hash01;
    }

    /** A cell's state: < 0 still whole, [0, 1) flying away (how far along its 8 ticks), >= 1 gone. */
    public static float cellFlight(float threshold, float progress) {
        return threshold >= progress ? -1 : progress - threshold;
    }

    /** A whole cell about to go (within about a tick) burns gold at its edge. */
    public static boolean cellBurning(float threshold, float progress) {
        return threshold >= progress && threshold < progress + 0.15F;
    }

    /** How many cells of about {@code cell} blocks fit along an edge, 1 to 16. */
    public static int cellsAlong(float edge, float cell) {
        return Math.max(1, Math.min(16, (int) Math.ceil(edge / cell - 1e-4F)));
    }

    // ---------------------------------------------------------------------------------------------- releases
    /** Rings and ripples grow out with an ease; {@code lag} is the second wave's delay. */
    public static float rippleRadius(float age, float lag, float size) {
        return 0.35F + 1.9F * size * easeOut((age - lag) / 12F);
    }

    public static float rippleAlpha(float age, float lag) {
        float a = age - lag;
        return a < 0 ? 0 : clamp01(1 - a / 14F);
    }

    /** The release's size hint, kept to a sane range. */
    public static float sizeHint(double hint) {
        return Double.isFinite(hint) ? (float) Math.max(0.5, Math.min(2.0, hint)) : 1F;
    }
}
