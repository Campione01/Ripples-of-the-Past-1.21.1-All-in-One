package rotp.addons.twoh.client.canonfx.fog.real;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.fog.DarkFog;
import rotp.addons.twoh.client.canonfx.fog.FogShapes;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxLight;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.wind.real.RealWhirlwind;

/**
 * The realistic version of the dark fog (CANON-FX.md 12.4.5), drawn from DarkFog.fields(). Keeps each field's wake (a
 * point every 4 ticks while it moves, by the field's key) and its anchor (where it was first seen, so the smoke's
 * pattern never jumps). Per frame: the nearest {@code RealFxBudget.maxDarkFogVolumes()} (4, 2 a step down) as ray-marched
 * volumes, the others plain puffs; for every field the energy spot (surface light), its light on the scene and six
 * violet sparks. A field the server stopped sending thins and spreads over the classic's 10 ticks.
 */
@OnlyIn(Dist.CLIENT)
public final class RealDarkFog implements RealFxItem {
    public static final RealDarkFog INSTANCE = new RealDarkFog();
    public static final String FOG = "darkfog";
    public static final String SPOT = "darkfog_spot";
    /** The shared march's Sigma, PhaseG, StepLen, MinSteps, MaxSteps (realfx_items.draw_dark_fog). */
    static final float[] FOG_MARCH = {1.25F, 0.25F, 0.12F, 6, 20};
    static final float POINT_R0 = 1.1F;

    /** One field as drawn (DarkFog.View) and the sky's light where it is. */
    public record Field(long key, double x, double y, double z, float radius, double groundY, long born, long lastSeen, long seed,
                        RealFxLight.Sky sky) {}

    /** A field's wake and anchor. */
    public static final class Track {
        final List<RealDarkFogMath.WakePoint> wake = new ArrayList<>();
        final double[] anchor;

        public Track(double[] anchor) {
            this.anchor = anchor;
        }

        public List<RealDarkFogMath.WakePoint> wake() {
            return wake;
        }
    }

    private static final Map<Long, Track> TRACKS = new HashMap<>();

