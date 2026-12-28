package rotp.addons.madeinheaven.client.sky;

import javax.annotation.Nullable;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.TimeAccelerationState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The accelerating sky's clock on this client, set once a frame before it is drawn (PFB-17): the day time the frame
 * shows, run on between the server's ticks at the synced rate (TimeAccelerationState.dayTicksPerTick, day ticks per
 * server tick); the span of day time a frame keeps; how fast the sky turns in turns a second, and from that how far the
 * sky shows the day's mean; each sky curve as the frame shows it; and a clock's hand. Nothing runs while no
 * acceleration's time runs in the level.
 */
@OnlyIn(Dist.CLIENT)
public final class SkyClock {
    private static final float[] SHOWN = new float[SkyCycle.CURVES];
    private static final SunRest PACK_SUN = new SunRest();
    @Nullable private static ClientLevel level;
    private static boolean running;
    private static double shown = Double.NaN;
    private static double rate;
    private static double frameTicks = Double.NaN;
    private static double frameSeconds = 1.0D / 60.0D;
    private static double lastGameTime = Double.NaN;
    private static long lastNanos;
    private static double span;
    private static double tail = Double.NaN;
    private static float packTimeOfDay;
    private static float averaging;
    private static float daylightTimeOfDay;
    private static double dial = Double.NaN;
    private static boolean skyDrawn;
    private static boolean skyDrawnNow;

    private SkyClock() {}

    /** At RenderFrameEvent.Pre. */
    static void beginFrame(DeltaTracker delta) {
        long nanos = System.nanoTime();
        // while the game is paused the eye forgets nothing and a pack's sun stays where it is
        double seconds = lastNanos == 0L || Minecraft.getInstance().isPaused() ? 0.0D : Math.min(0.25D, (nanos - lastNanos) * 1.0E-9D);
        lastNanos = nanos;
        skyDrawn = skyDrawnNow;
        skyDrawnNow = false;
        ClientLevel current = Minecraft.getInstance().level;
        TimeAccelerationState state = current != null ? MadeInHeavenAddon.accelerationState(current) : null;
        if (state == null || !state.active() || !state.covers(current)) {
            stop();
            return;
        }
        float partial = delta.getGameTimeDeltaPartialTick(false);
        double gameTime = AccelerationSkyRules.gameTime(current.getGameTime(), partial);
        double rateNow = Math.max(0L, state.dayTicksPerTick());
        double target = current.getDayTime() + partial * rateNow;
        boolean fresh = !running || current != level;
        double elapsed = fresh || Double.isNaN(lastGameTime) ? 0.0D : gameTime - lastGameTime;
        level = current;
        running = true;
        lastGameTime = gameTime;
        rate = rateNow;
        if (fresh) {
            shown = target;
            frameTicks = Double.NaN;
            dial = Double.NaN;
            // joining a fast sky: averaged from the first frame, at the server's nominal 20 ticks a second
            double turnsPerSecond = rateNow * 20.0D / SkyCycle.DAY_TICKS;
            averaging = AccelerationSkyRules.averagingFor(turnsPerSecond);
            tail = AccelerationSkyRules.tail(Double.NaN, turnsPerSecond, 0.0D);
            PACK_SUN.reset(averaging >= AccelerationSkyRules.PARKED ? restTimeOfDay() : Double.NaN);
        }
        else {
            shown = AccelerationSkyRules.clockStep(shown, target, rateNow, elapsed);
        }
        frameTicks = AccelerationSkyRules.frameTicks(frameTicks, elapsed);
        if (seconds > 0.0D) {
            frameSeconds += (seconds - frameSeconds) * AccelerationSkyRules.FRAME_EASE;
        }
        span = rateNow * frameTicks;
        double turnsPerSecond = span / SkyCycle.DAY_TICKS / Math.max(1.0E-3D, frameSeconds);
        if (!fresh) {
            averaging = AccelerationSkyRules.averaging(averaging, turnsPerSecond, seconds);
            tail = AccelerationSkyRules.tail(tail, turnsPerSecond, seconds);
        }
        // a resting sun waits where it is while time stands still
        boolean rests = PACK_SUN.standing() > 0.0F
                ? averaging >= AccelerationSkyRules.UNPARKED || rateNow == 0.0D : averaging >= AccelerationSkyRules.PARKED;
        // a float may round up to the whole turn, which is no time of day
        packTimeOfDay = Math.min(Math.nextDown(1.0F),
                (float) PACK_SUN.step(SkyCycle.turns(shown), turnsPerSecond, rests, restTimeOfDay(), seconds));
        for (int curve = 0; curve < SkyCycle.CURVES; curve++) {
            SHOWN[curve] = (float) SkyCycle.shown(curve, shown, span, averaging);
        }
        daylightTimeOfDay = SkyCycle.daylightTimeOfDay(SHOWN[SkyCycle.DAYLIGHT]);
        dial = AccelerationSkyRules.dialStep(dial, SkyCycle.turns(shown), seconds);
    }

    /** On leaving a world, and while no acceleration runs: nothing of the last sky is kept, its level least of all. */
    static void stop() {
        running = false;
        level = null;
        shown = Double.NaN;
        frameTicks = Double.NaN;
        lastGameTime = Double.NaN;
        dial = Double.NaN;
        span = 0.0D;
        tail = Double.NaN;
        PACK_SUN.reset(Double.NaN);
        averaging = 0.0F;
        skyDrawn = false;
        skyDrawnNow = false;
    }

    static void leave() {
        stop();
    }

    /** Whether the acceleration's sky runs in this level this frame. */
    public static boolean running(@Nullable ClientLevel candidate) {
        return running && candidate != null && candidate == level;
    }

    /** The day time the frame shows, in day ticks. */
    public static double dayTime() {
        return shown;
    }

    /** The day time the frame keeps, in day ticks: the stars' trail runs over it. */
    public static double span() {
        return span;
    }

    /** Day ticks per server tick, 0 while time stands. */
    public static double rate() {
        return rate;
    }

    /** How far the sky shows the day's mean, 0 to 1. */
    public static float averaging() {
        return averaging;
    }

    /** The day ticks that pass while an eye keeps what it has seen (AccelerationSkyRules.tail): so far back the sun's light reaches. */
    public static double tail() {
        return Double.isNaN(tail) ? 0.0D : tail;
    }

    /** How far the sun and the moon have become the round trail of their motion, 0 to 1. */
    public static float roundness() {
        return AccelerationSkyRules.roundness(AccelerationSkyRules.tailHz(tail()));
    }

    /** How far a shader pack's sun stands apart from the racing one, 0 to 1 (SunRest). */
    public static float standing() {
        return PACK_SUN.standing();
    }

    /** A sky curve as the frame shows it (SkyCycle). */
    public static float shown(int curve) {
        return SHOWN[curve];
    }

    /**
     * The time of day the sky presents: with this module's own sky drawn last frame, only the sky colour and the clouds
     * read it, so it is the time whose daylight is the shown one; otherwise it is where a pack's sun is, which races with
     * the real one until it runs out and rests (SunRest).
     */
    public static float presentedTimeOfDay() {
        return skyDrawn ? daylightTimeOfDay : packTimeOfDay;
    }

    private static float restTimeOfDay() {
        return AccelerationSkyRules.restTimeOfDay(CelestialSmear.pathRotation());
    }

    /** A clock's hand, in turns. */
    public static double dial() {
        return dial;
    }

    static void markSkyDrawn() {
        skyDrawnNow = true;
    }
}
