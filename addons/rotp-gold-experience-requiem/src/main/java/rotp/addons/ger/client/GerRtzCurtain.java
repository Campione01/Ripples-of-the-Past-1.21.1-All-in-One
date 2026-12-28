package rotp.addons.ger.client;

import java.util.function.IntPredicate;

import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import rotp.addons.ger.ability.GerReturnToZeroAbility;

/**
 * Where light hangs in the golden curtain round the square of a running Return to Zero, and how much. It is never quite clear: soft upright
 * folds lie over an even share of light, wander slowly and lean a little, and all of it thins out upwards and dies away before the foot.
 *
 * <p>The shader {@code rtz_curtain.fsh} draws it for each pixel; the numbers that both ways share stand in {@code rtz_curtain_numbers.glsl}
 * as {@link #forShader()} writes them. For a picture without a depth it is worked out here for the corners of a film.</p>
 *
 * <p>A place on the border is its way round it in blocks, from the corner of the lowest x and z along x first.</p>
 */
final class GerRtzCurtain {
    static final int SIDES = 4;
    static final int SIDE_BLOCKS = SectionPos.sectionToBlockCoord(2 * GerReturnToZeroAbility.CHUNK_RADIUS + 1);
    static final int BORDER_BLOCKS = SIDES * SIDE_BLOCKS;
    static final int FOOT_NODE_BLOCKS = 8;
    static final int FOOT_NODES = BORDER_BLOCKS / FOOT_NODE_BLOCKS;
    /** For how many the shader has room. */
    static final int MOST_FOOT_NODES = 256;

    private static final float NIGHT_LIGHT = 0.235F;
    private static final float DAY_LIGHT = 0.16F;
    /** Deep gold, as the picture holds it, not linear; only where the light is strongest does it turn pale. */
    private static final float[] NIGHT_COLOUR = {1, 0.84F, 0.12F};
    private static final float[] DAY_COLOUR = {1, 0.60F, 0.05F};
    /** What it takes from the picture, as golden haze does: added to the lighter blue-green night of a shader pack, gold would be olive. */
    private static final float[] NIGHT_TAKES = {0, 0.42F, 0.68F};
    /** Light alone cannot be seen on a noon sky, whose blue is full. A little green goes with it, or the sky would turn to mint. */
    private static final float[] DAY_TAKES = {0, 0.065F, 0.22F};
    /** The light between the folds, as a share of that on them: the lower it is, the clearer the folds. */
    private static final float NIGHT_GAP = 0.67F;
    private static final float DAY_GAP = 0.40F;
    /** What the two come to on the average, whatever the gap. */
    private static final float NIGHT_MEAN = 0.61F;
    private static final float DAY_MEAN = 0.70F;
    /** A look along the curtain goes through more of it. */
    private static final float NIGHT_FLAT_GAINS = 0.1F;
    private static final float DAY_FLAT_GAINS = 0.9F;
    /** Whoever walks through it has no gold over the whole view. */
    static final float EDGE_BLOCKS = 1.8F;

    private static final int[] CORNER_X = {0, 1, 1, 0};
    private static final int[] CORNER_Z = {0, 0, 1, 1};
    private static final int[] ALONG_X = {1, 0, -1, 0};
    private static final int[] ALONG_Z = {0, 1, 0, -1};

    /** From one fold to the next, as nearly as a whole number of them goes round the border. */
    private static final float WAVE_BLOCKS = 5.6F;
    private static final int WAVES = Math.round(BORDER_BLOCKS / WAVE_BLOCKS);
    private static final float WAVE_DRIFT = 0.12F;
    /** Waves by which {@link #SWAY} shifts them; from about 1.2 on they would fold over. */
    private static final float WAVE_BEND = 0.9F;
    private static final Noise SWAY = new Noise(8, 17, 0.20F, 0.25F, 1);
    private static final Noise BROAD = new Noise(11.2F, 22, -0.16F, 0.35F, 2);
    /** Blocks along the border to one unit of the view: seen narrower than this the folds would be stripes. */
    private static final float FOLDS_ALL = 12;
    private static final float FOLDS_NONE = 50;
    /** How straight the look has to meet the side for folds: along it one of them would be a gap in the light. */
    private static final float FOLDS_FLAT_NONE = 0.35F;
    private static final float FOLDS_FLAT_ALL = 0.6F;
    /** As {@link #FOLDS_ALL}, for the uneven height. */
    private static final float BROAD_ALL = 20;
    private static final float BROAD_NONE = 80;