    private RealDarkFog() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.DARK_FOG;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return DarkFog.active() > 0;
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealFxShaders.Spec.fullscreen(FOG, "darkfog.fsh"), RealFxShaders.Spec.fullscreen(SPOT, "darkfog_spot.fsh"),
                RealDarkFogScreen.SPEC);
    }

    /** Each tick, drawn or not (so a switch finds the wake): the wakes follow the fields; a field gone takes its own. */
    @Override
    public void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        Map<Long, Track> live = new HashMap<>();
        for (DarkFog.View v : DarkFog.fields()) {
            Track tr = TRACKS.get(v.key());
            if (tr == null) {
                tr = new Track(RealWhirlwind.anchor(v.centre().x, v.groundY(), v.centre().z));
            }
            if (v.lastSeen() == now) {
                RealDarkFogMath.record(tr.wake, v.centre().x, v.groundY(), v.centre().z, now);
            }
            live.put(v.key(), tr);
        }
        TRACKS.clear();
        TRACKS.putAll(live);
        RealDarkFogScreen.INSTANCE.releaseIdle(System.nanoTime());
    }

    @Override
    public void clear() {
        TRACKS.clear();
    }

    @Override
    public void close() {
        RealDarkFogScreen.INSTANCE.close();
    }

    @Override
    public void collect(RealFxFrame f) {
        List<Field> fields = new ArrayList<>();
        for (DarkFog.View v : DarkFog.fields()) {
            fields.add(new Field(v.key(), v.centre().x, v.centre().y, v.centre().z, v.radius(), v.groundY(), v.born(), v.lastSeen(),
                    v.seed(), f.sky(new Vec3(v.centre().x, v.groundY() + 1.0, v.centre().z))));
        }
        emit(f, fields, TRACKS, f.budget().maxDarkFogVolumes());
    }

    /** The frame's passes, lights, sparks and puffs for these fields (tracks by key), the nearest {@code cap} as volumes. */
    public static void emit(RealFxFrame f, List<Field> fields, Map<Long, Track> tracks, int cap) {
        Vec3 cam = f.camera();
        float now = f.now();
        List<Field> order = new ArrayList<>(fields);
        order.sort(Comparator.comparingDouble(fl -> distance(fl, cam)));
        int volumes = 0;
        for (Field fl : order) {
            float k = FogShapes.fade(fl.lastSeen(), now);
            if (k <= 0.0F) {
                continue;
            }
            Track tr = tracks.computeIfAbsent(fl.key(), key -> new Track(RealWhirlwind.anchor(fl.x(), fl.groundY(), fl.z())));
            float t = now - fl.born();
            float pulse = FogShapes.spotPulse(t);
            float radius = RealDarkFogMath.fadingRadius(fl.radius(), k);
            if (volumes < cap) {
                volumes++;
                volume(f, fl, tr, radius, t, pulse, k);
            } else {
                for (SmokeDraws.Smoke s : RealDarkFogMath.fallback(fl.x(), fl.groundY(), fl.z(), radius, t, k, fl.seed())) {
                    SmokeEmit.smoke(f, s);
                }
            }
            double gx = fl.x(), gy = fl.groundY(), gz = fl.z();
            float[] centre = {f.rx(gx), f.ry(gy), f.rz(gz)};
            f.pass(RealFxBatch.Layer.SURFACE, SPOT, new AABB(gx - 0.9, gy - 0.2, gz - 0.9, gx + 0.9, gy + 0.2, gz + 0.9), p -> {
                p.set("Centre", centre[0], centre[1], centre[2]);
                p.set("Pulse", pulse);
                p.set("Fade", k);
            });
            SmokeEmit.light(f, RealDarkFogMath.spotLight(gx, gy, gz, pulse, k));
            for (SmokeDraws.Line l : RealDarkFogMath.sparks(fl.seed(), gx, gy, gz, radius, t, k)) {
                SmokeDraws.Line near = RealDarkFogMath.nearEye(l, cam.x, cam.y, cam.z);
                if (near != null) {
                    SmokeEmit.line(f, near);
                }
            }
        }
    }

    private static void volume(RealFxFrame f, Field fl, Track tr, float radius, float t, float pulse, float k) {
        Vec3 cam = f.camera();
        double[] o = tr.anchor;
        List<RealDarkFogMath.Puff> puffs = RealDarkFogMath.puffs(fl.x(), fl.groundY(), fl.z(), tr.wake, f.now());
        RealDarkFogMath.Box box = RealDarkFogMath.box(puffs, radius);
        float[][] packed = new float[9][];
        for (int i = 0; i < 9; i++) {
            RealDarkFogMath.Puff q = i < puffs.size() ? puffs.get(i) : null;
            packed[i] = q == null ? new float[4] : new float[] {(float) (q.x() - o[0]), (float) (q.y() - o[1]),
                    (float) (q.z() - o[2]), q.weight()};
        }
        int n = puffs.size();
        float light = RealDarkFogMath.smokeLight(pulse, k);
        float[] pointPos = {f.rx(fl.x()), f.ry(fl.groundY() + 0.2), f.rz(fl.z())};
        AABB aabb = new AABB(box.lo()[0], box.lo()[1], box.lo()[2], box.hi()[0], box.hi()[1], box.hi()[2]);
        f.pass(RealFxBatch.Layer.VOLUME, FOG, aabb, p -> {
            p.set("Sigma", FOG_MARCH[0]).set("PhaseG", FOG_MARCH[1]).set("StepLen", FOG_MARCH[2]).setInt("MinSteps", (int) FOG_MARCH[3])
                    .setInt("MaxSteps", (int) FOG_MARCH[4]);
            RealWhirlwind.sky(p, fl.sky());
            p.set("CamPos", (float) (cam.x - o[0]), (float) (cam.y - o[1]), (float) (cam.z - o[2]));
            for (int i = 0; i < 9; i++) {
                p.set("Puff" + i, packed[i][0], packed[i][1], packed[i][2], packed[i][3]);
            }
            p.setInt("Puffs", n);
            p.set("Radius", radius);
            p.set("Clock", t);
            p.set("Fade", k);
            p.set("BoxBase", (float) (box.x() - o[0]), (float) (box.y() - o[1]), (float) (box.z() - o[2]));
            p.set("BoxR", (float) box.radius());
            p.set("BoxH", (float) box.height());
            p.set("PointPos", pointPos[0], pointPos[1], pointPos[2]);
            p.set("PointColor", RealDarkFogMath.SPOT[0] * light, RealDarkFogMath.SPOT[1] * light, RealDarkFogMath.SPOT[2] * light);
            p.set("PointR0", POINT_R0);
        });
    }

    static double distance(Field fl, Vec3 camera) {
        double dx = fl.x() - camera.x;
        double dy = fl.groundY() + 0.4 - camera.y;
        double dz = fl.z() - camera.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The tracks (for the offline check and the fixture). */
    public static Map<Long, Track> tracks() {
        return TRACKS;
    }
}
