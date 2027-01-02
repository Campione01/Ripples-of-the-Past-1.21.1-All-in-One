package rotp.addons.twoh.client.canonfx.overwrite.real;

import java.util.List;
import java.util.function.Consumer;

import org.lwjgl.opengl.GL11C;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealBlockChange.Change;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.real.RealFxView;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealRefAura;

/**
 * The programs of what is written: the flame of the Stand's aura, its black foot on body and ground or the front that runs
 * over a block, the light of the flame on the hand of whoever is written on, and how one's own view bends.
 */
@OnlyIn(Dist.CLIENT)
final class OverwritePasses {
    static final String DARK = "ow_dark";
    static final String FLAME = "ow_flame";
    static final String HAND = "ow_hand";
    static final String BEND = "ow_bend";
    static final List<RealFxShaders.Spec> PROGRAMS = List.of(RealFxShaders.Spec.fullscreen(DARK, "ow_dark.fsh"),
            RealFxShaders.Spec.fullscreen(FLAME, "ow_flame.fsh"), RealFxShaders.Spec.fullscreen(HAND, "ow_hand.fsh"),
            RealFxShaders.Spec.fullscreen(BEND, "ow_bend.fsh"));

    /** How far the shader looks for surfaces: in reaches of a body, in blocks round a block. */
    private static final float DARK_REACHES = 1.15F;
    private static final float DARK_REACHES_OWN = 5.0F;
    private static final float DARK_BLOCK = 0.45F;
    /** The twist of one's own view, in ticks: when it is strongest, in the second of them, and when it is over. */
    private static final float BEND_STRONGEST = 1.5F;
    static final float BEND_TICKS = 5.0F;
    /** A box round the eye: every ray of the picture goes through it. */
    private static final float OWN_VIEW_BOX = 2.0F;
    /** Pixels round the tongues in one's own view, for what the shader's numbers are rounded to. */
    private static final float OWN_VIEW_EDGE_PX = 2.0F;
    /** A pale flame: from which paleness on its glow and its veil are of its light, and how much of it each has. */
    private static final float PALE_ALTOGETHER = 0.2F;
    private static final float PALE_GLOW = 0.6F;
    private static final float PALE_VEIL = 0.12F;
    /** A pass's own samplers have units 1 to 11, the last of them the frame's copy. */
    private static final int UNIT_SHADOW = 10;

    private OverwritePasses() {}

    /** The foot of the flame on a body and the ground round it. {@code pack}: a shader pack has drawn the frame. */
    static void foot(RealFxBatch batch, WrittenBody body, GroundShadow shadow, boolean ownEyes, boolean pack) {
        RealFxView v = batch.view();
        float x = (float) (body.x() - v.camX());
        float y = (float) (body.y() - v.camY());
        float z = (float) (body.z() - v.camZ());
        float reach = body.reach();
        float wide = (ownEyes ? DARK_REACHES_OWN : DARK_REACHES) * reach;
        float above = ownEyes ? reach : 0.0F;
        dark(batch, distance(x, y + 0.5F * body.height(), z), x - wide, y - 0.45F * reach - above, z - wide, x + wide,
                y + 1.2F * body.height() + above, z + wide, p -> p.setInt("OnBlock", 0).set("Base", x, y, z)
                        .set("Extent", body.width(), body.height(), body.width()).set("Reach", reach).set("Age", body.age())
                        .set("Seed", body.phase()).set("Strength", body.strength()).setInt("OwnEyes", ownEyes ? 1 : 0)
                        .setInt("Pack", pack ? 1 : 0).set("ShadowSize", shadow.radius()).set("ShadowWeight", shadow.weight())
                        .set("ShadowLight", shadow.light())
                        .sampler("ShadowShape", UNIT_SHADOW, GL11C.GL_TEXTURE_2D, shadow.texture()));
    }

