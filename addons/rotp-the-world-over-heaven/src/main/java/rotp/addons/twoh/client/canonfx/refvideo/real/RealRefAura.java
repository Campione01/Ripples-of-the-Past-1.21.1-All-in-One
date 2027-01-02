package rotp.addons.twoh.client.canonfx.refvideo.real;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlames;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;
import rotp.addons.twoh.client.canonfx.refvideo.RefAuraFx;

/**
 * The realistic reference-video aura (ADDENDUM-55 sections 1, 9; refvideo_mock.real_aura and burst_real): per body two
 * passes of refaura.fsh (the mist and the soft tongues into the VOLUME layer, their glows into EMISSION), the shards as
 * dark flakes lit by the sky with a violet spark on most, the glints as a white point, a gold halo and four short rays,
 * and on a Stand in realm_cast the purple bolts with their medium, the palms' flash and the chest's light.
 */
@OnlyIn(Dist.CLIENT)
public final class RealRefAura implements RealFxItem {
    public static final RealRefAura INSTANCE = new RealRefAura();
    public static final String PROGRAM = "refaura";
    public static final int MAX_TONGUES = 42;
    public static final int VEC4_PER_TONGUE = 5;
    /** Where the last point's x stands in a spine, and so in a packed tongue; the first point's is at 0. */
    private static final int TIP = 2 * (RefAura.SPINE - 1);
    /**
     * The shaders' noise repeats every 16 of its lattice's cells, in its second octave at 2.03 times the pace. The mist rises
     * by 0.05 cells a tick, the tongues' smoke by 0.12: in so many ticks both octaves of both have gone whole rounds.
     */
    private static final double CLOCK_TURN = 160_000.0;
    /** refaura.fsh's and ow_flame.fsh's MASS_SPIN. */
    private static final double MASS_SPIN = 0.35;
    public static final float[] DEEP_VEIL = scale(LinearColours.linearRaw(RefAura.DEEP), 0.4F);
    public static final float[] MID_VEIL = scale(LinearColours.linearRaw(RefAura.MID), 0.35F);
    public static final float[] INK = LinearColours.linearRaw(RefAura.INK);
    public static final float[] MID_GLOW = LinearColours.linear(RefAura.MID);
    public static final float[] LITE_GLOW = LinearColours.linear(RefAura.LITE);
    public static final float[] GLINT = LinearColours.linear(RefAura.GLINT_GOLD);
    public static final float[] WHITE = {1.0F, 1.0F, 1.0F};
    public static final float[] BURST_CORE = LinearColours.linear(RefAura.BURST_CORE);
    public static final float[] BURST_GLOW = LinearColours.linear(RefAura.BURST_GLOW);
    public static final float[] BURST_OUTER = LinearColours.linearRaw(RefAura.BURST_OUTER);

