package rotp.addons.oasis.client;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * A bubble in soft ground, all of it within one block: it grows, stands for a moment, bursts and leaves a ring. It follows from
 * the place and the time alone, so nobody keeps it.
 *
 * @param x its middle, in pixels of the block, and z too
 * @param radius in pixels, as it is now
 */
record GroundBubble(int x, int z, float radius, boolean burst) {
    private static final int EVERY_TICKS = 48;
    private static final int GROWN_AT_TICKS = 26;
    private static final int BURSTS_AT_TICKS = 36;
    private static final int GONE_AT_TICKS = 40;
    private static final int ONE_IN = 22;
    private static final int RADIUS_LEAST = 2;
    private static final int RADIUS_MOST = 4;
    private static final float FLAT = 0.8F;

    /** @return null if there is none in this block now */
    @Nullable
    static GroundBubble in(BlockPos pos, long now) {
        long place = Mth.getSeed(pos.getX(), 0, pos.getZ());
        long time = now + Math.floorMod(place, EVERY_TICKS);
        int age = (int) Math.floorMod(time, EVERY_TICKS);
        RandomSource random = RandomSource.create(place * 31 + Math.floorDiv(time, EVERY_TICKS));
        if (random.nextInt(ONE_IN) != 0 || age >= GONE_AT_TICKS) {
            return null;
        }
        int radius = Mth.nextInt(random, RADIUS_LEAST, RADIUS_MOST);
        int x = Mth.nextInt(random, radius + 1, GroundPicture.PIXELS - radius - 2);
        int z = Mth.nextInt(random, radius + 1, GroundPicture.PIXELS - radius - 2);
        return new GroundBubble(x, z, radius * Math.min((float) age / GROWN_AT_TICKS, 1), age >= BURSTS_AT_TICKS);
    }

    /** How many pixels the ground stands proud at this one. */
    int height(int atX, int atZ) {
        double q = Math.hypot(atX - x, atZ - z);
        if (burst) {
            return Math.abs(q - radius) < 0.6 ? 1 : 0;
        }
        return q > radius + 0.3 ? 0 : Math.max(1, (int) Math.round(Math.sqrt(Mth.square(radius + 0.6) - q * q) * FLAT));
    }

    boolean isLitSide(int atX, int atZ) {
        return atX - x + atZ - z < 0;
    }
}