    private static final float LOW = 4.4F;
    private static final float HIGHER_BY = 0.14F;
    private static final float HIGH = 24;
    private static final float THINS_FROM = 0.5F;
    private static final float UP_POWER = 1.45F;
    private static final float FOOT_LEAST = 1.6F;
    private static final float FOOT_BY = 0.06F;
    private static final float FOOT_MOST = 6;
    private static final float FAR_FROM = 12;
    private static final float FAR_OVER = 48;
    private static final float FAR_POWER = 1.35F;
    private static final float FLAT_LEAST = 0.3F;
    private static final float FLAT_ALL = 0.5F;
    private static final float GAIN_FROM = 0.95F;
    private static final float GAIN_ALL = 0.15F;
    private static final float NEAR_NONE = 0.6F;
    private static final float NEAR_ALL = 4;
    private static final float CORNER_ROUNDS = 6;
    private static final float PALE_BY = 0.20F;

    private static final int ROOM_BLOCKS = 2;
    /** The thickest roof or overhang that is looked under. */
    private static final int COVER_BLOCKS = 12;

    /**
     * Slow noise round the border, 0 to 1.
     *
     * @param wide  blocks from one cell to the next along the border, as nearly as a whole number of them goes round it, so that it closes
     * @param high  blocks from one to the next upwards
     * @param drift blocks a second along the border
     * @param rise  blocks a second upwards
     */
    private record Noise(float wide, float high, float drift, float rise, int seed) {
        float at(float border, float y, float seconds) {
            int cells = Math.round(BORDER_BLOCKS / wide);
            float along = Mth.positiveModulo((border + drift * seconds) * cells / BORDER_BLOCKS, cells);
            float up = (y - rise * seconds) / high;
            int i = Mth.floor(along) % cells;
            int j = Mth.floor(up);
            float u = (float) Mth.smoothstep(along - Mth.floor(along));
            float v = (float) Mth.smoothstep(up - j);
            int next = (i + 1) % cells;
            return Mth.lerp(v, Mth.lerp(u, node(i, j), node(next, j)), Mth.lerp(u, node(i, j + 1), node(next, j + 1)));
        }

        private float node(int i, int j) {
            int h = i * 0x9E3779B1 ^ j * 0x85EBCA77 ^ seed * 0xC2B2AE3D;
            h = (h ^ h >>> 15) * 0x2C1B3C6D;
            h = (h ^ h >>> 12) * 0x297A2D39;
            return ((h ^ h >>> 15) >>> 8) / 16777216F;
        }

        String forShader(String name) {
            return "const Noise " + name + " = Noise(" + wide + ", " + high + ", " + drift + ", " + rise + ", " + seed + "u);\n";
        }
    }

    private GerRtzCurtain() {}

    /** The numbers of both ways, as constants in the shader's language: what the file has to hold. The side's length is no part of it. */
    static String forShader() {
        return "struct Noise { float wide; float high; float drift; float rise; uint seed; };\n"
                + SWAY.forShader("SWAY") + BROAD.forShader("BROAD")
                + "const int MOST_FOOT_NODES = " + MOST_FOOT_NODES + ";\n"
                + number("FOOT_NODE_BLOCKS", FOOT_NODE_BLOCKS)
                + number("WAVE_BLOCKS", WAVE_BLOCKS)
                + number("WAVE_DRIFT", WAVE_DRIFT)
                + number("WAVE_BEND", WAVE_BEND)
                + number("FOLDS_ALL", FOLDS_ALL)
                + number("FOLDS_NONE", FOLDS_NONE)
                + number("FOLDS_FLAT_NONE", FOLDS_FLAT_NONE)
                + number("FOLDS_FLAT_ALL", FOLDS_FLAT_ALL)
                + number("BROAD_ALL", BROAD_ALL)
                + number("BROAD_NONE", BROAD_NONE)
                + number("LOW", LOW)
                + number("HIGHER_BY", HIGHER_BY)
                + number("HIGH", HIGH)
                + number("THINS_FROM", THINS_FROM)
                + number("UP_POWER", UP_POWER)
                + number("FOOT_LEAST", FOOT_LEAST)
                + number("FOOT_BY", FOOT_BY)
                + number("FOOT_MOST", FOOT_MOST)
                + number("FAR_FROM", FAR_FROM)
                + number("FAR_OVER", FAR_OVER)
                + number("FAR_POWER", FAR_POWER)
                + number("FLAT_LEAST", FLAT_LEAST)
                + number("FLAT_ALL", FLAT_ALL)
                + number("GAIN_FROM", GAIN_FROM)
                + number("GAIN_ALL", GAIN_ALL)
                + number("NEAR_NONE", NEAR_NONE)
                + number("NEAR_ALL", NEAR_ALL)
                + number("CORNER_ROUNDS", CORNER_ROUNDS)
                + number("PALE_BY", PALE_BY);
    }

