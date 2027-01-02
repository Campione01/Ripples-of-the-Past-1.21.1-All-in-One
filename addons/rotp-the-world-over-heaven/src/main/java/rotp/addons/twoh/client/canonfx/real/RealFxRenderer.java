package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * One frame of the realistic FX on the GPU (CANON-FX.md 12.3), over a finished frame (the vanilla one, or a shader
 * pack's final image) whose depth copies are made: the frame's copy inside the effects' rectangle; the lines of light,
 * the glows, the surface light, the volume layer (smoke sprites and the effects' volume passes, far to near), the
 * distortion; the bloom; the pack's depth of field (its focus and the effects' distances); the composite. The GL state is
 * saved before and put back after. Pure GL: the offline harness runs this same code.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxRenderer {
    /** Texture units 0 and 12-15 hold the shared samplers; a pass's own samplers use 1-11. */
    public static final int UNIT_DEPTH = 0;
    public static final int UNIT_DEPTH_B = 12;
    public static final int UNIT_NOISE = 13;
    public static final int UNIT_BLACKBODY = 14;
    public static final int UNIT_PUFFS = 15;
    /** The frame's copy, for an effect's own pass that asks for it (never one of the FRAME layer: the copy comes after it). */
    public static final int UNIT_FRAME_COPY = 11;
    /** Distortion reaches past the effects by at most this many pixels at 2400 high. */
    public static final int DISTORT_MARGIN = 64;

    /** The pack's depth of field as the composite takes it (BlackHoleDof): kind 0 off; a, b, c its parameters. */
    public record Dof(int kind, float a, float b, float c, float blend, float fixedFocus) {
        public static final Dof OFF = new Dof(0, 0, 0, 0, 1, 0);
    }

    /** What the frame gives: its colour texture and framebuffer, the depth of field, the lights the budget allows. */
    public record Inputs(int frameTexture, int frameFbo, Dof dof, int lightCap) {}

    /** A probe between the pass's steps, for the offline timing tool (RealFxPreview --profile); null in the game. */
    public interface Probe {
        void at(String step);
    }

    @Nullable public static Probe probe;
    /** The budget timing this pass (the game's frame sets it around the pass): the volume layer gets its own timestamps. */
    @Nullable public static RealFxBudget timing;
    private static int emptyVao;

    private RealFxRenderer() {}

    /**
     * The part of the frame the batch touches (with its light's bloom and the distortion's margins), or null when
     * nothing of it is in view: then nothing at all is run for the frame (no target, depth copy, frame copy, bloom or
     * composite).
     */
    @Nullable
    public static int[] rect(RealFxView v, RealFxBatch batch) {
        float[] box = batch.box();
        if (box == null) {
            return null;
        }
        boolean emits = !batch.lines.isEmpty() || !batch.glows.isEmpty() || !batch.surfaceDecals.isEmpty()
                || batch.lightCount > 0 || has(batch, RealFxBatch.Layer.EMISSION) || has(batch, RealFxBatch.Layer.SURFACE);
        float margin = (emits ? RealFxBloom.MARGIN * v.height() : 0.0F) + DISTORT_MARGIN * v.height() / 2400.0F;
        return clip(box, margin, v.width(), v.height());
    }

    /** Draws the batch into the frame, the GL state saved before and put back after; false when there was nothing in view. */
    public static boolean render(RealFxView v, RealFxBatch batch, RealFxTargets t, Inputs in, long nowNanos) {
        RealFxGl.Saved saved = new RealFxGl.Saved();
        try {
            return renderUnsaved(v, batch, t, in, nowNanos);
        } finally {
            saved.close();
        }
    }

    /** {@link #render} for a step that has saved the GL state itself and puts it back afterwards. */
    static boolean renderUnsaved(RealFxView v, RealFxBatch batch, RealFxTargets t, Inputs in, long nowNanos) {
        int[] rect = rect(v, batch);
        if (rect == null) {
            return false;
        }
        boolean volumes = !batch.smoke.isEmpty() || !batch.distortions.isEmpty() || !batch.scorches.isEmpty()
                || has(batch, RealFxBatch.Layer.VOLUME) || has(batch, RealFxBatch.Layer.DISTORT);
        boolean light = !batch.glows.isEmpty() || has(batch, RealFxBatch.Layer.EMISSION);
        boolean lineLayer = !batch.lines.isEmpty();
        boolean surface = !batch.surfaceDecals.isEmpty() || has(batch, RealFxBatch.Layer.SURFACE);
        boolean bloom = light || lineLayer || surface;
        boolean dof = in.dof().kind() != 0;
        RealFxGl.plain();
        RealFxTables.upload();
        if (emptyVao == 0) {
            emptyVao = glGenVertexArrays();
        }
        t.need(RealFxTargets.Group.COPY, nowNanos);
        if (light) t.need(RealFxTargets.Group.EMIT, nowNanos);
        if (lineLayer) t.need(RealFxTargets.Group.LINES, nowNanos);
        if (surface) t.need(RealFxTargets.Group.SURFACE, nowNanos);
        if (volumes) t.need(RealFxTargets.Group.VOLUME, nowNanos);
        if (bloom) t.need(RealFxTargets.Group.BLOOM, nowNanos);
        if (dof) t.need(RealFxTargets.Group.DOF, nowNanos);
        t.need(RealFxTargets.Group.DEPTH, nowNanos);

        mark("start");
        frameLayer(v, batch, in);
        copyFrame(v, t, in, rect);
        clear(t, light, lineLayer, surface, volumes, dof);
        mark("copy");
        if (lineLayer) lines(v, t, batch);
        mark("lines");
        if (light) glows(v, t, batch);
        mark("glows");
        if (surface) surfaceLight(v, t, batch);
        mark("surface");
        if (volumes) {
            if (timing != null) timing.stepBegin();
            volumeLayer(v, t, batch);
            if (timing != null) timing.stepEnd();
        }
        mark("volume");
        if (bloom) {
            RealFxBloom.draw(v, t, light ? t.emit : t.black(), lineLayer ? t.lines : t.black(),
                    surface ? t.surface : t.black(), rect);
        }
        mark("bloom");
        if (dof) depthOfField(v, t, batch, in);
        mark("dof");
        int[] order = batch.lightOrder(Math.min(in.lightCap(), RealFxComposite.MAX_LIGHTS));
        int flags = (volumes ? RealFxComposite.HAS_DISTORT | RealFxComposite.HAS_VOLUME : 0)
                | (surface ? RealFxComposite.HAS_SURFACE : 0) | (lineLayer ? RealFxComposite.HAS_LINES : 0)
                | (light ? RealFxComposite.HAS_EMIT : 0) | (bloom ? RealFxComposite.HAS_BLOOM : 0)
                | (order.length > 0 ? RealFxComposite.HAS_LIGHTS : 0);
        glBindVertexArray(emptyVao);
        RealFxComposite.draw(v, t, batch, in, flags, rect, order);
        mark("composite");
        return true;
    }

    /** A probe point (nothing in the game, where the probe is null). */
    public static void mark(String step) {
        if (probe != null) {
            probe.at(step);
        }
    }

    private static boolean has(RealFxBatch batch, RealFxBatch.Layer layer) {
        for (RealFxBatch.Pass p : batch.passes) {
            if (p.layer() == layer) return true;
        }
        return false;
    }

    /** The rectangle (x, y, w, h) of the box with a margin, inside the frame; null when empty. */
    @Nullable
    static int[] clip(float[] box, float margin, int w, int h) {
        int x0 = Math.max(0, (int) Math.floor(box[0] - margin));
        int y0 = Math.max(0, (int) Math.floor(box[1] - margin));
        int x1 = Math.min(w, (int) Math.ceil(box[2] + margin));
        int y1 = Math.min(h, (int) Math.ceil(box[3] + margin));
        return x1 <= x0 || y1 <= y0 ? null : new int[] {x0, y0, x1 - x0, y1 - y0};
    }

    /** Sets the shared uniforms and samplers (realfx_common, realfx_noise, realfx_light) for a pass into a target. */
    public static void common(RealFxProgram p, RealFxView v, int targetW, int targetH) {
        p.set("FullSize", v.width(), v.height());
        p.set("TargetSize", targetW, targetH);
        p.set("InvViewProj", v.invViewProj());
        p.set("ViewProj", v.viewProj());
        p.set("CamPos", (float) v.camX(), (float) v.camY(), (float) v.camZ());
        p.set("Fwd", v.fwd().x, v.fwd().y, v.fwd().z);
        p.set("CamRight", v.right().x, v.right().y, v.right().z);
        p.set("CamUp", v.up().x, v.up().y, v.up().z);
        p.set("DepthScale", v.depthScaleX(), v.depthScaleY());
        p.set("PixelAngle", v.pixelAngle());
        p.set("Time", v.time());
        p.set("SunDir", v.sunDir().x, v.sunDir().y, v.sunDir().z);
        p.set("SunColor", v.sunColor().x, v.sunColor().y, v.sunColor().z);
        p.set("Ambient", v.ambient().x, v.ambient().y, v.ambient().z);
        // the depth copies as the targets hold them now (0 once let go): a copy kept from an earlier step may be
        // a deleted name by the time a pass outside the step binds it
        RealFxTargets t = RealFx.targets();
        if (p.location("DepthA") >= 0) p.sampler("DepthA", UNIT_DEPTH, GL_TEXTURE_2D, t.depthA);
        if (p.location("DepthB") >= 0) p.sampler("DepthB", UNIT_DEPTH_B, GL_TEXTURE_2D, t.depthB);
        if (p.location("Noise") >= 0) p.sampler("Noise", UNIT_NOISE, GL_TEXTURE_3D, RealFxTables.noiseTexture());
        if (p.location("Blackbody") >= 0) {
            p.sampler("Blackbody", UNIT_BLACKBODY, GL_TEXTURE_2D, RealFxTables.blackbodyTexture());
        }
        if (p.location("PuffAtlas") >= 0) {
            p.sampler("PuffAtlas", UNIT_PUFFS, GL_TEXTURE_2D_ARRAY, RealFxTables.puffTexture());
        }
        if (p.location("FrameCopy") >= 0) p.sampler("FrameCopy", UNIT_FRAME_COPY, GL_TEXTURE_2D, t.copy);
    }

    /** One screen-covering triangle (the empty vertex array must be bound). */
    public static void fullscreen() {
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    private static void copyFrame(RealFxView v, RealFxTargets t, Inputs in, int[] rect) {
        RealFxProgram p = RealFxShaders.require(RealFxShaders.COPY);
        p.use();
        common(p, v, v.width(), v.height());
        p.setInt("Mode", 0);
        p.sampler("Src", 1, GL_TEXTURE_2D, in.frameTexture());
        p.sampler("DepthB", 2, GL_TEXTURE_2D, t.depthB);
        glBindFramebuffer(GL_FRAMEBUFFER, t.copyFbo);
        glViewport(0, 0, v.width(), v.height());
        RealFxGl.blend(RealFxGl.Blend.NONE);
        RealFxGl.scissor(rect);
        glBindVertexArray(emptyVao);
        fullscreen();
        RealFxGl.scissor(null);
    }

    private static void clear(RealFxTargets t, boolean light, boolean lineLayer, boolean surface, boolean volumes,
                              boolean dof) {
        float[] zero = {0, 0, 0, 0};
        if (light) clearTarget(t.emitFbo, 0, zero);
        if (lineLayer) {
            clearTarget(t.linesFbo, 0, zero);
            clearTarget(t.linesFbo, 1, zero);
        }
        if (surface) clearTarget(t.surfaceFbo, 0, zero);
        if (volumes) {
            clearTarget(t.distortVolumeFbo, 0, zero);
            clearTarget(t.distortVolumeFbo, 1, zero);
        }
        if (dof) clearTarget(t.dofMapFbo, 0, new float[] {1.0E4F, 0, 0, 0});
    }

    private static void clearTarget(int fbo, int buffer, float[] value) {
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glClearBufferfv(GL_COLOR, buffer, value);
    }

    private static void lines(RealFxView v, RealFxTargets t, RealFxBatch batch) {
        RealFxProgram p = RealFxShaders.require(RealFxShaders.RIBBON);
        p.use();
        common(p, v, v.width(), v.height());
        glBindFramebuffer(GL_FRAMEBUFFER, t.linesFbo);
        glViewport(0, 0, v.width(), v.height());
        RealFxGl.blend(RealFxGl.Blend.MAX);
        batch.lines.upload();
        batch.lines.draw(0, batch.lines.count());
    }

    private static void glows(RealFxView v, RealFxTargets t, RealFxBatch batch) {
        glBindFramebuffer(GL_FRAMEBUFFER, t.emitFbo);
        glViewport(0, 0, v.width(), v.height());
        RealFxGl.blend(RealFxGl.Blend.ADD);
        if (!batch.glows.isEmpty()) {
            RealFxProgram p = RealFxShaders.require(RealFxShaders.GLOW);
            p.use();
            common(p, v, v.width(), v.height());
            batch.glows.upload();
            batch.glows.draw(0, batch.glows.count());
        }
        passes(v, t, batch, RealFxBatch.Layer.EMISSION, t.emitFbo, v.width(), v.height(), RealFxGl.Blend.ADD);
    }

    private static void surfaceLight(RealFxView v, RealFxTargets t, RealFxBatch batch) {
        glBindFramebuffer(GL_FRAMEBUFFER, t.surfaceFbo);
        glViewport(0, 0, v.width(), v.height());
        RealFxGl.blend(RealFxGl.Blend.ADD);
        if (!batch.surfaceDecals.isEmpty()) {
            RealFxProgram p = RealFxShaders.require(RealFxShaders.DECAL_SURFACE);
            p.use();
            common(p, v, v.width(), v.height());
            batch.surfaceDecals.upload();
            batch.surfaceDecals.draw(0, batch.surfaceDecals.count());
        }
        passes(v, t, batch, RealFxBatch.Layer.SURFACE, t.surfaceFbo, v.width(), v.height(), RealFxGl.Blend.ADD);
    }

    /** Scorch, then smoke sprites and the effects' volume passes far to near, then distortion. */
    private static void volumeLayer(RealFxView v, RealFxTargets t, RealFxBatch batch) {
        int vw = t.volumeWidth();
        int vh = t.volumeHeight();
        if (!batch.scorches.isEmpty()) {
            RealFxProgram p = RealFxShaders.require(RealFxShaders.DECAL_SCORCH);
            p.use();
            common(p, v, vw, vh);
            glBindFramebuffer(GL_FRAMEBUFFER, t.distortVolumeFbo);
            glViewport(0, 0, vw, vh);
            RealFxGl.blend(RealFxGl.Blend.OVER);
            batch.scorches.upload();
            batch.scorches.draw(0, batch.scorches.count());
        }
        // far to near: the sprites sorted by view depth, the volume passes by their distance, merged
        int n = batch.smoke.count();
        if (n > 1) {
            Integer[] idx = new Integer[n];
            float[] depth = new float[n];
            for (int i = 0; i < n; i++) {
                idx[i] = i;
                float x = batch.smoke.get(i, 0);
                float y = batch.smoke.get(i, 1);
                float z = batch.smoke.get(i, 2);
                depth[i] = (float) Math.sqrt(x * x + y * y + z * z);
            }
            java.util.Arrays.sort(idx, (a, b) -> Float.compare(depth[b], depth[a]));
            int[] order = new int[n];
            for (int i = 0; i < n; i++) {
                order[i] = idx[i];
            }
            batch.smoke.reorder(order);
        }
        List<RealFxBatch.Pass> volumes = new ArrayList<>();
        for (RealFxBatch.Pass p : batch.passes) {
            if (p.layer() == RealFxBatch.Layer.VOLUME) volumes.add(p);
        }
        volumes.sort(Comparator.comparingDouble(RealFxBatch.Pass::distance).reversed());
        RealFxProgram smoke = RealFxShaders.require(RealFxShaders.SMOKE);
        if (n > 0) {
            batch.smoke.upload();
        }
        int drawn = 0;
        for (RealFxBatch.Pass pass : volumes) {
            int until = drawn;
            while (until < n && distanceOf(batch, until) > pass.distance()) {
                until++;
            }
            drawn = smokeRange(v, t, batch, smoke, drawn, until);
            pass(v, pass, t.volumeFbo, vw, vh, RealFxGl.Blend.OVER);
        }
        smokeRange(v, t, batch, smoke, drawn, n);
        if (!batch.distortions.isEmpty()) {
            RealFxProgram p = RealFxShaders.require(RealFxShaders.DISTORT);
            p.use();
            common(p, v, vw, vh);
            glBindFramebuffer(GL_FRAMEBUFFER, t.distortVolumeFbo);
            glViewport(0, 0, vw, vh);
            RealFxGl.blend(RealFxGl.Blend.OVER);
            RealFxGl.scissor(null);
            batch.distortions.upload();
            batch.distortions.draw(0, batch.distortions.count());
        }
        passes(v, t, batch, RealFxBatch.Layer.DISTORT, t.distortFbo, vw, vh, RealFxGl.Blend.ADD);
    }

    private static float distanceOf(RealFxBatch batch, int i) {
        float x = batch.smoke.get(i, 0);
        float y = batch.smoke.get(i, 1);
        float z = batch.smoke.get(i, 2);
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static int smokeRange(RealFxView v, RealFxTargets t, RealFxBatch batch, RealFxProgram smoke, int from, int to) {
        if (to <= from) {
            return from;
        }
        smoke.use();
        common(smoke, v, t.volumeWidth(), t.volumeHeight());
        glBindFramebuffer(GL_FRAMEBUFFER, t.volumeFbo);
        glViewport(0, 0, t.volumeWidth(), t.volumeHeight());
        RealFxGl.blend(RealFxGl.Blend.OVER);
        RealFxGl.scissor(null);
        batch.smoke.draw(from, to - from);
        return to;
    }

    /** The FRAME layer: straight into the frame, before its copy. */
    private static void frameLayer(RealFxView v, RealFxBatch batch, Inputs in) {
        for (RealFxBatch.Pass pass : batch.passes) {
            if (pass.layer() == RealFxBatch.Layer.FRAME) {
                pass(v, pass, in.frameFbo(), v.width(), v.height(), RealFxGl.Blend.MIX);
            }
        }
        RealFxGl.scissor(null);
    }

    private static void passes(RealFxView v, RealFxTargets t, RealFxBatch batch, RealFxBatch.Layer layer, int fbo, int w,
                               int h, RealFxGl.Blend blend) {
        for (RealFxBatch.Pass pass : batch.passes) {
            if (pass.layer() == layer) {
                pass(v, pass, fbo, w, h, blend);
            }
        }
        RealFxGl.scissor(null);
    }

    /** An effect's own pass: its program, the shared uniforms, its own, over its rectangle (in this target's texels). */
    private static void pass(RealFxView v, RealFxBatch.Pass pass, int fbo, int w, int h, RealFxGl.Blend blend) {
        RealFxProgram p = RealFxShaders.require(pass.program());
        p.use();
        common(p, v, w, h);
        pass.uniforms().accept(p);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(0, 0, w, h);
        RealFxGl.blend(pass.blend() != null ? pass.blend() : blend);
        if (pass.instances() != null) {
            RealFxGl.scissor(null);
            pass.instances().upload();
            pass.instances().draw(0, pass.instances().count());
            return;
        }
        int[] r = RealFxGl.scaled(new int[] {(int) Math.floor(pass.rect()[0]), (int) Math.floor(pass.rect()[1]),
                (int) Math.ceil(pass.rect()[2]), (int) Math.ceil(pass.rect()[3])}, v.width(), v.height(), w, h);
        if (r == null) {
            return;
        }
        RealFxGl.scissor(r);
        glBindVertexArray(emptyVao);
        fullscreen();
        RealFxGl.scissor(null);
    }

    /**
     * One pass straight over a finished frame, outside {@link #render}, for a step that has saved the GL state itself and puts
     * it back afterwards.
     */
    static void overUnsaved(RealFxView v, String program, Consumer<RealFxProgram> uniforms, int frameFbo, RealFxGl.Blend blend) {
        RealFxGl.plain();
        RealFxTables.upload();
        if (emptyVao == 0) {
            emptyVao = glGenVertexArrays();
        }
        RealFxProgram p = RealFxShaders.require(program);
        p.use();
        common(p, v, v.width(), v.height());
        uniforms.accept(p);
        glBindFramebuffer(GL_FRAMEBUFFER, frameFbo);
        glViewport(0, 0, v.width(), v.height());
        RealFxGl.blend(blend);
        glBindVertexArray(emptyVao);
        fullscreen();
    }

    /** The whole finished frame drawn anew by a program that reads its copy (FrameCopy), outside {@link #render}. */
    public static void redraw(RealFxView v, RealFxTargets t, String program, Consumer<RealFxProgram> uniforms, int frameTexture,
                              int frameFbo, long nowNanos) {
        RealFxGl.Saved saved = new RealFxGl.Saved();
        try {
            RealFxGl.plain();
            if (emptyVao == 0) {
                emptyVao = glGenVertexArrays();
            }
            t.need(RealFxTargets.Group.COPY, nowNanos);
            copyFrame(v, t, new Inputs(frameTexture, frameFbo, Dof.OFF, 0), new int[] {0, 0, v.width(), v.height()});
            overUnsaved(v, program, uniforms, frameFbo, RealFxGl.Blend.NONE);
        } finally {
            saved.close();
        }
    }

    /** The pack's focus (eased toward the centre's distance in depth copy B) and the effects' distances. */
    private static void depthOfField(RealFxView v, RealFxTargets t, RealFxBatch batch, Inputs in) {
        RealFxProgram copy = RealFxShaders.require(RealFxShaders.COPY);
        copy.use();
        common(copy, v, 1, 1);
        int from = t.focusIndex;
        int to = 1 - from;
        copy.setInt("Mode", 1).set("Blend", t.focusValid ? in.dof().blend() : 1.0F).set("FixedFocus", in.dof().fixedFocus());
        copy.sampler("Src", 1, GL_TEXTURE_2D, t.focus[from]);
        copy.sampler("DepthB", 2, GL_TEXTURE_2D, t.depthB);
        glBindFramebuffer(GL_FRAMEBUFFER, t.focusFbo[to]);
        glViewport(0, 0, 1, 1);
        RealFxGl.blend(RealFxGl.Blend.NONE);
        glBindVertexArray(emptyVao);
        fullscreen();
        t.focusIndex = to;
        t.focusValid = true;
        if (!batch.dofRects.isEmpty()) {
            RealFxProgram p = RealFxShaders.require(RealFxShaders.DOF_MAP);
            p.use();
            common(p, v, t.dofW, t.dofH);
            glBindFramebuffer(GL_FRAMEBUFFER, t.dofMapFbo);
            glViewport(0, 0, t.dofW, t.dofH);
            RealFxGl.blend(RealFxGl.Blend.MIN);
            batch.dofRects.upload();
            batch.dofRects.draw(0, batch.dofRects.count());
        }
    }

    public static void close() {
        if (emptyVao != 0) {
            glDeleteVertexArrays(emptyVao);
            emptyVao = 0;
        }
    }
}
