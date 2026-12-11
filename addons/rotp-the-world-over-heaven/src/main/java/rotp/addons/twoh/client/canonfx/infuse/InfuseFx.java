package rotp.addons.twoh.client.canonfx.infuse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * Infuse (CANON-FX.md 3.8). While the state stands (a message at each 20-tick pass, kept 30 ticks), a faint golden crackle
 * on the target: two short zig-zag arcs on the faces it shows the camera, 3 ticks each, and three gold sparks a second.
 * At the dissolve the body is no longer drawn: square dust in its shape, its own colours with a tenth gold, loosens from
 * the feet up over 10 ticks, rises and shrinks in texel steps, gone at 20.
 */
@OnlyIn(Dist.CLIENT)
public final class InfuseFx {
    public static final int CRACKLE_TICKS = 30;
    public static final int DISSOLVE_TICKS = 20;
    public static final int DUST_PER_ENTITY = 200;
    public static final int DUST_CAP = 600;
    static final int GOLD = 0xF4C95D;
    static final int PALE_GOLD = 0xFFF1B8;
    private static final int HIDE_TICKS = 40;

    /** One mote of dust: its place in the body (from the feet), release tick, rise and drift a tick, colour. */
    public record Mote(float x, float y, float z, float release, float vy, float drift, int rgb) {}

    /** One dissolve: the feet, the body's width and height, its start (FxClock ticks), its motes. */
    public record Dust(Vec3 feet, float width, float height, long start, List<Mote> motes) {}

    private static final Map<Integer, Long> CRACKLE = new HashMap<>();
    private static final Map<Integer, Long> HIDDEN = new HashMap<>();
    private static final List<Dust> DUST = new ArrayList<>();

    private InfuseFx() {}

    /** The message's entry point (A7). */
    public static void crackle(ClientLevel level, int entityId) {
        CRACKLE.put(entityId, FxClock.ticks(level) + CRACKLE_TICKS);
    }

    /** overwrite_fx DISSOLVE (A8), forwarded by the add-on's client hooks. */
    public static void dissolve(ClientLevel level, int entityId) {
        Entity entity = level.getEntity(entityId);
        CRACKLE.remove(entityId);
        if (entity == null) {
            return;
        }
        long now = FxClock.ticks(level);
        HIDDEN.put(entityId, now + HIDE_TICKS);
        int used = 0;
        for (Dust d : DUST) {
            used += d.motes.size();
        }
        int count = Math.min(count(entity.getBbWidth(), entity.getBbHeight()), DUST_CAP - used);
        if (count <= 0) {
            return;
        }
        DUST.add(new Dust(entity.position(), entity.getBbWidth(), entity.getBbHeight(), now,
                motes(entity.getBbWidth(), entity.getBbHeight(), count, DustPalette.of(entity), entityId * 2654435761L)));
    }

    /** By the body's volume, 40 to 200. */
    public static int count(float width, float height) {
        return Math.max(40, Math.min(DUST_PER_ENTITY, Math.round(width * width * height * 250.0F)));
    }

    /** Dust in the body's shape: head, body, arms and legs for an upright body, else the box. */
    static List<Mote> motes(float w, float h, int count, int[] palette, long seed) {
        CanonRandom rng = new CanonRandom(seed);
        boolean upright = h >= 1.5F * w;
        List<Mote> out = new ArrayList<>(count);
        float hw = 0.42F * w;
        for (int i = 0; i < count; i++) {
            float x;
            float y;
            float z;
            if (upright) {
                float part = rng.f();
                if (part < 0.25F) {
                    x = (rng.f() - 0.5F) * 2 * hw;
                    y = h * (0.75F + 0.25F * rng.f());
                    z = (rng.f() - 0.5F) * 2 * hw;
                } else if (part < 0.55F) {
                    x = (rng.f() - 0.5F) * 2 * hw;
                    y = h * (0.375F + 0.375F * rng.f());
                    z = (rng.f() - 0.5F) * hw;
                } else if (part < 0.75F) {
                    float side = rng.f() < 0.5F ? -1.0F : 1.0F;
                    x = side * (hw + rng.f() * hw);
                    y = h * (0.375F + 0.375F * rng.f());
                    z = (rng.f() - 0.5F) * hw;
                } else {
                    x = (rng.f() - 0.5F) * 2 * hw;
                    y = h * 0.375F * rng.f();
                    z = (rng.f() - 0.5F) * hw;
                }
            } else {
                x = (rng.f() - 0.5F) * 0.9F * w;
                y = rng.f() * 0.9F * h;
                z = (rng.f() - 0.5F) * 0.9F * w;
            }
            int rgb = rng.f() < 0.1F ? GOLD : palette[(int) (rng.f() * palette.length) % palette.length];
            out.add(new Mote(x, y, z, 10.0F * y / Math.max(h, 0.1F), 0.03F + 0.05F * rng.f(), 0.02F * (rng.f() - 0.5F), rgb));
        }
        return out;
    }

    /** A mote's size in texels and alpha at {@code t} ticks after the dissolve; size 0 when gone. */
    public static float[] moteState(float release, float t) {
        if (t >= DISSOLVE_TICKS) {
            return new float[] {0.0F, 0.0F};
        }
        float age = Math.max(0.0F, t - release);
        float life = DISSOLVE_TICKS - release;
        float k = age / Math.max(life, 1.0E-3F);
        int[] steps = {2, 2, 1, 1};
        float size = age > 0.0F ? steps[Math.min(3, (int) (k * 4))] : 2.0F;
        return new float[] {size, age == 0.0F ? 1.0F : Math.max(0.0F, 1.0F - k * 0.6F)};
    }

