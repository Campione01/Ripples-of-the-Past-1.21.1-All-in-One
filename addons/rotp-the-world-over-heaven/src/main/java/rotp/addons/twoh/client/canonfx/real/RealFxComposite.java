package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The composite into the frame (CANON-FX.md 12.3; composite.fsh): every layer a frame used, the point lights, the pack's
 * depth of field when it is on; inside the effects' rectangle, the frame's alpha left alone.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxComposite {
    public static final int HAS_DISTORT = 1;
    public static final int HAS_SURFACE = 2;
    public static final int HAS_VOLUME = 4;
    public static final int HAS_LINES = 8;
    public static final int HAS_EMIT = 16;
    public static final int HAS_BLOOM = 32;
    public static final int HAS_LIGHTS = 64;
    public static final int MAX_LIGHTS = 16;

    private RealFxComposite() {}

    static void draw(RealFxView v, RealFxTargets t, RealFxBatch batch, RealFxRenderer.Inputs in, int has, int[] rect,
                     int[] lightOrder) {
        RealFxProgram p = RealFxShaders.require(RealFxShaders.COMPOSITE);
        p.use();
        RealFxRenderer.common(p, v, v.width(), v.height());
        int black = t.black();
        p.sampler("Scene", 1, GL_TEXTURE_2D, t.copy);
        p.sampler("DepthB", 2, GL_TEXTURE_2D, t.depthB);
        p.sampler("Distort", 3, GL_TEXTURE_2D, (has & HAS_DISTORT) != 0 ? t.distort : black);
        p.sampler("Surface", 4, GL_TEXTURE_2D, (has & HAS_SURFACE) != 0 ? t.surface : black);
        p.sampler("Volume", 5, GL_TEXTURE_2D, (has & HAS_VOLUME) != 0 ? t.volume : black);
        p.sampler("Emit", 6, GL_TEXTURE_2D, (has & HAS_EMIT) != 0 ? t.emit : black);
        p.sampler("Lines", 7, GL_TEXTURE_2D, (has & HAS_LINES) != 0 ? t.lines : black);
        p.sampler("Tint", 8, GL_TEXTURE_2D, (has & HAS_LINES) != 0 ? t.tint : black);
        boolean bloom = (has & HAS_BLOOM) != 0;
        p.sampler("Bloom0", 9, GL_TEXTURE_2D, bloom ? t.bloomTex[2] : black);
        p.sampler("Bloom1", 10, GL_TEXTURE_2D, bloom ? t.bloomTex[5] : black);
        p.sampler("Bloom2", 11, GL_TEXTURE_2D, bloom ? t.bloomTex[8] : black);
        boolean dof = in.dof().kind() != 0 && t.has(RealFxTargets.Group.DOF);
        p.sampler("Focus", 12, GL_TEXTURE_2D, dof ? t.focus[t.focusIndex] : black);
        p.sampler("EffectDistance", 13, GL_TEXTURE_2D, dof ? t.dofMap : black);
        p.set("BloomWeights", RealFxBloom.WEIGHT[0], RealFxBloom.WEIGHT[1], RealFxBloom.WEIGHT[2]);
        p.set("VolumeSize", t.volumeWidth(), t.volumeHeight());
        p.setInt("Has", has);
        p.setInt("DofKind", dof ? in.dof().kind() : 0);
        p.set("DofParams", in.dof().a(), in.dof().b(), in.dof().c(), 0.0F);
        float[] pos = new float[MAX_LIGHTS * 4];
        float[] col = new float[MAX_LIGHTS * 4];
        for (int i = 0; i < lightOrder.length; i++) {
            int o = lightOrder[i] * RealFxBatch.LIGHT_FLOATS;
            System.arraycopy(batch.lights, o, pos, i * 4, 4);
            System.arraycopy(batch.lights, o + 4, col, i * 4, 4);
        }
        p.setVec4Array("LightPos", pos, Math.max(1, lightOrder.length));
        p.setVec4Array("LightCol", col, Math.max(1, lightOrder.length));
        p.setInt("Lights", lightOrder.length);
        glBindFramebuffer(GL_FRAMEBUFFER, in.frameFbo());
        glViewport(0, 0, v.width(), v.height());
        RealFxGl.blend(RealFxGl.Blend.NONE);
        RealFxGl.scissor(rect);
        glColorMask(true, true, true, false);
        RealFxRenderer.fullscreen();
        glColorMask(true, true, true, true);
    }
}
