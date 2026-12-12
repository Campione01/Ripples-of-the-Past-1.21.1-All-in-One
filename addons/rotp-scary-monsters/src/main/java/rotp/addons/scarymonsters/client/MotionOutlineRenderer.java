package rotp.addons.scarymonsters.client;

import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.vision.MotionVisionRules;
import rotp.core.api.client.render.ClientRenderCompatibility;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The thick cyan-blue outline of the moving creatures a player in the full Dinosaur Form sees (MotionVisionClient).
 * Vanilla's Glowing outline is one pixel; this one is the creature's silhouette grown by a few whole pixels.
 * <ol>
 * <li>At AFTER_ENTITIES the world's camera matrices are kept.</li>
 * <li>In a GUI layer under all others, so after the world is finished (by an Iris shader pack too, which owns the
 * world's targets until then), the creatures are drawn again by their own renderers into a private target, with those
 * matrices, and every pixel within the outline's width of that silhouette but outside it is painted on the main
 * target by the motion_outline shader, inside the creatures' screen rectangle only.</li>
 * </ol>
 * Nothing is drawn and the target is released while no creature is outlined.
 */
@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT)
public final class MotionOutlineRenderer {
    public static final ResourceLocation LAYER = ScaryMonstersAddon.id("motion_outline");
    private static final ResourceLocation SHADER = ScaryMonstersAddon.id("motion_outline");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int BUFFER_BYTES = 262144;
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static final Map<RenderType, RenderType> REDIRECTS = new IdentityHashMap<>();
    private static ByteBufferBuilder silhouetteStorage;
    @Nullable
    private static ShaderInstance shader;
    @Nullable
    private static TextureTarget silhouettes;
    private static Vec3 camera = Vec3.ZERO;
    private static boolean captured;
    private static boolean failureLogged;

    private MotionOutlineRenderer() {}

    public static void registerShader(RegisterShadersEvent event) {
        try {
            event.registerShader(new OutlineShader(event.getResourceProvider(), SHADER),
                    loaded -> shader = loaded);
        }
        catch (IOException exception) {
            LOGGER.error("Could not load the Dinosaur Form outline shader {}", SHADER, exception);
            shader = null;
        }
    }

