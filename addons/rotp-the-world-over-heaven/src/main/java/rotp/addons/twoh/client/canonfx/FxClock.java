package rotp.addons.twoh.client.canonfx;

import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The canon FX's clock: game ticks counted from the first one this session saw, so a frame's time plus its partial tick
 * keeps its fraction in a float in any old world (a game time of ten million would leave a float one whole tick). It goes on
 * where a slow server sets the level's time back ({@link TickCount}).
 */
@OnlyIn(Dist.CLIENT)
public final class FxClock {
    private static final TickCount COUNT = new TickCount();

    private FxClock() {}

    public static long ticks(Level level) {
        return COUNT.at(level.getGameTime());
    }

    public static float now(Level level, float partial) {
        return ticks(level) + partial;
    }

    /** The same, to the full: after a day in one world a float moves by a quarter of a tick at a time. */
    public static double exact(Level level, float partial) {
        return ticks(level) + (double) partial;
    }

    public static void reset() {
        COUNT.reset();
    }
}
