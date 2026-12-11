package rotp.addons.twoh.client.env;

import java.util.List;
import java.util.Objects;

/**
 * The camera's weather and time (ADDENDUM-52 section 3; the prototype's env_zone.CameraBlend), pure: per kind the rule
 * the camera is in (or none: the world's own), the value it had when that changed, and the ticks since; the value moves
 * to the new target over one second, eased (smoothstep), the time the shorter way round the day. Stepped once a client
 * tick (the tick advances first, so the value captured at a change is the one the last frame showed); read with the
 * partial tick. A target that is the world follows the world live (its rain fading, its clock running).
 */
public final class EnvBlend {
    /** One second. */
    public static final int TICKS = 20;
    private static final EnvZone.Kind[] KINDS = {EnvZone.Kind.WEATHER, EnvZone.Kind.TIME};

    /** What the world itself reports where the camera is: rain and thunder levels, the day time. */
    public record World(float rain, float thunder, double dayTime) {}

    private final EnvZone[] target = new EnvZone[2];
    private final int[] ticks = {TICKS, TICKS};
    private float startRain;
    private float startThunder;
    private double startTime;
    private boolean started;

    /** One tick: the camera at (x, z) among these rules. The first tick after {@link #reset} settles in place. */
    public void tick(List<EnvZone> zones, double x, double z, World world) {
        if (!started) {
            snap(zones, x, z, world);
            return;
        }
        for (int i = 0; i < KINDS.length; i++) {
            if (ticks[i] < TICKS) {
                ticks[i]++;
            }
            EnvZone zn = EnvZones.pick(zones, KINDS[i], x, z, target[i]);
            if (!Objects.equals(zn, target[i])) {
                capture(i, world);
                target[i] = zn;
                ticks[i] = 0;
            }
        }
    }

    /** Settled where the camera is (a login, a new dimension). */
    public void snap(List<EnvZone> zones, double x, double z, World world) {
        for (int i = 0; i < KINDS.length; i++) {
            target[i] = EnvZones.pick(zones, KINDS[i], x, z, null);
            ticks[i] = TICKS;
            capture(i, world);
        }
        started = true;
    }

    public void reset() {
        target[0] = target[1] = null;
        ticks[0] = ticks[1] = TICKS;
        started = false;
    }

    private void capture(int i, World world) {
        if (i == 0) {
            startRain = rain(world, 0.0F);
            startThunder = thunder(world, 0.0F);
        } else {
            startTime = dayTime(world, 0.0F);
        }
    }

    /** Eased progress toward the kind's target at the partial tick. */
    public float progress(EnvZone.Kind kind, float partial) {
        int t = ticks[kind.ordinal()];
        return t >= TICKS ? 1.0F : EnvZones.smooth((t + partial) / TICKS);
    }

    /** The rule of this kind the camera is in, or null. */
    public EnvZone target(EnvZone.Kind kind) {
        return target[kind.ordinal()];
    }

    /** Nothing differs from the world: no rule and no switch running. */
    public boolean settledOnWorld() {
        return target[0] == null && target[1] == null && ticks[0] >= TICKS && ticks[1] >= TICKS;
    }

    public float rain(World world, float partial) {
        EnvZone zn = target[0];
        float to = zn == null ? world.rain() : zn.weather().rain;
        return mix(startRain, to, progress(EnvZone.Kind.WEATHER, partial));
    }

    public float thunder(World world, float partial) {
        EnvZone zn = target[0];
        float to = zn == null ? world.thunder() : zn.weather().thunder;
        return mix(startThunder, to, progress(EnvZone.Kind.WEATHER, partial));
    }

    /** The day time in [0, 24000). */
    public double dayTime(World world, float partial) {
        EnvZone zn = target[1];
        double to = zn == null ? world.dayTime() : zn.dayTime();
        return EnvZones.slide(startTime, to, progress(EnvZone.Kind.TIME, partial));
    }

    private static float mix(float a, float b, float k) {
        return a + (b - a) * k;
    }
}