    private RealRefAura() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.REF_AURA;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return RefAuraFx.settingStrength() > 0.0;
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealFxShaders.Spec.fullscreen(PROGRAM, "refaura.fsh"));
    }

    @Override
    public void collect(RealFxFrame f) {
        double now = FxClock.exact(f.level(), f.partial());
        List<RefAuraFx.Body> bodies = RefAuraFx.bodies(f.level(), f.camera(), f.partial());
        for (RefAuraFx.Body b : bodies) {
            boolean claimed = AuraFlames.claimed(b.entity().getId(), f.partial());
            if (claimed) {
                AuraFlames.aura(b);
            }
            emit(f, b, StoppedTime.now(b.entity(), now), claimed);
        }
    }

    /**
     * What refaura.fsh and ow_flame.fsh get as their clock, in ticks: small, so that a float keeps it exact however long the
     * world runs. It begins anew after {@link #CLOCK_TURN}, where the noise has come round to where it was, and
     * {@link #mistPhase} makes up for the rest: nothing jumps.
     */
    public static float clock(double now) {
        return (float) (now - turned(now));
    }

    /** Where the mist's edge tongues of a body start, for the {@link #clock} of the same moment. */
    public static float mistPhase(long seed, double now) {
        return (float) (Math.floorMod(seed, 97L) * 0.37 - MASS_SPIN * turned(now) % (2.0 * Math.PI));
    }

    private static double turned(double now) {
        return CLOCK_TURN * Math.floor(now / CLOCK_TURN);
    }

    /** How far past its spine a tongue still shows (its glow, in half widths at the root, the 1.4 widening in it). */
    public static final double REACH = 1.4 * 1.6;
    /** The mist's edge at most (refaura.fsh: 1 + (1.297 - 1) x 0.15 / 0.22, its ellipse's radius). */
    public static final double MIST_REACH = 1.0 + 0.22 * 1.35 * (0.15 / 0.22);

    /**
     * How far from the straight line between its root and its tip a tongue is still seen: its spine's largest distance from
     * that line, and what shows past the spine. No pixel farther off is touched by the tongue.
     *
     * @param spine x and y of its {@link RefAura#SPINE} points, in blocks
     * @param wide  its width at the root, in {@link RefAura#PX}
     */
    public static double bound(double[] spine, double wide) {
        double ux = spine[TIP] - spine[0];
        double uy = spine[TIP + 1] - spine[1];
        double length2 = Math.max(ux * ux + uy * uy, 1.0E-12);
        double bow = 0.0;
        for (int i = 2; i < TIP; i += 2) {
            double x = spine[i] - spine[0];
            double y = spine[i + 1] - spine[1];
            double along = Math.clamp((x * ux + y * uy) / length2, 0.0, 1.0);
            bow = Math.max(bow, Math.hypot(x - along * ux, y - along * uy));
        }
        return bow + REACH * 0.5 * wide * RefAura.PX + 0.01;
    }

    /**
     * The live tongues packed for refaura.fsh, {@link #VEC4_PER_TONGUE} vec4 each (the spine's 7 points, w0, g; life,
     * its noise offset, its {@link #bound}); at most MAX_TONGUES.
     */
    public static float[] pack(List<RefAura.Tongue> tongues) {
        List<RefAura.Tongue> live = new ArrayList<>();
        for (RefAura.Tongue tg : tongues) {
            if (tg.g() > 0 && tg.life() > 0 && live.size() < MAX_TONGUES) {
                live.add(tg);
            }
        }
        float[] out = new float[live.size() * VEC4_PER_TONGUE * 4];
        for (int t = 0; t < live.size(); t++) {
            RefAura.Tongue tg = live.get(t);
            double[] sp = tg.spine();
            int o = t * VEC4_PER_TONGUE * 4;
            for (int i = 0; i < sp.length; i++) {
                out[o + i] = (float) sp[i];
            }
            out[o + 14] = tg.w0();
            out[o + 15] = (float) tg.g();
            out[o + 16] = (float) tg.life();
            out[o + 17] = (float) (tg.k() * 0.71);
            out[o + 18] = (float) bound(sp, tg.w0());
        }
        return out;
    }

    /**
     * The billboard half size {bx, by} everything of a body's passes lies in: the mist's ellipse at its widest and every
     * live tongue within its {@link #bound} (from the packed tongues).
     */
    public static double[] half(float[] packed, double mistRx, double mistRy) {
        double bx = mistRx * MIST_REACH;
        double by = mistRy * MIST_REACH;
        for (int o = 0; o < packed.length; o += VEC4_PER_TONGUE * 4) {
            bx = Math.max(bx, Math.max(Math.abs(packed[o]), Math.abs(packed[o + TIP])) + packed[o + 18]);
            by = Math.max(by, Math.max(Math.abs(packed[o + 1]), Math.abs(packed[o + TIP + 1])) + packed[o + 18]);
        }
        return new double[] {bx, by};
    }

    /** One body (the offline harness calls this directly with its own frame). */
    public static void emit(RealFxFrame f, RefAuraFx.Body b, double now) {
        emit(f, b, now, false);
    }

    /** {@code claimed}: mist and tongues are drawn by {@link AuraFlames}, for something else lets them stand or flare up. */
    private static void emit(RealFxFrame f, RefAuraFx.Body b, double now, boolean claimed) {
        Vector3f r = f.view().right();
        Vector3f u = f.view().up();
        Vector3f fw = f.view().fwd();
        Vec3 c = b.centre();
        float k = (float) b.strength();
        Vec3 plane = c.add(fw.x() * RefAura.BEHIND, fw.y() * RefAura.BEHIND, fw.z() * RefAura.BEHIND);
        float[] packed = pack(RefAura.tongues(b.seed(), now, b.h(), b.w(), b.armament()));
        int count = packed.length / (VEC4_PER_TONGUE * 4);
        float mistRx = (float) (0.5 * b.w() + RefAura.MIST_OUT_X + (b.armament() ? RefAura.ARMAMENT_OUT : 0.0));
        float mistRy = (float) (0.5 * b.h() + RefAura.MIST_OUT_Y + (b.armament() ? RefAura.ARMAMENT_OUT : 0.0));
        double[] hb = half(packed, mistRx, mistRy);
        double ex = Math.abs(r.x()) * hb[0] + Math.abs(u.x()) * hb[1];
        double ey = Math.abs(r.y()) * hb[0] + Math.abs(u.y()) * hb[1];
        double ez = Math.abs(r.z()) * hb[0] + Math.abs(u.z()) * hb[1];
        AABB box = new AABB(plane.x - ex, plane.y - ey, plane.z - ez, plane.x + ex, plane.y + ey, plane.z + ez);
        for (int mode = 0; mode < 2 && !claimed; mode++) {
            int m = mode;
            f.pass(mode == 0 ? RealFxBatch.Layer.VOLUME : RealFxBatch.Layer.EMISSION, PROGRAM, box, p -> {
                p.setInt("Mode", m);
                p.set("PlaneO", f.rx(plane.x), f.ry(plane.y), f.rz(plane.z));
                p.set("MistR", mistRx, mistRy);
                p.set("MistPhase", mistPhase(b.seed(), now));
                p.set("Seed13", (float) (Math.floorMod(b.seed(), 997L) * 0.13));
                p.set("Clock", clock(now));
                p.set("K", k);
                p.setInt("Count", count);
                p.setVec4Array("Tongue", packed, count * VEC4_PER_TONGUE);
                p.set("DeepVeil", DEEP_VEIL[0], DEEP_VEIL[1], DEEP_VEIL[2]);
                p.set("MidVeil", MID_VEIL[0], MID_VEIL[1], MID_VEIL[2]);
                p.set("Ink", INK[0], INK[1], INK[2]);
                p.set("MidGlow", MID_GLOW[0], MID_GLOW[1], MID_GLOW[2]);
                p.set("LiteGlow", LITE_GLOW[0], LITE_GLOW[1], LITE_GLOW[2]);
            });
        }
        for (RefAura.Shard sh : RefAura.shards(b.seed(), now, b.h(), b.w(), b.armament())) {
            float fade = k * (float) sh.fade();
            Vec3 p = at(c, r, u, fw, sh.x(), sh.y(), sh.depth());
            f.flake(p, (float) (0.06 + 0.02 * sh.shape()), INK, 0.95F * fade, (float) (sh.rot() * 0.7 + sh.age() * 0.2), 0.05F,
                    true);
            if (sh.hi()) {
                f.glow(p, 0.025F, LITE_GLOW, 2.5F * fade);
            }
        }
        for (RefAura.Glint g : RefAura.glints(b.seed(), now, b.h(), b.w())) {
            Vec3 p = at(c, r, u, fw, g.x(), g.y(), RefAura.GLINT_DEPTH);
            float tw = new float[] {1.0F, 1.0F, 0.8F, 0.4F}[Math.min(3, (int) g.age())] * k;
            f.glow(p, 0.03F, WHITE, 9.0F * tw);
            f.glow(p, 0.18F, GLINT, 0.7F * tw);
            float arm = 0.05F + 0.05F * g.arm();
            float[] core = {(GLINT[0] * 0.6F + 0.4F) * 3.0F * tw, (GLINT[1] * 0.6F + 0.4F) * 3.0F * tw,
                    (GLINT[2] * 0.6F + 0.4F) * 3.0F * tw};
            for (Vector3f ax : new Vector3f[] {r, u}) {
                Vec3 a = p.subtract(ax.x() * arm, ax.y() * arm, ax.z() * arm);
                Vec3 e = p.add(ax.x() * arm, ax.y() * arm, ax.z() * arm);
                f.batch().lineCore(f.rx(a.x), f.ry(a.y), f.rz(a.z), 0.0F, f.rx(p.x), f.ry(p.y), f.rz(p.z), 1.0F, core[0], core[1],
                        core[2], 0.005F);
                f.batch().lineCore(f.rx(p.x), f.ry(p.y), f.rz(p.z), 1.0F, f.rx(e.x), f.ry(e.y), f.rz(e.z), 0.0F, core[0], core[1],
                        core[2], 0.005F);
            }
        }
        if (b.casting()) {
            emitBolts(f, b);
        }
    }

    static void emitBolts(RealFxFrame f, RefAuraFx.Body b) {
        List<Vec3> origins = RefAuraFx.castOrigins(b);
        List<List<Vec3>> bolts = RefAura.burstBolts(b.seed(), b.castTick(), origins);
        if (bolts.isEmpty()) {
            return;
        }
        for (List<Vec3> pts : bolts) {
            int n = pts.size();
            float[] inten = new float[n];
            for (int i = 0; i < n; i++) {
                inten[i] = 1.0F - 0.5F * i / (n - 1);
            }
            f.path(pts, inten, scale(BURST_CORE, 9.0F), 0.012F, BURST_GLOW, 0.07F, BURST_OUTER, 0.25F, 1);
        }
        float e = new float[] {1.0F, 0.7F, 0.45F}[Math.min(2, (int) (b.castTick() - RefAura.BURST_FROM))];
        f.light(origins.get(2), BURST_GLOW, 2.2F * e, 1.4F, 8.0F);
        for (Vec3 o : origins.subList(0, 2)) {
            f.glow(o, 0.06F, BURST_CORE, 10.0F * e);
            f.glow(o, 0.35F, BURST_GLOW, 1.0F * e);
        }
    }

    static Vec3 at(Vec3 c, Vector3f r, Vector3f u, Vector3f f, double x, double y, double depth) {
        return c.add(r.x() * x + u.x() * y + f.x() * depth, r.y() * x + u.y() * y + f.y() * depth,
                r.z() * x + u.z() * y + f.z() * depth);
    }

    static float[] scale(float[] c, float k) {
        return new float[] {c[0] * k, c[1] * k, c[2] * k};
    }
}
