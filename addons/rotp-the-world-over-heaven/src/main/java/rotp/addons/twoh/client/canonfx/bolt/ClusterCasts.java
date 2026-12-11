package rotp.addons.twoh.client.canonfx.bolt;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * The cluster casts this client has seen (CANON-FX.md 13.2, 13.7 ruling 2), keyed by the bolts' cast id: one white
 * flash at the centre per cast, {@link #FLASH_AT} ticks after its first bolt came into view. The centre and the radius
 * come from the bolt (TwohBoltColour); a radius of 0 is taken as the farthest ground point seen so far. Pure state, plus
 * the classic flash ({@link #drawClassic}); the realistic one is RealBolts'.
 */
public final class ClusterCasts {
    public static final float FLASH_AT = 5.0F;
    public static final float FLASH_TICKS = 8.0F;
    /** The realistic version's air shimmers this long after the flash. */
    public static final float SHIMMER_TICKS = 20.0F;
    static final float FORGET_TICKS = 60.0F;
    static final float[] DISC = {0.7F, 0.7F, 0.5F, 0.5F, 0.3F, 0.3F, 0.15F, 0.15F};
    static final int WHITE = 0xFFFFFF;
    static final int PALE = 0xFFF1B8;
    static final float LIFT = 0.015F;

    /** A cast: its id, centre, radius, the first time a bolt of it was seen, and that bolt's colour. */
    public record Cast(int id, Vec3 centre, float radius, float first, boolean red) {
        public float flashAge(float now) {
            return now - first - FLASH_AT;
        }
    }

    private static final Map<Integer, Cast> CASTS = new LinkedHashMap<>();

    private ClusterCasts() {}

    /**
     * A bolt of cast {@code id} was seen at {@code now}: its ground point plus the centre offset is the centre; radius
     * 0 grows to the farthest ground point seen.
     */
    public static void note(int id, Vec3 ground, float centreX, float centreY, float centreZ, float radius, boolean red,
            float now) {
        if (id < 0) {
            return;
        }
        Vec3 centre = ground.add(centreX, centreY, centreZ);
        float seen = (float) Math.hypot(centreX, centreZ);
        Cast cast = CASTS.get(id);
        if (cast == null) {
            CASTS.put(id, new Cast(id, centre, radius > 0.0F ? radius : seen, now, red));
        }
        else if (radius <= 0.0F && seen > cast.radius()) {
            CASTS.put(id, new Cast(id, cast.centre(), seen, cast.first(), cast.red()));
        }
    }

    /** The casts whose flash (or the realistic shimmer after it) shows at {@code now}; old ones are forgotten. */
    public static List<Cast> showing(float now) {
        List<Cast> out = new ArrayList<>();
        Iterator<Cast> it = CASTS.values().iterator();
        while (it.hasNext()) {
            Cast cast = it.next();
            if (now - cast.first() > FORGET_TICKS) {
                it.remove();
                continue;
            }
            float age = cast.flashAge(now);
            if (age >= 0.0F && age < SHIMMER_TICKS) {
                out.add(cast);
            }
        }
        return out;
    }

    public static int remembered() {
        return CASTS.size();
    }

    public static void clear() {
        CASTS.clear();
    }

    /** The ground's white under the area at this flash age (stepped), 0 outside the flash. */
    public static float disc(float age) {
        return age >= 0.0F && age < FLASH_TICKS ? DISC[(int) age] : 0.0F;
    }

    /** A texel centre {@code r} blocks from the centre: the white disc (full to R/2, 0.55 to R) or the running ring. */
    public static float groundAlpha(float r, float radius, float age) {
        float d = disc(age);
        float discA = r < 0.5F * radius ? d : r < radius ? d * 0.55F : 0.0F;
        float ringR = radius * (0.35F + 0.95F * Math.min(age / 6.0F, 1.0F));
        float ringA = Math.max(0.0F, 1.0F - age / 6.0F);
        float ring = Math.abs(r - ringR) < FxDraw.PX && age < FLASH_TICKS ? ringA * 0.9F : 0.0F;
        return Math.max(discA, ring);
    }

    /**
     * The classic flash (the lane's a50_proto classic_centre_flash): the ground under the area white, a 2-texel ring
     * running out from 0.35 R to 1.3 R, a pixel burst 0.9 up (a 3 x 3 core and a cross, gone at 3) and 16 white sparks.
     */
    static void drawClassic(VertexConsumer out, FxDraw.Ctx ctx, Cast cast, float age) {
        if (age < 0.0F || age >= FLASH_TICKS) {
            return;
        }
        Vec3 c = cast.centre();
        float radius = Math.max(cast.radius(), 1.0F);
        float reach = radius * 1.3F + FxDraw.PX * 2;
        float y = ctx.ry(c.y + LIFT);
        int rowLo = (int) Math.floor((c.z - reach) * 16.0);
        int rowHi = (int) Math.ceil((c.z + reach) * 16.0);
        int colLo = (int) Math.floor((c.x - reach) * 16.0);
        int colHi = (int) Math.ceil((c.x + reach) * 16.0);
        for (int row = rowLo; row <= rowHi; row++) {
            double sz = row / 16.0 + 1.0 / 32.0 - c.z;
            int runStart = colLo;
            float runA = alphaAt(colLo, sz, c, radius, age);
            for (int col = colLo + 1; col <= colHi + 1; col++) {
                float a = col <= colHi ? alphaAt(col, sz, c, radius, age) : -1.0F;
                if (a != runA) {
                    if (runA > 0.0F) {
                        float x0 = ctx.rx(runStart / 16.0);
                        float x1 = ctx.rx(col / 16.0);
                        float z0 = ctx.rz(row / 16.0);
                        float z1 = ctx.rz((row + 1) / 16.0);
                        FxDraw.quad(out, ctx.pose(), x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0,
                                FxDraw.argb(WHITE, runA), 0, 1, 0);
                    }
                    runStart = col;
                    runA = a;
                }
            }
        }
        if (age < 3.0F) {
            int a = (int) age;
            float t = 2 * FxDraw.PX;
            double px = c.x;
            double py = c.y + 0.9;
            double pz = c.z;
            if (a < 2) {
                for (int i = -1; i <= 1; i++) {
                    for (int j = -1; j <= 1; j++) {
                        burstSquare(out, ctx, px, py, pz, i * t, j * t, t, WHITE);
                    }
                }
            }
            else {
                burstSquare(out, ctx, px, py, pz, 0.0F, 0.0F, t, WHITE);
            }
            int arm = a == 0 ? 5 : a == 1 ? 4 : 2;
            for (int k = 1; k <= arm; k++) {
                int colour = k > arm - 2 ? PALE : WHITE;
                float d = (k + 1) * t;
                burstSquare(out, ctx, px, py, pz, d, 0.0F, t, colour);
                burstSquare(out, ctx, px, py, pz, -d, 0.0F, t, colour);
                burstSquare(out, ctx, px, py, pz, 0.0F, d, t, colour);
                burstSquare(out, ctx, px, py, pz, 0.0F, -d, t, colour);
            }
        }
        CanonRandom rng = new CanonRandom(cast.id() + 501L);
        int argb = FxDraw.argb(WHITE, 1.0F);
        for (int i = 0; i < 16; i++) {
            double ang = 2 * Math.PI * (i + rng.f() * 0.5) / 16;
            double sp = 0.18 + 0.12 * rng.f();
            double vy = 0.3 + 0.2 * rng.f();
            double qy = c.y + 0.1 + vy * age - 0.04 * age * age;
            if (qy > c.y) {
                FxDraw.squareAt(out, ctx, c.x + Math.cos(ang) * sp * age, qy, c.z + Math.sin(ang) * sp * age,
                        FxDraw.PX, argb);
            }
        }
    }

    private static float alphaAt(int col, double sz, Vec3 c, float radius, float age) {
        double sx = col / 16.0 + 1.0 / 32.0 - c.x;
        return groundAlpha((float) Math.hypot(sx, sz), radius, age);
    }

    /** One texel of the burst, (right, up) blocks from its centre in the camera's plane. */
    private static void burstSquare(VertexConsumer out, FxDraw.Ctx ctx, double px, double py, double pz, float right,
            float up, float side, int rgb) {
        double x = px - ctx.left().x() * right + ctx.up().x() * up;
        double y = py - ctx.left().y() * right + ctx.up().y() * up;
        double z = pz - ctx.left().z() * right + ctx.up().z() * up;
        FxDraw.squareAt(out, ctx, x, y, z, side * 0.5F, FxDraw.argb(rgb, 1.0F));
    }
}
