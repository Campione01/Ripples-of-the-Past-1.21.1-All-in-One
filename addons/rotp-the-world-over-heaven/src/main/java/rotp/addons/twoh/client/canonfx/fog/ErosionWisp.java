package rotp.addons.twoh.client.canonfx.fog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.refvideo.SoulStar;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;
import rotp.addons.twoh.fx.ErosionWispFxOptions;

/**
 * A death while eroded (CANON-FX.md 3.6, its look by ADDENDUM-55 section 2): the soul, a white-blue star with black vapour
 * trailing (SoulStar), travels on an arc from the victim's chest to the eroder's, re-aimed at him every frame, in 10 to
 * 30 ticks by the distance; a gold glint follows 3 ticks behind when a corpse part went with it; a cross and six
 * sparkles at the arrival. With no eroder on this client the wisp rises and fades.
 */
@OnlyIn(Dist.CLIENT)
public final class ErosionWisp {
    public static final int CAP = 16;
    static final int SOUL = 0xF3EAFF;
    static final int GOLD = 0xF4C95D;
    static final float LIFT = 1.5F;
    static final float ARRIVAL_TICKS = 6.0F;

    /** One wisp: the victim's chest, the eroder, a corpse part with it, its start (FxClock ticks), flight ticks, and
     * where it rises to with no eroder on this client. */
    public record Wisp(Vec3 from, int eroderId, boolean corpse, long start, float duration, Vec3 fallback) {}

    private static final List<Wisp> WISPS = new ArrayList<>();

    private ErosionWisp() {}

    /** The message's entry point (A6). */
    public static void start(ClientLevel level, double x, double y, double z, ErosionWispFxOptions o) {
        if (WISPS.size() >= CAP) {
            WISPS.remove(0);
        }
        Vec3 from = new Vec3(x, y + 0.9, z);
        Entity eroder = level.getEntity(o.eroderId());
        float duration = eroder == null ? 20.0F : duration(from.distanceTo(chest(eroder, 1.0F)));
        WISPS.add(new Wisp(from, o.eroderId(), o.corpse(), FxClock.ticks(level), duration, from.add(0.0, 3.0, 0.0)));
    }

    /** Ticks for a flight of {@code distance} blocks: 1.2 blocks a tick, from 10 to 30. */
    public static float duration(double distance) {
        return (float) Math.max(10.0, Math.min(30.0, distance / 1.2));
    }

    public static Vec3 chest(Entity e, float partial) {
        return e.getPosition(partial).add(0.0, e.getBbHeight() * 0.6, 0.0);
    }

    /** The quadratic arc from {@code a} to {@code b}, its middle lifted {@link #LIFT} blocks. */
    public static Vec3 arc(Vec3 a, Vec3 b, float k) {
        Vec3 m = a.add(b).scale(0.5).add(0.0, LIFT, 0.0);
        double u = 1.0 - k;
        return a.scale(u * u).add(m.scale(2.0 * u * k)).add(b.scale(k * k));
    }

    public static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        WISPS.removeIf(w -> now - w.start > w.duration + ARRIVAL_TICKS + 4);
    }

    /** The soul as a star (ADDENDUM-55 section 2): SoulStar draws it on the same arc, timing and fallback. */
    public static void render(FxDraw.Ctx ctx, ClientLevel level, float now, float partial) {
        for (Wisp w : WISPS) {
            Entity eroder = level.getEntity(w.eroderId);
            Vec3 to = eroder != null ? chest(eroder, FxShapes.drawnTick(eroder, partial)) : w.fallback;
            SoulStar.drawClassic(ctx, w.from, to, now - w.start, w.duration, w.corpse, eroder != null);
        }
    }

    public static int active() {
        return WISPS.size();
    }

    /** The wisps now, read-only (the realistic version reads them). */
    public static List<Wisp> wisps() {
        return Collections.unmodifiableList(WISPS);
    }

    public static void clear() {
        WISPS.clear();
    }
}
