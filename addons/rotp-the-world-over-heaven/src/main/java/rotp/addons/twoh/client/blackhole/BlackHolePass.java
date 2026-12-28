package rotp.addons.twoh.client.blackhole;

import rotp.addons.twoh.client.gl.GlUnpack;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.StandTranslucencyFramebuffer;

/**
 * The black hole's passes on the GPU (BLACKHOLE-FX.md 6.2, 6.3): depth copy A after the opaque scene, depth copy B with
 * translucent surfaces and the hand (before a pack's composites, or at the end of the vanilla frame), then after the
 * frame (the pack's final image, with the Stand's pending composite already in it): the frame's copy with mip levels,
 * the focus of the depth of field, the hole into an HDR layer, its bloom, and the composite into the frame, all cut to
 * the box the lenses touch. The order of those steps is BlackHoleSchedule's. The GL state each step finds is put
 * back. A failure is logged once and turns the passes off.
 */
@OnlyIn(Dist.CLIENT)
final class BlackHolePass {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int COLOR_LEVELS = 7;
    private static final float[] BLOOM_SIGMA = {0.004F, 0.013F, 0.04F};
    private static final float[] BLOOM_WEIGHT = {0.12F, 0.07F, 0.025F};
    private static final float BLOOM_MARGIN = 3.0F * 0.04F;
    private static final float NEAR = 0.05F;

    @Nullable private static ShaderInstance copyProgram;
    @Nullable private static ShaderInstance fxProgram;
    @Nullable private static ShaderInstance bloomProgram;
    @Nullable private static ShaderInstance compositeProgram;

    private static final class Target {
        int texture;
        int fbo;
        int width;
        int height;
    }

    private static final Target COLOR = new Target();
    private static final Target DEPTH_A = new Target();
    private static final Target DEPTH_B = new Target();
    private static final Target[] FOCUS = {new Target(), new Target()};
    private static final Target[] BLOOM = new Target[9];
    private static int layerFbo;
    private static int layerTexture;
    private static int emitTexture;
    private static int dataTexture;
    private static FloatBuffer dataUpload;
    private static final float[] DATA = new float[BlackHoleFrame.DATA_TEXELS * 4];
    private static int width;
    private static int height;
    private static int depthWidth;
    private static int depthHeight;
    private static int focusIndex;
    private static boolean focusValid;
    private static long lastFrameNanos;

    private static final BlackHoleFrame FRAME = new BlackHoleFrame();
    private static boolean depthA;
    private static boolean depthB;
    private static final float[] DEPTH_SCALE = {1.0F, 1.0F};
    private static float fogEnd = 1.0E4F;
    private static boolean failed;
    private static boolean standFailed;

    static {
        for (int i = 0; i < BLOOM.length; i++) {
            BLOOM[i] = new Target();
        }
    }

    private BlackHolePass() {}

    static void setCopy(ShaderInstance s) {
        copyProgram = s;
        failed = false;
    }

    static void setFx(ShaderInstance s) {
        fxProgram = s;
        failed = false;
    }

    static void setBloom(ShaderInstance s) {
        bloomProgram = s;
        failed = false;
    }

    static void setComposite(ShaderInstance s) {
        compositeProgram = s;
        failed = false;
    }

    private static boolean ready() {
        return !failed && copyProgram != null && fxProgram != null && bloomProgram != null && compositeProgram != null;
    }

    /**
     * The frame's start, outside any pass: the targets are made (or remade at a new size) here, under a full state save,
     * so the copies in the middle of the frame never create a GL object.
     */
    static void beginFrame() {
        depthA = false;
        depthB = false;
        if (ready() && BlackHoleState.any() && !sized()) {
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            guarded("the black hole's targets", () -> ensure(main.width, main.height));
        }
    }

