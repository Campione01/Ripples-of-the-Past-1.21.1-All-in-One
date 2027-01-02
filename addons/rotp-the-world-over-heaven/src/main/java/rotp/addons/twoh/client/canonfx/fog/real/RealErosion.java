package rotp.addons.twoh.client.canonfx.fog.real;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.fog.ErosionWisp;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealSoulStar;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;

/**
 * The realistic version of erosion (CANON-FX.md 12.4.6). The vapour: every spawn of the eroded effect's particle (vanilla
 * syncs it to everyone who sees the body, about five a second) arrives at {@link #spawned} whichever way it is drawn and
 * leaves three wisps on the body's surface, as the classic's three squares; each wisp is three soft puffs for 24 ticks.
 * The wisp of a death: drawn from ErosionWisp.wisps(), re-aimed at the eroder every frame, as a star (RealSoulStar,
 * ADDENDUM-55 section 2): its rays and blue halo, a pale-blue streak and thin black smoke, the gold glint with its flare,
 * the arrival.
 */
@OnlyIn(Dist.CLIENT)
public final class RealErosion implements RealFxItem {
    public static final RealErosion INSTANCE = new RealErosion();
    private static final List<RealErosionMath.VapourWisp> VAPOUR = new ArrayList<>();

    private RealErosion() {}

    /**
     * One spawn of the eroded effect's vapour particle at (x, y, z) (about five a second per eroded entity), {@code now}
     * in FxClock ticks: three wisps on the surface of the body it came from (vanilla puts the point inside the body's box),
     * kept whichever way the vapour is drawn so a switch changes the picture of the wisps already rising.
     */
    public static void spawned(ClientLevel level, double x, double y, double z, float now) {
        RandomSource rng = level.getRandom();
        LivingEntity body = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(x - 1.5, y - 3.0, z - 1.5, x + 1.5, y + 0.5, z + 1.5),
                e -> e.getBoundingBox().inflate(0.2).contains(x, y, z))) {
            double dx = e.getX() - x, dz = e.getZ() - z;
            if (dx * dx + dz * dz < best) {
                best = dx * dx + dz * dz;
                body = e;
            }
        }
        for (int i = 0; i < RealErosionMath.WISPS_PER_SPAWN; i++) {
            double yy = y + (i == 0 ? 0.0 : (rng.nextDouble() - 0.5) * 0.3);
            double[] p;
            if (body != null) {
                double turn = i == 0 ? 0.0 : (rng.nextDouble() - 0.5) * 2.4;
                p = RealErosionMath.onSurface(body.getX(), body.getY(), body.getZ(), body.getBbWidth(), body.getBbHeight(), x, yy, z, turn);
            } else {
                p = new double[] {x + (i == 0 ? 0.0 : (rng.nextDouble() - 0.5) * 0.3), yy, z + (i == 0 ? 0.0 : (rng.nextDouble() - 0.5) * 0.3)};
            }
            add(new RealErosionMath.VapourWisp(p[0], p[1], p[2], now, rng.nextInt(4) == 0, rng.nextInt(1 << 20)));
        }
    }

    /** Keeps at most VAPOUR_CAP wisps, the oldest go first. */
    static void add(RealErosionMath.VapourWisp w) {
        if (VAPOUR.size() >= RealErosionMath.VAPOUR_CAP) {
            VAPOUR.remove(0);
        }
        VAPOUR.add(w);
    }

    public static List<RealErosionMath.VapourWisp> vapour() {
        return VAPOUR;
    }

    @Override
    public RealFx.Item item() {
        return RealFx.Item.EROSION;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return ErosionWisp.active() > 0 || !VAPOUR.isEmpty();
    }

    @Override
    public void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        VAPOUR.removeIf(w -> now - w.born() >= RealErosionMath.VAPOUR_LIFE);
    }

    @Override
    public void clear() {
        VAPOUR.clear();
    }

    @Override
    public void collect(RealFxFrame f) {
        emitVapour(f, VAPOUR);
        ClientLevel level = f.level();
        for (ErosionWisp.Wisp w : ErosionWisp.wisps()) {
            Entity eroder = level.getEntity(w.eroderId());
            Vec3 to = eroder != null ? ErosionWisp.chest(eroder, FxShapes.drawnTick(eroder, f.partial())) : w.fallback();
            emitSoul(f, w.from(), to, f.now() - w.start(), w.duration(), w.corpse(), eroder != null);
        }
    }

    /** The vapour's puffs, faded near the eye (RealErosionMath.nearEye): in first person a player's own would fill his view. */
    public static void emitVapour(RealFxFrame f, List<RealErosionMath.VapourWisp> wisps) {
        for (RealErosionMath.VapourWisp w : wisps) {
            for (SmokeDraws.Smoke s : RealErosionMath.vapour(w, f.now())) {
                SmokeDraws.Smoke seen = RealErosionMath.nearEye(s, f.rx(s.x()), f.ry(s.y()), f.rz(s.z()));
                if (seen != null) {
                    SmokeEmit.smoke(f, seen);
                }
            }
        }
    }

    /**
     * One death's wisp at t ticks, flying {@code duration} ticks; eroder: in sight (else it rises and fades). The soul is
     * a star (ADDENDUM-55 section 2): RealSoulStar draws it on the classic's arc and timing.
     */
    public static void emitSoul(RealFxFrame f, Vec3 from, Vec3 to, float t, float duration, boolean corpse, boolean eroder) {
        RealSoulStar.emit(f, from, to, t, duration, corpse, eroder);
    }
}
