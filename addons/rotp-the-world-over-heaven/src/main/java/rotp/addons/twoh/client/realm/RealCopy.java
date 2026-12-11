package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;

/**
 * The realistic look of the reality copy (REALM-FX.md 11.4, phase B3): the rim's fragments as the same block models
 * in the world pass; through the shared pipeline the crumbling squares (lit flakes of their block's colour) with a light
 * purple dust, the front's ring as a line of light, the sparks rising off the front layer, and one surface pass for the
 * just-placed blocks' glow under the front and the faint curtain on the radius (realm_copy.fsh; the pipeline's bloom
 * softens both). What and where: HeavenCopy.frame(..., real = true). The cast's light under a shader pack is collected
 * here too (HeavenCastFx.collectReal), so the realistic item list stays as it is.
 */
@OnlyIn(Dist.CLIENT)
public final class RealCopy implements RealFxItem {
    public static final RealCopy INSTANCE = new RealCopy();
    static final String PROGRAM = "realm_copy";
    /** The band's tint (the prototype's LP 0.75 + RIM 0.25) and the curtain's (LP 0.8 + RIM 0.2), linear. */
    static final float[] BAND = linear(HeavenCopy.mix(HeavenCopy.LIGHT_PURPLE, 0.75, HeavenCopy.RIM_WHITE, 0.25));
    static final float[] CURTAIN = linear(HeavenCopy.mix(HeavenCopy.LIGHT_PURPLE, 0.8, HeavenCopy.RIM_WHITE, 0.2));

    private RealCopy() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.REALM_COPY;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return HeavenCopyFx.active() || HeavenCastFx.realActive(net.minecraft.client.Minecraft.getInstance().level);
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealFxShaders.Spec.fullscreen(PROGRAM, "realm_copy.fsh"));
    }

    @Override
    public void world(FxDraw.Ctx ctx, ClientLevel level, float now, float partial) {
        HeavenCopyFx.Live l = HeavenCopyFx.live(level, partial);
        if (l == null) return;
        HeavenCopyFx.fragments(ctx, level, l, HeavenCopy.frame(l.shape(), l.table(), l.arena(), l.front(), l.ticks(),
                l.sinceComplete(), true).stream().filter(p -> p.kind() == HeavenCopy.Kind.FRAGMENT).toList());
    }

    @Override
    public void collect(RealFxFrame f) {
        HeavenCastFx.collectReal(f);
        HeavenCopyFx.Live l = HeavenCopyFx.live(f.level(), f.partial());
        if (l == null) return;
        for (HeavenCopy.Prim p : HeavenCopy.frame(l.shape(), l.table(), l.arena(), l.front(), l.ticks(), l.sinceComplete(), true)) {
            switch (p.kind()) {
                case RIM_MOTE -> f.flake(p.at(), (float) (p.size() / 2), linear(HeavenCopyFx.blockColour(f.level(), l, p)),
                        (float) p.alpha(), 0.0F, 0.2F, true);
                case DUST -> f.flake(p.at(), (float) (p.size() / 2), linear(p.rgb()), (float) p.alpha(), 0.0F, 0.8F, true);
                case SPARK -> f.glow(p.at(), (float) p.size(), linear(p.rgb()), (float) (1.6 * p.alpha()));
                case RING -> ring(f, l, p);
                case BAND -> surface(f, l, p);
                default -> { }
            }
        }
    }

    /** The front's ring: a closed line of light on the copy radius (a thin core and a soft glow). */
    static void ring(RealFxFrame f, HeavenCopyFx.Live l, HeavenCopy.Prim p) {
        int n = Math.max(48, p.points() / 6);
        double cx = l.arena().x + 0.5, cz = l.arena().z + 0.5;
        List<Vec3> pts = new ArrayList<>(n + 1);
        float[] inten = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            double a = 2 * Math.PI * i / n;
            pts.add(new Vec3(cx + p.radius() * Math.cos(a), p.y(), cz + p.radius() * Math.sin(a)));
            inten[i] = (float) (1.4 * p.alpha());
        }
        float[] rgb = linear(p.rgb());
        f.path(pts, inten, rgb, 0.04F, scale(rgb, 0.5F), 0.3F, null, 0.0F, 4);
    }

    /** The band and the curtain: one surface pass over the copy's cylinder up to the front. */
    static void surface(RealFxFrame f, HeavenCopyFx.Live l, HeavenCopy.Prim p) {
        double cx = l.arena().x + 0.5, cz = l.arena().z + 0.5, ground = l.arena().y;
        double r = p.radius() + 1.0;
        AABB box = new AABB(cx - r, ground - 2.0, cz - r, cx + r, p.y() + 0.5, cz + r);
        float[] centre = {f.rx(cx), f.ry(ground), f.rz(cz)};
        float front = (float) (p.y() - ground);
        f.pass(RealFxBatch.Layer.SURFACE, PROGRAM, box, prog -> {
            prog.set("Centre", centre[0], centre[1], centre[2]);
            prog.set("Radius", (float) p.radius());
            prog.set("Front", front);
            prog.set("Fade", (float) p.alpha());
            prog.set("Band", BAND[0], BAND[1], BAND[2]);
            prog.set("Curtain", CURTAIN[0], CURTAIN[1], CURTAIN[2]);
        });
    }

    static float[] scale(float[] c, float k) {
        return new float[] {c[0] * k, c[1] * k, c[2] * k};
    }

    /** sRGB hex to linear, x^2.2 (the prototype's hexlin). */
    static float[] linear(int rgb) {
        return new float[] {(float) Math.pow(((rgb >> 16) & 255) / 255.0, 2.2), (float) Math.pow(((rgb >> 8) & 255) / 255.0, 2.2),
                (float) Math.pow((rgb & 255) / 255.0, 2.2)};
    }
}