    public static void registerLayer(RegisterGuiLayersEvent event) {
        event.registerBelowAll(LAYER, MotionOutlineRenderer::render);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        captured = false;
        if (!MotionVisionClient.active() || MotionVisionClient.outlined().isEmpty()
                || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        // The model-view the entities were drawn with: the camera's rotation, which the level pushed for them.
        VIEW.set(RenderSystem.getModelViewMatrix());
        PROJECTION.set(event.getProjectionMatrix());
        camera = event.getCamera().getPosition();
        captured = true;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        captured = false;
        release();
        REDIRECTS.clear();
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        List<LivingEntity> outlined = MotionVisionClient.outlined();
        boolean draw = captured && shader != null && minecraft.level != null && !outlined.isEmpty();
        captured = false;
        if (!draw) {
            if (!MotionVisionClient.active()) release();
            return;
        }
        graphics.flush();
        RenderTarget main = minecraft.getMainRenderTarget();
        GlStateBackup state = new GlStateBackup();
        RenderSystem.backupGlState(state);
        Matrix4f guiProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting guiSorting = RenderSystem.getVertexSorting();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try {
            TextureTarget target = silhouettes(main.width, main.height);
            ScreenRect rect = drawSilhouettes(minecraft, target, outlined, deltaTracker, modelView);
            if (!rect.isEmpty()) {
                composite(main, target, rect, modelView);
            }
        }
        catch (RuntimeException exception) {
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.error("The Dinosaur Form outline failed; the frame is drawn without it.", exception);
            }
        }
        finally {
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(guiProjection, guiSorting);
            main.bindWrite(true);
            RenderSystem.restoreGlState(state);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private static TextureTarget silhouettes(int width, int height) {
        if (silhouettes != null && (silhouettes.width != width || silhouettes.height != height)) {
            release();
        }
        if (silhouettes == null) {
            silhouettes = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        }
        return silhouettes;
    }

    private static void release() {
        closeSilhouetteStorage();
        if (silhouettes != null) {
            silhouettes.destroyBuffers();
            silhouettes = null;
        }
    }

    private static void closeSilhouetteStorage() {
        if (silhouetteStorage != null) {
            silhouetteStorage.close();
            silhouetteStorage = null;
        }
    }

    private static ScreenRect drawSilhouettes(Minecraft minecraft, TextureTarget target, List<LivingEntity> outlined,
            DeltaTracker deltaTracker, Matrix4fStack modelView) {
        target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        modelView.set(VIEW);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(PROJECTION, VertexSorting.DISTANCE_TO_ORIGIN);
        ScreenRect rect = new ScreenRect();
        PoseStack pose = new PoseStack();
        if (silhouetteStorage == null) silhouetteStorage = new ByteBufferBuilder(BUFFER_BYTES);
        try {
            MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(silhouetteStorage);
            MultiBufferSource silhouette = type -> silhouetteBuffer(buffers, type);
            for (LivingEntity entity : outlined) {
                if (entity.isRemoved() || entity.level() != minecraft.level) continue;
                float partialTick = deltaTracker.getGameTimeDeltaPartialTick(
                        !entity.level().tickRateManager().isEntityFrozen(entity));
                double x = Mth.lerp(partialTick, entity.xOld, entity.getX());
                double y = Mth.lerp(partialTick, entity.yOld, entity.getY());
                double z = Mth.lerp(partialTick, entity.zOld, entity.getZ());
                EntityRenderer<? super LivingEntity> renderer = minecraft.getEntityRenderDispatcher().getRenderer(entity);
                Vec3 offset = renderer.getRenderOffset(entity, partialTick);
                pose.pushPose();
                try {
                    pose.translate(x - camera.x + offset.x, y - camera.y + offset.y, z - camera.z + offset.z);
                    renderer.render(entity, Mth.lerp(partialTick, entity.yRotO, entity.getYRot()), partialTick, pose,
                            silhouette, LightTexture.FULL_BRIGHT);
                }
                finally {
                    pose.popPose();
                }
                AABB box = entity.getBoundingBox().move(x - entity.getX() + offset.x, y - entity.getY() + offset.y,
                        z - entity.getZ() + offset.z).inflate(0.25D);
                rect.include(box, camera, VIEW, PROJECTION);
            }
            buffers.endBatch();
        }
        catch (RuntimeException exception) {
            closeSilhouetteStorage();
            throw exception;
        }
        return rect;
    }

    // Model and block geometry only: a name tag, a leash or a line has no part in the silhouette.
    private static VertexConsumer silhouetteBuffer(MultiBufferSource.BufferSource buffers, RenderType type) {
        VertexFormat format = type.format();
        if (format != DefaultVertexFormat.NEW_ENTITY && format != DefaultVertexFormat.BLOCK) {
            return NoVertices.INSTANCE;
        }
        return buffers.getBuffer(REDIRECTS.computeIfAbsent(type, SilhouetteType::new));
    }

    private static void composite(RenderTarget main, TextureTarget target, ScreenRect rect, Matrix4fStack modelView) {
        ShaderInstance outline = shader;
        if (outline == null) return;
        main.bindWrite(true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        int pixels = MotionVisionRules.outlinePixels(main.height);
        outline.safeGetUniform("TexelSize").set(1.0F / target.width, 1.0F / target.height);
        outline.safeGetUniform("Radius").set((float) pixels);
        int rgb = MotionVisionRules.OUTLINE_RGB;
        outline.safeGetUniform("OutlineColor").set((rgb >> 16 & 0xFF) / 255.0F, (rgb >> 8 & 0xFF) / 255.0F,
                (rgb & 0xFF) / 255.0F, 1.0F);
        RenderSystem.setShader(() -> outline);
        RenderSystem.setShaderTexture(0, target.getColorTextureId());
        modelView.identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        float padU = (pixels + 1.0F) / target.width;
        float padV = (pixels + 1.0F) / target.height;
        float minU = Mth.clamp(rect.minU - padU, 0.0F, 1.0F);
        float minV = Mth.clamp(rect.minV - padV, 0.0F, 1.0F);
        float maxU = Mth.clamp(rect.maxU + padU, 0.0F, 1.0F);
        float maxV = Mth.clamp(rect.maxV + padV, 0.0F, 1.0F);
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.addVertex(minU * 2.0F - 1.0F, minV * 2.0F - 1.0F, 0.0F).setUv(minU, minV);
        builder.addVertex(maxU * 2.0F - 1.0F, minV * 2.0F - 1.0F, 0.0F).setUv(maxU, minV);
        builder.addVertex(maxU * 2.0F - 1.0F, maxV * 2.0F - 1.0F, 0.0F).setUv(maxU, maxV);
        builder.addVertex(minU * 2.0F - 1.0F, maxV * 2.0F - 1.0F, 0.0F).setUv(minU, maxV);
        BufferUploader.drawWithShader(builder.buildOrThrow());
    }

    /** The screen rectangle, in framebuffer UV, the outlined creatures' boxes project to. */
    private static final class ScreenRect {
        private float minU = Float.POSITIVE_INFINITY;
        private float minV = Float.POSITIVE_INFINITY;
        private float maxU = Float.NEGATIVE_INFINITY;
        private float maxV = Float.NEGATIVE_INFINITY;

        private boolean isEmpty() {
            return !(maxU > minU && maxV > minV) || maxU <= 0.0F || maxV <= 0.0F || minU >= 1.0F || minV >= 1.0F;
        }

        private void include(AABB box, Vec3 camera, Matrix4f view, Matrix4f projection) {
            Vector4f corner = new Vector4f();
            for (int i = 0; i < 8; i++) {
                corner.set((float) ((i & 1) == 0 ? box.minX : box.maxX) - (float) camera.x,
                        (float) ((i & 2) == 0 ? box.minY : box.maxY) - (float) camera.y,
                        (float) ((i & 4) == 0 ? box.minZ : box.maxZ) - (float) camera.z, 1.0F);
                view.transform(corner);
                projection.transform(corner);
                if (corner.w <= 1.0E-4F) {
                    // A corner behind the camera: the box can cover any part of the screen.
                    minU = 0.0F;
                    minV = 0.0F;
                    maxU = 1.0F;
                    maxV = 1.0F;
                    return;
                }
                float u = corner.x / corner.w * 0.5F + 0.5F;
                float v = corner.y / corner.w * 0.5F + 0.5F;
                minU = Math.min(minU, u);
                minV = Math.min(minV, v);
                maxU = Math.max(maxU, u);
                maxV = Math.max(maxV, v);
            }
        }
    }

    /** A render type that draws as its source does, into the silhouette target. */
    private static final class SilhouetteType extends RenderType {
        private SilhouetteType(RenderType source) {
            super("scary_monsters_motion_silhouette", source.format(), source.mode(), source.bufferSize(),
                    source.affectsCrumbling(), source.sortOnUpload(),
                    () -> {
                        source.setupRenderState();
                        if (silhouettes != null) silhouettes.bindWrite(false);
                    },
                    source::clearRenderState);
        }
    }

    /** Iris leaves the caller's target bound for this shader. */
    private static final class OutlineShader extends ShaderInstance {
        private OutlineShader(net.minecraft.server.packs.resources.ResourceProvider provider, ResourceLocation path)
                throws IOException {
            super(provider, path, DefaultVertexFormat.POSITION_TEX);
        }

        @SuppressWarnings("unused")
        public boolean iris$skipDraw() {
            return true;
        }
    }

    private static final class NoVertices implements VertexConsumer {
        private static final NoVertices INSTANCE = new NoVertices();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            return this;
        }
    }
}
