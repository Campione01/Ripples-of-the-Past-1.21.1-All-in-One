package rotp.addons.twoh.client.env;

/**
 * When a thunder rule flashes (ADDENDUM-52 section 3; ruling 2 of 2026-11-27), pure: the world's lightning comes from
 * the server's bolts, a thunder rule's only on the client, so its strikes follow a schedule every client computes alike
 * from the rule and the game time. Each 6-second slot holds a strike with probability 0.6 somewhere in its first five
 * seconds: the sky flashes for 3 ticks (vanilla's bolt sets the flash for its life of 3 ticks), and one strike in three
 * flashes again 2-7 ticks later. The distant thunder is heard once at the strike, vanilla's sound, quieter than a strike's
 * (0.5), by everyone in the rule and fading to nothing 32 blocks outside its wall.
 */
public final class EnvThunder {
    public static final int SLOT = 120;
    public static final double CHANCE = 0.6;
    public static final int FIRST = 10;
    public static final int SPREAD = 90;
    public static final int FLASH_TICKS = 3;
    public static final float VOLUME = 0.5F;
    public static final double HEARD_OUTSIDE = 32.0;

    /** A strike: its first tick, the tick it flashes again (or -1), where it falls, the thunder's pitch. */
    public record Strike(long tick, long again, double x, double z, float pitch) {}

    private EnvThunder() {}

    /** The strike in this slot of the rule, or null. */
    public static Strike strike(EnvZone zone, long slot) {
        long h = mix(zone.id() * 0x9E3779B97F4A7C15L + slot);
        if (unit(h) >= CHANCE) {
            return null;
        }
        long h1 = mix(h + 1);
        long h2 = mix(h + 2);
        long h3 = mix(h + 3);
        long h4 = mix(h + 4);
        long tick = slot * SLOT + FIRST + (long) (unit(h1) * SPREAD);
        long again = unit(h2) < 1.0 / 3.0 ? tick + FLASH_TICKS + 2 + (long) (unit(h3) * 6) : -1L;
        double ang = unit(h4) * Math.PI * 2.0;
        double r = zone.walled() ? Math.sqrt(unit(mix(h + 5))) * zone.radius() : 0.0;
        return new Strike(tick, again, zone.cx() + r * Math.cos(ang), zone.cz() + r * Math.sin(ang),
                0.8F + 0.2F * (float) unit(mix(h + 6)));
    }

    /** The strike of the slot holding {@code tick}, or null. */
    public static Strike strikeAt(EnvZone zone, long tick) {
        return strike(zone, Math.floorDiv(tick, SLOT));
    }

    /** The rule's sky flashes at this tick. */
    public static boolean flashing(EnvZone zone, long tick) {
        Strike s = strikeAt(zone, tick);
        return s != null && (tick >= s.tick() && tick < s.tick() + FLASH_TICKS
                || s.again() >= 0 && tick >= s.again() && tick < s.again() + FLASH_TICKS);
    }

    /** The thunder starts at this tick. */
    public static boolean thunderAt(EnvZone zone, long tick) {
        Strike s = strikeAt(zone, tick);
        return s != null && s.tick() == tick;
    }

    /** How loud this camera hears the rule's thunder (0: not at all). */
    public static float volume(EnvZone zone, double x, double z) {
        double out = -zone.depthIn(x, z);
        if (out <= 0.0) {
            return VOLUME;
        }
        return out >= HEARD_OUTSIDE ? 0.0F : VOLUME * (float) (1.0 - out / HEARD_OUTSIDE);
    }

    static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }
}
