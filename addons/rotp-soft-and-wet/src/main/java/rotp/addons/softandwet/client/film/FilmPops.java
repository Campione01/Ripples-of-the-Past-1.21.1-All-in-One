package rotp.addons.softandwet.client.film;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Popped films (DESIGN.md 6.5, the owner's realistic look): the film tears into a ring that races outward and fades in a
 * few ticks, and its water flies off as a quick spray of droplets that fall under gravity and fade. Each burst is fixed
 * when it starts (its droplets' directions and speeds from a seed), so every frame places them from the time alone.
 * Pure: the plain tests check its timing and layout.
 */
public final class FilmPops {
    /** Ticks the film's ring lasts. */
    public static final float RING_TICKS = 5F;
    /** Ticks the longest droplet lasts. */
    public static final float DROP_TICKS = 14F;
    /** Droplets kept at once over all bursts; a burst past it brings fewer. */
    public static final int DROP_BUDGET = 480;
    /** Blocks per tick squared a droplet falls by. */
    public static final float GRAVITY = 0.035F;

    private record Drop(float dx, float dy, float dz, float speed, float radius, float life) {}

    private record Burst(double x, double y, double z, float radius, float start, int style, int tint, float light,
            List<Drop> drops) {}

    private final List<Burst> bursts = new ArrayList<>();
    private int drops;

    public boolean any() {
        return !bursts.isEmpty();
    }

    public int bursts() {
        return bursts.size();
    }

    public int drops() {
        return drops;
    }

    /** How many droplets a film of this radius breaks into. */
    public static int dropCount(float radius) {
        return Math.max(8, Math.min(44, Math.round(8 + radius * 28)));
    }

    /**
     * A film of {@code radius} popped at world {@code x, y, z} at time {@code now} (ticks). {@code style} is the film's
     * ({@link FilmQueue#SOAP} or {@link FilmQueue#WATER}), {@code tint} its colour, {@code light} the light there (as {@link FilmPass#light}).
     */
    public void burst(double x, double y, double z, float radius, float now, int style, int tint, float light,
            long seed) {
        Random random = new Random(seed);
        int count = Math.min(dropCount(radius), Math.max(0, DROP_BUDGET - drops));
        List<Drop> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // directions over the sphere, a little more of them upward and outward than down
            double u = random.nextDouble() * 2 - 1;
            double a = random.nextDouble() * Math.PI * 2;
            double s = Math.sqrt(1 - u * u);
            float dy = (float) (u * 0.85 + 0.15);
            float dx = (float) (s * Math.cos(a));
            float dz = (float) (s * Math.sin(a));
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float speed = (0.09F + 0.11F * random.nextFloat()) * (0.7F + Math.min(radius, 1.2F) * 0.6F);
            float size = (0.009F + 0.012F * random.nextFloat()) * (radius > 0.6F ? 1.5F : 1F);
            float life = DROP_TICKS * (0.55F + 0.45F * random.nextFloat());
            list.add(new Drop(dx / len, dy / len, dz / len, speed, size, life));
        }
        drops += count;
        bursts.add(new Burst(x, y, z, radius, now, style, tint, light, list));
    }

    /** Drops the bursts that have ended by {@code now}. */
    public void prune(float now) {
        bursts.removeIf(b -> {
            if (now - b.start() > Math.max(RING_TICKS, DROP_TICKS)) {
                drops -= b.drops().size();
                return true;
            }
            return false;
        });
    }

    public void clear() {
        bursts.clear();
        drops = 0;
    }

    /** Puts every live ring and droplet into the frame's queue, camera at world {@code cx, cy, cz}. */
    public void emit(FilmQueue queue, double cx, double cy, double cz, float now) {
        for (Burst b : bursts) {
            float age = now - b.start();
            if (age < 0) {
                continue;
            }
            if (age < RING_TICKS) {
                float p = age / RING_TICKS;
                queue.add(0, b.x() - cx, b.y() - cy, b.z() - cz, b.radius(), FilmQueue.RING,
                        (float) Math.pow(1 - p, 1.5), b.light(), b.start() % 97F, b.tint(), 0F, 0, FilmQueue.NONE, 0, 0F,
                        b.style() == FilmQueue.WATER ? 900F : 420F, p);
            }
            for (Drop d : b.drops()) {
                if (age >= d.life()) {
                    continue;
                }
                double[] at = dropAt(b, d, age);
                float fade = Math.min(1F, (d.life() - age) / (d.life() * 0.3F));
                queue.add(0, at[0] - cx, at[1] - cy, at[2] - cz, d.radius(), FilmQueue.DROP, fade, b.light(), 0F,
                        b.style() == FilmQueue.WATER ? b.tint() : 0xEAF4FF, 0.3F, 0, FilmQueue.NONE, 0, 0F, 0F,
                        age / d.life());
            }
        }
    }

    /** Where droplet {@code d} of burst {@code b} is {@code age} ticks after the pop: thrown off the film, falling. */
    private static double[] dropAt(Burst b, Drop d, float age) {
        double sx = b.x() + d.dx() * b.radius();
        double sy = b.y() + d.dy() * b.radius();
        double sz = b.z() + d.dz() * b.radius();
        return new double[] {sx + d.dx() * d.speed() * age, sy + d.dy() * d.speed() * age - 0.5 * GRAVITY * age * age,
                sz + d.dz() * d.speed() * age};
    }

    /** The first droplet of the newest burst, at {@code age}: for the plain tests. */
    double[] firstDropAt(float age) {
        Burst b = bursts.get(bursts.size() - 1);
        return dropAt(b, b.drops().get(0), age);
    }
}