    private static String number(String name, float value) {
        return "const float " + name + " = " + value + ";\n";
    }

    /** From the corner of the lowest x, for a place {@code along} the side. */
    static float x(int side, float along) {
        return CORNER_X[side] * SIDE_BLOCKS + ALONG_X[side] * along;
    }

    static float z(int side, float along) {
        return CORNER_Z[side] * SIDE_BLOCKS + ALONG_Z[side] * along;
    }

    static int inwardX(int side) {
        return -ALONG_Z[side];
    }

    static int inwardZ(int side) {
        return ALONG_X[side];
    }

    /** As the shader language's own smoothstep; the game's is another curve. */
    static float smooth(float from, float to, float value) {
        float share = Mth.clamp((value - from) / (to - from), 0, 1);
        return share * share * (3 - 2 * share);
    }

    /**
     * The ground in one column of blocks: the lowest place with room to stand that daylight reaches, be it under a bridge or an overhang.
     *
     * @param top     the block to begin at
     * @param bottom  the lowest block there is
     * @param solid   whether one stands on the block at this height; a tree is no ground
     * @param daylit  whether daylight reaches this height
     * @return the height one stands at; that of {@code top} when there is no ground
     */
    static int ground(int top, int bottom, IntPredicate solid, IntPredicate daylit) {
        int ground = top + 1;
        boolean found = false;
        int thick = 0;
        int room = 0;
        for (int y = top; y >= bottom && thick <= COVER_BLOCKS; y--) {
            if (!solid.test(y)) {
                thick = 0;
                room++;
                continue;
            }
            if (!found || thick == 0 && room >= ROOM_BLOCKS && daylit.test(y + 1)) {
                ground = y + 1;
                found = true;
            }
            room = 0;
            thick++;
        }
        return ground;
    }

    /** The height of the foot between its nodes, without a bend at any of them. */
    static float footAt(float[] foot, float border) {
        float node = border / FOOT_NODE_BLOCKS;
        int nearest = Mth.floor(node + 0.5F);
        float off = node - nearest;
        return foot[Math.floorMod(nearest - 1, foot.length)] * 0.5F * Mth.square(0.5F - off)
                + foot[Math.floorMod(nearest, foot.length)] * (0.75F - off * off)
                + foot[Math.floorMod(nearest + 1, foot.length)] * 0.5F * Mth.square(0.5F + off);
    }