    /** {@code from}: the point the block is seen from as it is written; the front comes on there and runs away from it. */
    static void front(RealFxBatch batch, Change change, double fromX, double fromY, double fromZ) {
        RealFxView v = batch.view();
        float x = (float) (change.x() - v.camX());
        float y = (float) (change.y() - v.camY());
        float z = (float) (change.z() - v.camZ());
        float sx = (float) change.sizeX();
        float sy = (float) change.sizeY();
        float sz = (float) change.sizeZ();
        BlockFront front = new BlockFront(change, fromX, fromY, fromZ);
        dark(batch, distance(x + 0.5F * sx, y + 0.5F * sy, z + 0.5F * sz), x - DARK_BLOCK, y - DARK_BLOCK, z - DARK_BLOCK,
                x + sx + DARK_BLOCK, y + sy + DARK_BLOCK, z + sz + DARK_BLOCK, p -> front.set(p.setInt("OnBlock", 1)
                        .set("Base", x, y, z).set("Extent", sx, sy, sz).set("Reach", 1.0F).set("Age", change.age())
                        .set("Seed", change.phase()).set("Strength", 1.0F).setInt("OwnEyes", 0).setInt("Pack", 0), change.age()));
    }

    /** Darkness into the frame before its copy is taken, then what violet light there is on it. */
    private static void dark(RealFxBatch batch, float distance, float x0, float y0, float z0, float x1, float y1, float z1,
                             Consumer<RealFxProgram> uniforms) {
        batch.pass(RealFxBatch.Layer.FRAME, RealFxGl.Blend.LIT, DARK, distance, x0, y0, z0, x1, y1, z1,
                hues(0.0F).andThen(uniforms).andThen(p -> p.setInt("Shade", 1)));
        batch.pass(RealFxBatch.Layer.SURFACE, DARK, distance, x0, y0, z0, x1, y1, z1,
                hues(0.0F).andThen(uniforms).andThen(p -> p.setInt("Shade", 0)));
    }

    /**
     * One flame, the aura that is there already in it: on the aura's plane behind the middle of a body that stands at these
     * feet, or in one's own view on the picture itself.
     */
    static void flame(RealFxBatch batch, AuraFlare flare, double feetX, double feetY, double feetZ, boolean ownEyes) {
        RealFxView v = batch.view();
        float x = (float) (feetX - v.camX());
        float y = (float) (feetY + RefAura.CENTRE * flare.height - v.camY());
        float z = (float) (feetZ - v.camZ());
        float px = x + flare.behind * v.fwd().x();
        float py = y + flare.behind * v.fwd().y();
        float pz = z + flare.behind * v.fwd().z();
        float[] packed = flare.packed();
        float[] box;
        if (ownEyes) {
            box = new float[] {-OWN_VIEW_BOX, -OWN_VIEW_BOX, -OWN_VIEW_BOX, OWN_VIEW_BOX, OWN_VIEW_BOX, OWN_VIEW_BOX};
        } else {
            double[] half = RealRefAura.half(packed, flare.mistX, flare.mistY);
            float ex = (float) (Math.abs(v.right().x()) * half[0] + Math.abs(v.up().x()) * half[1]);
            float ey = (float) (Math.abs(v.right().y()) * half[0] + Math.abs(v.up().y()) * half[1]);
            float ez = (float) (Math.abs(v.right().z()) * half[0] + Math.abs(v.up().z()) * half[1]);
            box = new float[] {px - ex, py - ey, pz - ez, px + ex, py + ey, pz + ez};
        }
        Consumer<RealFxProgram> uniforms = hues(flare.pale).andThen(p -> p.set("PlaneO", px, py, pz).set("Middle", x, y, z)
                .set("HalfWide", 0.5F * flare.width).set("Feet", (float) -RefAura.CENTRE * flare.height)
                .set("MistR", flare.mistX, flare.mistY).set("MistPhase", RealRefAura.mistPhase(flare.seed, flare.clock))
                .set("Seed13", (float) (Math.floorMod(flare.seed, 997L) * 0.13)).set("Clock", RealRefAura.clock(flare.clock))
                .set("K", flare.base).set("Breath", flare.breath).set("Breast", flare.breastY, flare.breastR, flare.breast)
                .setInt("OwnEyes", ownEyes ? 1 : 0).setInt("Count", flare.count())
                .setVec4Array("Tongue", packed, flare.count() * RealRefAura.VEC4_PER_TONGUE));
        float distance = distance(px, py, pz);
        Consumer<RealFxProgram> volume = uniforms.andThen(p -> p.setInt("Mode", 0));
        Consumer<RealFxProgram> light = uniforms.andThen(p -> p.setInt("Mode", 1));
        if (ownEyes) {
            float[] drawn = onPicture(packed, flare.count(), v.width(), v.height());
            batch.passWithin(RealFxBatch.Layer.VOLUME, FLAME, distance, box[0], box[1], box[2], box[3], box[4], box[5], drawn, volume);
            batch.passWithin(RealFxBatch.Layer.EMISSION, FLAME, distance, box[0], box[1], box[2], box[3], box[4], box[5], drawn, light);
        } else {
            batch.pass(RealFxBatch.Layer.VOLUME, FLAME, distance, box[0], box[1], box[2], box[3], box[4], box[5], volume);
            batch.pass(RealFxBatch.Layer.EMISSION, FLAME, distance, box[0], box[1], box[2], box[3], box[4], box[5], light);
        }
    }