    private static boolean sized() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        return COLOR.texture != 0 && main.width == width && main.height == height;
    }

    // ---- the steps ----

    /** AFTER_BLOCK_ENTITIES: the opaque scene's depth, while any hole or charge exists. */
    static void afterOpaque() {
        if (!ready() || !BlackHoleState.any()) {
            return;
        }
        fogEnd = RenderSystem.getShaderFogEnd();
        depthA = midFrameCopy("depth copy A", DEPTH_A);
    }

    /** The core's pre-composite hook under a shader pack: depth with translucent surfaces and the hand. */
    static void beforeComposites() {
        if (!ready() || !depthA) {
            return;
        }
        depthB = midFrameCopy("depth copy B", DEPTH_B);
    }

    /**
     * A copy inside the frame: raw GL only (BlackHoleDepthCopy), so the frame's state is not touched; skipped when the
     * targets are not made for this size yet (AFTER_LEVEL then copies it).
     */
    private static boolean midFrameCopy(String what, Target into) {
        RenderSystem.assertOnRenderThread();
        if (!sized()) {
            return false;
        }
        try {
            copyDepth(into, false);
            return true;
        } catch (RuntimeException | LinkageError failure) {
            failed = true;
            LOGGER.warn("Black hole: {} failed; the hole is not drawn from now on.", what, failure);
            return false;
        }
    }

    /** AFTER_LEVEL: everything else, over the finished frame, in the order BlackHoleSchedule plans. */
    static void afterLevel(ClientLevel level, Camera camera, Matrix4f view, Matrix4f projection, float partial) {
        if (!ready() || !BlackHoleState.any()) {
            return;
        }
        Vec3 cam = camera.getPosition();
        Minecraft mc = Minecraft.getInstance();
        int self = mc.player != null ? mc.player.getId() : Integer.MIN_VALUE;
        FRAME.collect(level, cam, partial, Math.max(fogEnd, 8.0F), self);
        boolean empty = FRAME.empty();
        boolean underPack = !empty && BlackHoleRoute.underPack();
        List<BlackHoleSchedule.Step> steps = BlackHoleSchedule.afterLevel(empty, sized(), depthA, depthB, underPack);
        if (steps.isEmpty()) {
            return;
        }
        guarded("the black hole pass", () -> {
            for (BlackHoleSchedule.Step step : steps) {
                switch (step) {
                    case COMPOSE_STAND -> composeStand();
                    case ENSURE_TARGETS -> {
                        RenderTarget main = mc.getMainRenderTarget();
                        ensure(main.width, main.height);
                        depthA = false;
                        depthB = false;
                    }
                    case COPY_DEPTH_A -> {
                        copyDepth(DEPTH_A, !underPack);
                        depthA = true;
                    }
                    case COPY_DEPTH_B -> {
                        copyDepth(DEPTH_B, !underPack);
                        depthB = true;
                    }
                    case DRAW -> draw(mc, camera, cam, view, projection, underPack);
                }
            }
        });
    }

    /**
     * Under a shader pack the core composites the Stand over the pack's final image only after the frame's AFTER_LEVEL
     * listeners (just before the hand), so a lens drawn here would lie under the Stand: this asks for it now. It does
     * nothing when no Stand is pending, and a failure here never turns the hole off.
     */
    private static void composeStand() {
        if (standFailed) {
            return;
        }
        try {
            ModShaders shaders = ModShaders.getInstance();
            StandTranslucencyFramebuffer stand = shaders == null ? null : shaders.standTranslucencyFramebuffer;
            if (stand != null) {
                stand.compositeIfPending();
            }
        } catch (RuntimeException | LinkageError failure) {
            standFailed = true;
            LOGGER.warn("Black hole: the Stand's composite before the pass failed; it is not asked for from now on.", failure);
        }
    }

    private static void guarded(String what, Runnable step) {
        RenderSystem.assertOnRenderThread();
        State saved = State.save();
        try {
            step.run();
        } catch (RuntimeException | LinkageError failure) {
            failed = true;
            LOGGER.warn("Black hole: {} failed; the hole is not drawn from now on.", what, failure);
        } finally {
            saved.restore();
        }
    }

    // ---- copies ----

    /** {@code finished}: the frame is, but for the hand, and no pack has drawn it ({@link BlackHoleDepthCopy#copyFinished}). */
    private static void copyDepth(Target into, boolean finished) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        int source = main.getDepthTextureId();
        int w = main.width;
        int h = main.height;
        if (source <= 0) {
            throw new IllegalStateException("no depth texture");
        }
        int[] scaled = CosmosRenderExtent.scaledOrNull(w, h);
        DEPTH_SCALE[0] = scaled == null ? 1.0F : scaled[0] / (float) w;
        DEPTH_SCALE[1] = scaled == null ? 1.0F : scaled[1] / (float) h;
        if (finished) {
            BlackHoleDepthCopy.copyFinished(main, into.fbo);
        } else {
            BlackHoleDepthCopy.copy(source, into.fbo, into.width, into.height);
        }
    }

    private static void copyColor() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        pass(copyProgram, COLOR.fbo, COLOR.width, COLOR.height, new int[] {main.getColorTextureId(), 0},
                s -> s.safeGetUniform("Mode").set(0));
        GlStateManager._bindTexture(COLOR.texture);
        GL30C.glGenerateMipmap(GL11C.GL_TEXTURE_2D);
    }

    // ---- the frame ----

    private static void draw(Minecraft mc, Camera camera, Vec3 cam, Matrix4f view, Matrix4f projection, boolean underPack) {
        RenderTarget main = mc.getMainRenderTarget();
        Matrix4f viewProj = new Matrix4f(projection).mul(view);
        int margin = (int) Math.ceil(BLOOM_MARGIN * height);
        int[] box = FRAME.box(cam, viewProj, width, height, margin);
        if (box == null) {
            return;
        }
        RenderSystem.disableScissor();
        GlStateManager._colorMask(true, true, true, true);
        copyColor();
        FRAME.pack(cam, DATA);
        uploadData();
        BlackHoleDof.Settings dof = BlackHoleDof.current(underPack);
        if (dof.kind() != BlackHoleDof.Kind.OFF) {
            focus(projection, dof);
        }
        Matrix4f invViewProj = new Matrix4f(viewProj).invert();
        Matrix4f invProj = new Matrix4f(projection).invert();
        Vector3f fwd = camera.getLookVector();
        float p11 = projection.m11();
        // the hole's layer and emission
        // the pass leaves the pixels no lens reaches untouched: both targets start empty (a fast clear)
        GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, layerFbo);
        GL30C.glClearBufferfv(GL11C.GL_COLOR, 0, new float[] {0.0F, 0.0F, 0.0F, 0.0F});
        GL30C.glClearBufferfv(GL11C.GL_COLOR, 1, new float[] {0.0F, 0.0F, 0.0F, 0.0F});
        RenderSystem.enableScissor(box[0], box[1], box[2] - box[0], box[3] - box[1]);
        pass(fxProgram, layerFbo, width, height, new int[] {COLOR.texture, DEPTH_A.texture, DEPTH_B.texture,
                BlackHoleTables.weak(), BlackHoleTables.blackbodyLut(), BlackHoleTables.noise(), dataTexture}, s -> {
                    s.safeGetUniform("InvViewProj").set(invViewProj);
                    s.safeGetUniform("ViewProj").set(viewProj);
                    s.safeGetUniform("InvProj").set(invProj);
                    s.safeGetUniform("Fwd").set(fwd.x(), fwd.y(), fwd.z());
                    s.safeGetUniform("OutSize").set((float) width, (float) height);
                    s.safeGetUniform("DepthScale").set(DEPTH_SCALE[0], DEPTH_SCALE[1]);
                    s.safeGetUniform("PixelAngle").set(2.0F / (p11 * height));
                    s.safeGetUniform("Slots").set(FRAME.count);
                    s.safeGetUniform("Aim").set((float) (FRAME.aimTarget.x - cam.x), (float) (FRAME.aimTarget.y - cam.y),
                            (float) (FRAME.aimTarget.z - cam.z), FRAME.aimActive ? 1.0F : 0.0F);
                    s.safeGetUniform("AimState").set(FRAME.aimClock, FRAME.aimClamped ? 1.0F : 0.0F, 0.0F, 0.0F);
                });
        RenderSystem.disableScissor();
        bloom();
        // into the frame
        GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, main.frameBufferId);
        RenderSystem.enableScissor(box[0], box[1], box[2] - box[0], box[3] - box[1]);
        GlStateManager._colorMask(true, true, true, false);
        float near = NEAR;
        pass(compositeProgram, main.frameBufferId, main.width, main.height, new int[] {layerTexture, emitTexture,
                BLOOM[2].texture, BLOOM[5].texture, BLOOM[8].texture, FOCUS[focusIndex].texture, COLOR.texture}, s -> {
                    s.safeGetUniform("OutSize").set((float) main.width, (float) main.height);
                    s.safeGetUniform("Bloom").set(BLOOM_WEIGHT[0], BLOOM_WEIGHT[1], BLOOM_WEIGHT[2], 0.0F);
                    s.safeGetUniform("Dof").set(dof.kind().ordinal());
                    if (dof.kind() == BlackHoleDof.Kind.ITRP) {
                        s.safeGetUniform("DofParams").set(dof.a(), dof.b(), dof.reference() ? p11 * p11 : p11, 0.0F);
                    } else if (dof.kind() == BlackHoleDof.Kind.MAKEUP) {
                        s.safeGetUniform("DofParams").set(dof.a(), near, BlackHoleDof.fovYInverse(p11), 0.0F);
                    }
                    s.safeGetUniform("HoleDistance").set((float) Math.min(FRAME.nearest, 1.0E4));
                });
        GlStateManager._colorMask(true, true, true, true);
        RenderSystem.disableScissor();
    }

    /** The pack's focus: the distance at the centre of the view, eased toward with the pack's half-life. */
    private static void focus(Matrix4f projection, BlackHoleDof.Settings dof) {
        long now = System.nanoTime();
        float seconds = lastFrameNanos == 0L ? 1.0F : Math.min((now - lastFrameNanos) / 1.0E9F, 1.0F);
        lastFrameNanos = now;
        int from = focusIndex;
        int to = 1 - focusIndex;
        Matrix4f invProj = new Matrix4f(projection).invert();
        float blend = focusValid ? BlackHoleDof.blend(dof, seconds) : 1.0F;
        pass(copyProgram, FOCUS[to].fbo, 1, 1, new int[] {DEPTH_B.texture, FOCUS[from].texture}, s -> {
            s.safeGetUniform("Mode").set(2);
            s.safeGetUniform("DepthScale").set(DEPTH_SCALE[0], DEPTH_SCALE[1]);
            s.safeGetUniform("InvProj").set(invProj);
            s.safeGetUniform("Blend").set(blend);
            s.safeGetUniform("FixedFocus").set(dof.fixedFocus());
        });
        focusIndex = to;
        focusValid = true;
    }

    private static void bloom() {
        // 1/4, 1/8, 1/16: down, then a Gaussian across and down each level
        int[] downFrom = {-1, 0, 3};
        for (int level = 0; level < 3; level++) {
            Target down = BLOOM[level * 3];
            Target across = BLOOM[level * 3 + 1];
            Target done = BLOOM[level * 3 + 2];
            int srcTex = level == 0 ? emitTexture : BLOOM[downFrom[level]].texture;
            float srcW = level == 0 ? width : BLOOM[downFrom[level]].width;
            float srcH = level == 0 ? height : BLOOM[downFrom[level]].height;
            float factor = level == 0 ? 4.0F : 2.0F;
            pass(bloomProgram, down.fbo, down.width, down.height, new int[] {srcTex}, s -> {
                s.safeGetUniform("Mode").set(0);
                s.safeGetUniform("Factor").set(factor);
                s.safeGetUniform("SrcTexel").set(1.0F / srcW, 1.0F / srcH);
            });
            // the prototype's Gaussians are 0.4, 1.3 and 4 % of the frame's height; here in this level's texels
            float sigma = BLOOM_SIGMA[level] * height / (4 << level);
            gaussian(down, across, 1.0F, 0.0F, sigma);
            gaussian(across, done, 0.0F, 1.0F, sigma);
        }
    }

    private static void gaussian(Target from, Target to, float dx, float dy, float sigma) {
        pass(bloomProgram, to.fbo, to.width, to.height, new int[] {from.texture}, s -> {
            s.safeGetUniform("Mode").set(1);
            s.safeGetUniform("SrcTexel").set(1.0F / from.width, 1.0F / from.height);
            s.safeGetUniform("Direction").set(dx, dy);
            s.safeGetUniform("Sigma").set(Math.max(sigma, 0.5F));
        });
    }

    /** One screen-covering triangle with {@code shader} into {@code fbo}. */
    private static void pass(ShaderInstance shader, int fbo, int w, int h, int[] textures, Consumer<ShaderInstance> uniforms) {
        GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, fbo);
        GlStateManager._viewport(0, 0, w, h);
        for (int i = 0; i < textures.length; i++) {
            RenderSystem.setShaderTexture(i, textures[i]);
        }
        uniforms.accept(shader);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> shader);
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        builder.addVertex(-1.0F, -1.0F, 0.0F);
        builder.addVertex(3.0F, -1.0F, 0.0F);
        builder.addVertex(-1.0F, 3.0F, 0.0F);
        BufferUploader.drawWithShader(builder.buildOrThrow());
    }

    private static void uploadData() {
        if (dataTexture == 0) {
            dataTexture = GlStateManager._genTexture();
            GlStateManager._bindTexture(dataTexture);
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL30C.GL_RGBA32F, BlackHoleFrame.DATA_TEXELS, 1, 0, GL11C.GL_RGBA,
                    GL11C.GL_FLOAT, (FloatBuffer) null);
            nearest();
            dataUpload = MemoryUtil.memAllocFloat(DATA.length);
        }
        dataUpload.clear();
        dataUpload.put(DATA).flip();
        GlStateManager._bindTexture(dataTexture);
        GlUnpack.texSubImage2D(GL11C.GL_TEXTURE_2D, 0, 0, 0, BlackHoleFrame.DATA_TEXELS, 1, GL11C.GL_RGBA,
                GL11C.GL_FLOAT, dataUpload, 4);
    }

    // ---- targets ----

    private static void ensure(int w, int h) {
        BlackHoleTables.upload();
        if (w == width && h == height && COLOR.texture != 0) {
            return;
        }
        release();
        RenderSystem.disableScissor();
        GlStateManager._colorMask(true, true, true, true);
        width = w;
        height = h;
        depthWidth = w;
        depthHeight = h;
        COLOR.texture = texture(GL30C.GL_RGBA16F, GL11C.GL_RGBA, w, h, COLOR_LEVELS);
        COLOR.fbo = fbo(COLOR.texture);
        COLOR.width = w;
        COLOR.height = h;
        for (Target t : new Target[] {DEPTH_A, DEPTH_B}) {
            t.texture = texture(GL30C.GL_R32F, GL11C.GL_RED, depthWidth, depthHeight, 1);
            nearest();
            t.fbo = fbo(t.texture);
            t.width = depthWidth;
            t.height = depthHeight;
        }
        for (Target t : FOCUS) {
            t.texture = texture(GL30C.GL_R32F, GL11C.GL_RED, 1, 1, 1);
            nearest();
            t.fbo = fbo(t.texture);
            t.width = 1;
            t.height = 1;
            // the focus pass reads the frame before's value: start from none
            GL30C.glClearBufferfv(GL11C.GL_COLOR, 0, new float[] {0.0F, 0.0F, 0.0F, 0.0F});
        }
        focusValid = false;
        layerTexture = texture(GL30C.GL_RGBA16F, GL11C.GL_RGBA, w, h, 1);
        emitTexture = texture(GL30C.GL_RGBA16F, GL11C.GL_RGBA, w, h, 1);
        layerFbo = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, layerFbo);
        GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, layerTexture, 0);
        GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT1, GL11C.GL_TEXTURE_2D, emitTexture, 0);
        GL20C.glDrawBuffers(new int[] {GL30C.GL_COLOR_ATTACHMENT0, GL30C.GL_COLOR_ATTACHMENT1});
        check();
        int[] div = {4, 8, 16};
        for (int level = 0; level < 3; level++) {
            int bw = Math.max(1, w / div[level]);
            int bh = Math.max(1, h / div[level]);
            for (int k = 0; k < 3; k++) {
                Target t = BLOOM[level * 3 + k];
                t.texture = texture(GL30C.GL_RGBA16F, GL11C.GL_RGBA, bw, bh, 1);
                t.fbo = fbo(t.texture);
                t.width = bw;
                t.height = bh;
            }
        }
        LOGGER.info("Black hole: targets {}x{}", w, h);
    }

    private static int texture(int internal, int format, int w, int h, int levels) {
        int id = GlStateManager._genTexture();
        GlStateManager._bindTexture(id);
        for (int l = 0; l < levels; l++) {
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, l, internal, Math.max(1, w >> l), Math.max(1, h >> l), 0, format,
                    GL11C.GL_FLOAT, (FloatBuffer) null);
        }
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL12C.GL_TEXTURE_MAX_LEVEL, levels - 1);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER,
                levels > 1 ? GL11C.GL_LINEAR_MIPMAP_LINEAR : GL11C.GL_LINEAR);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
        return id;
    }

    private static void nearest() {
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
    }

    private static int fbo(int texture) {
        int id = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, id);
        GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, texture, 0);
        check();
        return id;
    }

    private static void check() {
        int status = GL30C.glCheckFramebufferStatus(GL30C.GL_FRAMEBUFFER);
        if (status != GL30C.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("framebuffer incomplete: 0x" + Integer.toHexString(status));
        }
    }

    private static void release() {
        for (Target t : allTargets()) {
            if (t.fbo != 0) GlStateManager._glDeleteFramebuffers(t.fbo);
            if (t.texture != 0) GlStateManager._deleteTexture(t.texture);
            t.fbo = 0;
            t.texture = 0;
        }
        if (layerFbo != 0) GlStateManager._glDeleteFramebuffers(layerFbo);
        if (layerTexture != 0) GlStateManager._deleteTexture(layerTexture);
        if (emitTexture != 0) GlStateManager._deleteTexture(emitTexture);
        layerFbo = 0;
        layerTexture = 0;
        emitTexture = 0;
        width = 0;
        height = 0;
    }

    private static Target[] allTargets() {
        Target[] all = new Target[5 + BLOOM.length];
        all[0] = COLOR;
        all[1] = DEPTH_A;
        all[2] = DEPTH_B;
        all[3] = FOCUS[0];
        all[4] = FOCUS[1];
        System.arraycopy(BLOOM, 0, all, 5, BLOOM.length);
        return all;
    }

    /** On logout: the targets go; the programs and tables stay with the client. */
    static void close() {
        RenderSystem.assertOnRenderThread();
        release();
        if (dataTexture != 0) {
            GlStateManager._deleteTexture(dataTexture);
            dataTexture = 0;
        }
        if (dataUpload != null) {
            MemoryUtil.memFree(dataUpload);
            dataUpload = null;
        }
        lastFrameNanos = 0L;
        focusValid = false;
    }

    /** What a step finds and must leave as it was. */
    private record State(int drawFbo, int readFbo, int[] viewport, boolean blend, boolean depthTest, boolean cull,
                         boolean scissor, int[] scissorBox, boolean depthMask, int activeTexture, int[] textures,
                         @Nullable ShaderInstance shader, int[] blendFunc) {
        static State save() {
            int[] viewport = new int[4];
            GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
            int[] scissorBox = new int[4];
            GL11C.glGetIntegerv(GL11C.GL_SCISSOR_BOX, scissorBox);
            int[] textures = new int[8];
            for (int i = 0; i < textures.length; i++) {
                textures[i] = RenderSystem.getShaderTexture(i);
            }
            return new State(GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING),
                    GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING), viewport, GL11C.glIsEnabled(GL11C.GL_BLEND),
                    GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST), GL11C.glIsEnabled(GL11C.GL_CULL_FACE),
                    GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST), scissorBox, GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK),
                    GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE), textures, RenderSystem.getShader(),
                    new int[] {GL11C.glGetInteger(GL14C.GL_BLEND_SRC_RGB), GL11C.glGetInteger(GL14C.GL_BLEND_DST_RGB),
                            GL11C.glGetInteger(GL14C.GL_BLEND_SRC_ALPHA), GL11C.glGetInteger(GL14C.GL_BLEND_DST_ALPHA)});
        }

        void restore() {
            for (int i = 0; i < textures.length; i++) {
                RenderSystem.setShaderTexture(i, textures[i]);
            }
            GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, drawFbo);
            GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, readFbo);
            GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            GlStateManager._colorMask(true, true, true, true);
            if (scissor) {
                RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
            } else {
                RenderSystem.disableScissor();
            }
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.blendFuncSeparate(blendFunc[0], blendFunc[1], blendFunc[2], blendFunc[3]);
            if (depthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.depthMask(depthMask);
            GlStateManager._activeTexture(activeTexture);
            if (shader != null) {
                ShaderInstance previous = shader;
                RenderSystem.setShader(() -> previous);
            }
        }
    }
}