    /**
     * A corner of the film.
     *
     * @param y      in the world, from which the folds hang
     * @param height over the foot of the border there
     * @param fromX  of the corner, from the camera, as {@code fromY} and {@code fromZ}
     * @return the share of the hour's light, above 1 for a look along the side
     */
    static float film(int side, float along, float y, float height, float fromX, float fromY, float fromZ, float seconds, float day) {
        float level = (float) Mth.length(fromX, fromZ);
        float away = Math.max(1.0E-3F, (float) Mth.length(fromX, fromY, fromZ));
        float straight = straight(side, along, fromX, fromZ, away);
        float border = side * SIDE_BLOCKS + along;
        float spread = away / Math.max(straight, 1.0E-3F);
        float broad = Mth.lerp(smooth(BROAD_ALL, BROAD_NONE, spread), BROAD.at(border, y, seconds), 0.5F);
        float seen = (1 - smooth(FOLDS_ALL, FOLDS_NONE, spread)) * smooth(FOLDS_FLAT_NONE, FOLDS_FLAT_ALL, straight);
        float fold = fold(border, y, seconds, broad, seen);

        float thins = Math.min(LOW + HIGHER_BY * level, HIGH) * (0.75F + 0.5F * broad);
        double up = smooth(0, Mth.clamp(FOOT_LEAST + FOOT_BY * away, FOOT_LEAST, FOOT_MOST), height)
                * Math.exp(-Math.pow(Math.max(height - THINS_FROM, 0) / thins, UP_POWER));
        double far = 1 / (1 + Math.pow(Math.max(level - FAR_FROM, 0) / FAR_OVER, FAR_POWER));
        float facing = (FLAT_LEAST + (1 - FLAT_LEAST) * smooth(0, FLAT_ALL, straight))
                * (1 + flatGains(day) * (1 - smooth(GAIN_ALL, GAIN_FROM, straight)));
        return (float) (Mth.lerp(fold, betweenFolds(day), onFolds(day)) * up * far) * smooth(NEAR_NONE, NEAR_ALL, level) * facing;
    }

    private static float fold(float border, float y, float seconds, float broad, float seen) {
        double turns = 2 * Math.PI * ((border + WAVE_DRIFT * seconds) * WAVES / BORDER_BLOCKS + WAVE_BEND * SWAY.at(border, y, seconds));
        double wave = 0.42 * Math.sin(turns) + 0.16 * Math.sin(2 * turns + 1.1);
        return (float) Mth.clamp(0.5 + seen * (wave * (0.35 + 0.65 * smooth(0.2F, 0.8F, broad)) + 0.5 * (broad - 0.5)), 0, 1);
    }

    /** How straight the look meets the side, 0 along it; near a corner the two sides turn into each other. */
    private static float straight(int side, float along, float fromX, float fromZ, float away) {
        int beside = Math.floorMod(along < SIDE_BLOCKS / 2F ? side - 1 : side + 1, SIDES);
        float turn = 0.5F * (1 - smooth(0, CORNER_ROUNDS, Math.min(along, SIDE_BLOCKS - along)));
        float normalX = Mth.lerp(turn, inwardX(side), inwardX(beside));
        float normalZ = Mth.lerp(turn, inwardZ(side), inwardZ(beside));
        return (float) (Math.abs(fromX * normalX + fromZ * normalZ) / (Mth.length(normalX, normalZ) * away));
    }

    /** @param day 0 by night, 1 by full daylight */
    static float light(float day) {
        return Mth.lerp(day, NIGHT_LIGHT, DAY_LIGHT);
    }

    /** Shares of {@link #light}. */
    static float onFolds(float day) {
        return 2 * Mth.lerp(day, NIGHT_MEAN, DAY_MEAN) / (1 + gap(day));
    }

    static float betweenFolds(float day) {
        return gap(day) * onFolds(day);
    }

    private static float gap(float day) {
        return Mth.lerp(day, NIGHT_GAP, DAY_GAP);
    }

    static float flatGains(float day) {
        return Mth.lerp(day, NIGHT_FLAT_GAINS, DAY_FLAT_GAINS);
    }

    /** @param channel 0 to 2 for red, green and blue */
    static float colour(int channel, float day) {
        return Mth.lerp(day, NIGHT_COLOUR[channel], DAY_COLOUR[channel]);
    }

    /** @param share as {@link #film} has it: the more light, the paler */
    static float colour(int channel, float day, float share) {
        return Mth.lerp(PALE_BY * Mth.square(Math.min(share, 1)), colour(channel, day), 1);
    }

    /** How much of {@link #takes} it takes. By night faint light has to cover the blue behind it too, or it would not be gold. */
    static float covers(float share, float day) {
        float most = Math.min(share, 1);
        return Mth.lerp(day, most * (2 - most), share);
    }

    /** The share of the picture behind it that it takes away, where it has the hour's full light. */
    static float takes(int channel, float day) {
        return Mth.lerp(day, NIGHT_TAKES[channel], DAY_TAKES[channel]);
    }
}