    /**
     * Where the tongues of one's own view are on the picture, (x0, y0, x1, y1) in frame pixels: ow_flame.fsh draws nothing of
     * a tongue farther from its spine than its reach. No size where there is no tongue.
     */
    private static float[] onPicture(float[] packed, int count, int width, int height) {
        if (count == 0) {
            return new float[4];
        }
        float x0 = Float.MAX_VALUE;
        float y0 = Float.MAX_VALUE;
        float x1 = -Float.MAX_VALUE;
        float y1 = -Float.MAX_VALUE;
        for (int o = 0; o < count * AuraFlare.STRIDE; o += AuraFlare.STRIDE) {
            float reach = packed[o + 18];
            for (int i = o; i < o + 2 * RefAura.SPINE; i += 2) {
                x0 = Math.min(x0, packed[i] - reach);
                y0 = Math.min(y0, packed[i + 1] - reach);
                x1 = Math.max(x1, packed[i] + reach);
                y1 = Math.max(y1, packed[i + 1] + reach);
            }
        }
        // the flare's places are halves of the picture's height from its middle
        float half = 0.5F * height;
        return new float[] {0.5F * width + half * x0 - OWN_VIEW_EDGE_PX, half + half * y0 - OWN_VIEW_EDGE_PX,
                0.5F * width + half * x1 + OWN_VIEW_EDGE_PX, half + half * y1 + OWN_VIEW_EDGE_PX};
    }

    /** What {@link #BEND} needs: how much of it there is, from 0 to 1. */
    static Consumer<RealFxProgram> bend(float amount) {
        return p -> p.set("Amount", amount);
    }

    /** How much the viewer's picture is twisted {@code age} ticks after they overwrote themself: one push, then at rest. */
    static float push(float age) {
        if (age <= 0.0F || age >= BEND_TICKS) {
            return 0.0F;
        }
        return age < BEND_STRONGEST ? RealHealing.smooth(age / BEND_STRONGEST)
                : 1.0F - RealHealing.smooth((age - BEND_STRONGEST) / (BEND_TICKS - BEND_STRONGEST));
    }

    /** What {@link #HAND} needs for a write on a body whose own hand it is. */
    static Consumer<RealFxProgram> onHand(WrittenBody body) {
        return p -> p.set("Age", body.age()).set("Seed", body.phase()).set("Strength", body.strength());
    }

    /** The aura's own at 0; the paler, the more its glow and its veil are of one light. */
    private static Consumer<RealFxProgram> hues(float pale) {
        float[] lite = mix(RealRefAura.LITE_GLOW, WriteHues.PALE, 1.0F, pale);
        float one = RealHealing.smooth(pale / PALE_ALTOGETHER);
        float[] mid = mix(RealRefAura.MID_GLOW, lite, PALE_GLOW, one);
        float[] veil = mix(RealRefAura.MID_VEIL, lite, PALE_VEIL, one);
        return p -> {
            set(p, "MidGlow", mid);
            set(p, "LiteGlow", lite);
            set(p, "MidVeil", veil);
            set(p, "DeepVeil", RealRefAura.DEEP_VEIL);
            set(p, "Ink", RealRefAura.INK);
        };
    }

    /** {@code share} of the way from a colour to so much of another. */
    private static float[] mix(float[] from, float[] to, float much, float share) {
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            out[i] = from[i] + (much * to[i] - from[i]) * share;
        }
        return out;
    }

    private static void set(RealFxProgram p, String uniform, float[] c) {
        p.set(uniform, c[0], c[1], c[2]);
    }

    private static float distance(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
