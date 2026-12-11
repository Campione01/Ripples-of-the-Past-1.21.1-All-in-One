package rotp.addons.twoh.client.canonfx;

import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The canon FX's clock: game ticks counted from the first one this session saw, so a frame's time plus its partial tick
 * keeps its fraction in a float in any old world (a game time of ten million would leave a float one whole tick).
 */
@OnlyIn(Dist.CLIENT)
public final class FxClock {
    private static long base = Long.MIN_VALUE;

    private FxClock() {}

    public static long ticks(Level level) {
        long t = level.getGameTime();
        if (base == Long.MIN_VALUE || t < base) {
            base = t;
        }
        return t - base;
    }

    public static float now(Level level, float partial) {
        return ticks(level) + partial;
    }

    public static void reset() {
        base = Long.MIN_VALUE;
    }
}
