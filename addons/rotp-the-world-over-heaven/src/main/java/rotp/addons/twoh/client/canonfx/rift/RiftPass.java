package rotp.addons.twoh.client.canonfx.rift;

import java.nio.FloatBuffer;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.blackhole.BlackHoleDepthCopy;
import rotp.addons.twoh.client.canonfx.FxGlState;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.realm.HeavenRealm;
import rotp.core.client.cosmos.CosmosEntityIds;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.cosmos.CosmosVoidShell;

/**
 * How the rifts are drawn (CANON-FX.md 3.7), one program for both routes: {@code heaven_rift}, the realm's background by
 * view direction inside the opening and its rim. With no shader pack the elements are world geometry drawn with depth
 * test at AFTER_BLOCK_ENTITIES. Under a pack, first the cracks and shards go through the pack's entity program with the
 * realm shell's material (the baked picture, entity id 0, sky light), so the pack lights, fogs and blurs them and anything
 * in front hides them; a copy of the depth is taken before the pack's composites; after the pack's final image the same
 * program draws every element again where that copy shows it is in front, the occluders' edges kept off by one render
 * pixel so an upscaler's edge shows the pack's own picture. Nothing in the shadow pass.
 */
@OnlyIn(Dist.CLIENT)
public final class RiftPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final ResourceLocation MASK = TheWorldOverHeavenAddon.id(RiftAtlas.MASK_PATH);
    static final ResourceLocation BAKED = TheWorldOverHeavenAddon.id(RiftAtlas.BAKED_PATH);
    /** The background plane under the camera, and the squeeze of the view's vertical (CANON-FX.md 3.7). */
    static final float FLOOR_BELOW = 8.0F;
    static final float Y_SQUEEZE = 0.35F;

    @Nullable private static ShaderInstance program;
    private static boolean failed;
    private static boolean failureLogged;
    private static CosmosPackRoute lastRoute;
    private static int copyTexture;
    private static int copyFbo;
    private static int copyWidth;
    private static int copyHeight;
    private static boolean copied;
    private static final float[] DEPTH_SCALE = {1.0F, 1.0F};

    private RiftPass() {}

    public static void setProgram(ShaderInstance shader) {
        program = shader;
        failed = false;
    }

    public static boolean underPack() {
        CosmosPackRoute route = CosmosPackRouter.general();
        if (route != lastRoute) {
            lastRoute = route;
            LOGGER.info("Canon FX rifts: route {}", route);
        }
        return route != CosmosPackRoute.NO_SHADERS;
    }

    private static boolean ready() {
        return program != null && !failed;
    }

    /** Frame start: the depth copy's target, made here (never in the middle of a frame) when a pack draws rifts. */
    public static void beginFrame() {
        copied = false;
        if (!ready() || RiftFx.frame().isEmpty() || !underPack() || RealFx.draws(RealFx.Item.RIFT)) {
            return;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (copyTexture != 0 && copyWidth == main.width && copyHeight == main.height) {
            return;
        }
        guarded("the rift depth target", () -> {
            release();
            copyTexture = GlStateManager._genTexture();
            GlStateManager._bindTexture(copyTexture);
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL30C.GL_R32F, main.width, main.height, 0, GL11C.GL_RED,
                    GL11C.GL_FLOAT, (FloatBuffer) null);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
            copyFbo = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, copyFbo);
            GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, copyTexture, 0);
            if (GL30C.glCheckFramebufferStatus(GL30C.GL_FRAMEBUFFER) != GL30C.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("rift depth framebuffer incomplete");
            }
            copyWidth = main.width;
            copyHeight = main.height;
        });
    }

    // ---- no shader pack ----

    /** AFTER_BLOCK_ENTITIES: the openings with depth test and depth write, then the sheen screened over the ground. */
    public static void vanilla(Matrix4fc view, Matrix4fc projection, Vec3 camera, float now) {
        List<RiftFx.Drawn> frame = RiftFx.frame();
        if (!ready() || frame.isEmpty() || underPack() || RealFx.draws(RealFx.Item.RIFT)) {
            return;
        }
        guarded("the rift pass", () -> {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11C.GL_LEQUAL);
            RenderSystem.disableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            draw(frame, false, view, projection, camera, now, false);
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
            draw(frame, true, view, projection, camera, now, false);
        });
    }

    // ---- under a shader pack ----

    /** AFTER_ENTITIES: the open cracks and shards through the pack's entity program, wearing the baked shell picture. */
    public static void packPass(Vec3 camera, float now) {
        List<RiftFx.Drawn> frame = RiftFx.frame();
        if (!ready() || frame.isEmpty() || !underPack()) {
            return;
        }
        RenderType type = RenderType.entityCutoutNoCull(BAKED);
        try (ByteBufferBuilder storage = new ByteBufferBuilder(16 * 1024);
                MeshData mesh = CosmosEntityIds.withEntityId(CosmosEntityIds.NO_ENTITY_ID, captured -> {
                    BufferBuilder b = new BufferBuilder(storage, type.mode(), type.format());
                    int n = 0;
                    for (RiftFx.Drawn d : frame) {
                        if (d.element().kind() != 2 && d.open() >= 1.0F) {
                            float[] q = RiftQuads.corners(d, camera, now);
                            for (int v = 0; v < 4; v++) {
                                b.addVertex(q[v * 5], q[v * 5 + 1], q[v * 5 + 2], 0xFFFFFFFF, q[v * 5 + 3], q[v * 5 + 4],
                                        OverlayTexture.NO_OVERLAY, CosmosEntityIds.FALLBACK_LIGHT, 0.0F, 1.0F, 0.0F);
                            }
                            n++;
                        }
                    }
                    return n == 0 ? null : b.buildOrThrow();
                })) {
            if (mesh == null) {
                return;
            }
            CosmosVoidShell.inRenderState(type, () -> {
                BufferUploader.drawWithShader(mesh);
                return true;
            });
        } catch (RuntimeException | LinkageError e) {
            fail("the rifts under the shader pack", e);
        }
    }

    /** The core's pre-composite hook: the depth with the pack's rifts in it. */
    public static void beforeComposites() {
        if (!ready() || copyTexture == 0 || RiftFx.frame().isEmpty() || RealFx.draws(RealFx.Item.RIFT)) {
            return;
        }
        try {
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            if (main.width != copyWidth || main.height != copyHeight || main.getDepthTextureId() <= 0) {
                return;
            }
            int[] scaled = CosmosRenderExtent.scaledOrNull(main.width, main.height);
            DEPTH_SCALE[0] = scaled == null ? 1.0F : scaled[0] / (float) main.width;
            DEPTH_SCALE[1] = scaled == null ? 1.0F : scaled[1] / (float) main.height;
            BlackHoleDepthCopy.copy(main.getDepthTextureId(), copyFbo, copyWidth, copyHeight);
            copied = true;
        } catch (RuntimeException | LinkageError e) {
            fail("the rift depth copy", e);
        }
    }

    /** AFTER_LEVEL: every element over the pack's final image, only where the copy shows it in front. */
    public static void overlay(Matrix4fc view, Matrix4fc projection, Vec3 camera, float now) {
        List<RiftFx.Drawn> frame = RiftFx.frame();
        if (!ready() || frame.isEmpty() || !underPack() || !copied || RealFx.draws(RealFx.Item.RIFT)) {
            return;
        }
        guarded("the rift overlay", () -> {
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._viewport(0, 0, main.width, main.height);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            draw(frame, false, view, projection, camera, now, true);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
            draw(frame, true, view, projection, camera, now, true);
        });
    }

    // ---- the program ----

    private static void draw(List<RiftFx.Drawn> frame, boolean sheen, Matrix4fc view, Matrix4fc projection, Vec3 camera,
                             float now, boolean useDepth) {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int n = 0;
        for (RiftFx.Drawn d : frame) {
            if ((d.element().kind() == 2) != sheen) {
                continue;
            }
            float[] q = RiftQuads.corners(d, camera, now);
            int r = RiftAtlas.maxDistance(d.element().sprite()) * 16;
            int g = sheen ? 255 : 0;
            int bl = Math.round(Math.min(1.0F, d.strength()) * 255.0F);
            int a = Math.round(Math.min(1.0F, d.open()) * 255.0F);
            for (int v = 0; v < 4; v++) {
                b.addVertex(q[v * 5], q[v * 5 + 1], q[v * 5 + 2]).setUv(q[v * 5 + 3], q[v * 5 + 4]).setColor(r, g, bl, a);
            }
            n++;
        }
        MeshData mesh = b.build();
        if (mesh == null || n == 0) {
            if (mesh != null) mesh.close();
            return;
        }
        ShaderInstance s = program;
        Vec3 origin = HeavenRealm.origin(camera);
        float camY = (float) (camera.y - origin.y);
        RenderSystem.setShaderTexture(0, MASK);
        RenderSystem.setShaderTexture(1, HeavenRealm.SKY_CUBE);
        RenderSystem.setShaderTexture(2, HeavenRealm.GALAXY);
        RenderSystem.setShaderTexture(3, HeavenRealm.GALAXY_WASH);
        RenderSystem.setShaderTexture(4, useDepth ? copyTexture : 0);
        s.safeGetUniform("RiftView").set(new Matrix4f(view));
        s.safeGetUniform("RiftProj").set(new Matrix4f(projection));
        s.safeGetUniform("CameraRel").set((float) (camera.x - origin.x), camY, (float) (camera.z - origin.z));
        s.safeGetUniform("FloorY").set(camY - FLOOR_BELOW);
        s.safeGetUniform("Time").set((now % 72000.0F) / 20.0F);
        s.safeGetUniform("YSqueeze").set(Y_SQUEEZE);
        s.safeGetUniform("UseDepth").set(useDepth ? 1 : 0);
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        s.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        s.safeGetUniform("DepthScale").set(DEPTH_SCALE[0], DEPTH_SCALE[1]);
        RenderSystem.setShader(() -> s);
        BufferUploader.drawWithShader(mesh);
    }

    // ---- care ----

    private static void guarded(String what, Runnable step) {
        RenderSystem.assertOnRenderThread();
        FxGlState saved = FxGlState.save();
        try {
            step.run();
        } catch (RuntimeException | LinkageError e) {
            fail(what, e);
        } finally {
            saved.restore();
        }
    }

    private static void fail(String what, Throwable e) {
        failed = true;
        if (!failureLogged) {
            failureLogged = true;
            LOGGER.warn("Canon FX rifts: {} failed; the rifts are not drawn from now on.", what, e);
        }
    }

    private static void release() {
        if (copyFbo != 0) GlStateManager._glDeleteFramebuffers(copyFbo);
        if (copyTexture != 0) GlStateManager._deleteTexture(copyTexture);
        copyFbo = 0;
        copyTexture = 0;
        copyWidth = 0;
        copyHeight = 0;
    }

    public static void close() {
        RenderSystem.assertOnRenderThread();
        release();
        copied = false;
    }
}