    /** True while a dissolved entity's body must not be drawn. */
    public static boolean hidden(int entityId, long now) {
        Long until = HIDDEN.get(entityId);
        return until != null && now < until;
    }

    public static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        CRACKLE.values().removeIf(until -> until <= now);
        HIDDEN.values().removeIf(until -> until <= now);
        DUST.removeIf(d -> now - d.start > DISSOLVE_TICKS);
    }

    public static void render(FxDraw.Ctx ctx, ClientLevel level, float now, float partial) {
        if (!DUST.isEmpty()) {
            VertexConsumer out = ctx.translucent();
            for (Dust d : DUST) {
                float t = now - d.start;
                for (Mote m : d.motes) {
                    float[] s = moteState(m.release, t);
                    if (s[0] <= 0.0F) {
                        continue;
                    }
                    float age = Math.max(0.0F, t - m.release);
                    double x = d.feet.x + m.x * (1 + age * 0.04) + m.drift * age;
                    double y = d.feet.y + m.y + m.vy * age;
                    double z = d.feet.z + m.z * (1 + age * 0.04);
                    FxDraw.squareAt(out, ctx, x, y, z, s[0] * FxDraw.PX * 0.5F, FxDraw.argb(m.rgb, s[1]));
                }
            }
        }
        if (!CRACKLE.isEmpty()) {
            VertexConsumer halo = ctx.translucent();
            List<double[]> cores = new ArrayList<>();
            for (Iterator<Integer> it = CRACKLE.keySet().iterator(); it.hasNext(); ) {
                Entity e = level.getEntity(it.next());
                if (e != null) {
                    arcs(halo, ctx, e, now, partial, cores);
                }
            }
            VertexConsumer glow = ctx.additive();
            for (double[] c : cores) {
                FxDraw.squareAt(glow, ctx, c[0], c[1], c[2], (float) c[3], FxDraw.premultiply(GOLD, 1.0F));
            }
        }
    }

    /** Two arcs on the faces turned to the camera, re-drawn every 3 ticks; the gold cores are gathered for the light pass. */
    private static void arcs(VertexConsumer halo, FxDraw.Ctx ctx, Entity e, float now, float partial, List<double[]> cores) {
        Vec3 pos = e.getPosition(partial);
        AABB box = e.getBoundingBox().move(pos.subtract(e.position()));
        long cycle = (long) Math.floor(now / 3.0F);
        CanonRandom rng = new CanonRandom(e.getId() * 0x9E3779B9L + cycle * 17);
        double cx = (box.minX + box.maxX) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        double hx = (box.maxX - box.minX) * 0.5 + 0.03;
        double hz = (box.maxZ - box.minZ) * 0.5 + 0.03;
        double[][] faces = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
        List<double[]> seen = new ArrayList<>(2);
        for (double[] f : faces) {
            double fx = cx + f[0] * hx;
            double fz = cz + f[1] * hz;
            if ((ctx.camera().x - fx) * f[0] + (ctx.camera().z - fz) * f[1] > 0.0) {
                seen.add(f);
            }
        }
        if (seen.isEmpty()) {
            return;
        }
        double height = box.maxY - box.minY;
        for (int a = 0; a < 2; a++) {
            double[] f = seen.get((int) (rng.f() * seen.size()) % seen.size());
            double ux = f[1] != 0 ? 1.0 : 0.0;
            double uz = f[0] != 0 ? 1.0 : 0.0;
            double span = f[1] != 0 ? hx : hz;
            double x = cx + f[0] * hx + ux * (rng.f() - 0.5) * span;
            double z = cz + f[1] * hz + uz * (rng.f() - 0.5) * span;
            double y = box.minY + height * (0.2 + 0.7 * rng.f());
            int du = rng.f() < 0.5F ? 1 : -1;
            int segments = 5 + (int) (rng.f() * 3);
            for (int s = 0; s < segments; s++) {
                int len = 2 + (int) (rng.f() * 2);
                int dv = s % 2 == 0 ? 1 : -1;
                for (int k = 0; k < len; k++) {
                    FxDraw.squareAt(halo, ctx, x, y, z, FxDraw.PX, FxDraw.argb(PALE_GOLD, 0.22F));
                    cores.add(new double[] {x, y, z, FxDraw.PX * 0.5});
                    x += ux * FxDraw.PX * du;
                    z += uz * FxDraw.PX * du;
                    y += FxDraw.PX * dv;
                }
                if (rng.f() >= 0.7F) {
                    du = -du;
                }
            }
        }
        for (int i = 0; i < 3; i++) {
            long sparkCycle = (long) Math.floor((now + i * 7) / 20.0F * 3.0F);
            CanonRandom s = new CanonRandom(e.getId() * 31L + i * 131L + sparkCycle);
            cores.add(new double[] {cx + (s.f() - 0.5) * hx * 2.6, box.minY + s.f() * height,
                    cz + (s.f() - 0.5) * hz * 2.6, FxDraw.PX * 0.5});
        }
    }

    /** The ids of the entities crackling now, read-only (the realistic version reads them). */
    public static Set<Integer> crackling() {
        return Collections.unmodifiableSet(CRACKLE.keySet());
    }

    /** The dissolves now, read-only. */
    public static List<Dust> dusts() {
        return Collections.unmodifiableList(DUST);
    }

    public static int dust() {
        int n = 0;
        for (Dust d : DUST) {
            n += d.motes.size();
        }
        return n;
    }

    /** A texture's dust colours as a dissolve would take them (a player's skin when {@code skin}); for the fixture. */
    public static int[] paletteOf(ResourceLocation texture, boolean skin) {
        return DustPalette.ofTexture(texture, skin);
    }

    public static void clear() {
        CRACKLE.clear();
        HIDDEN.clear();
        DUST.clear();
        DustPalette.clear();
    }
}
