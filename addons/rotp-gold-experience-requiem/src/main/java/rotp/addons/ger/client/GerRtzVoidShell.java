package rotp.addons.ger.client;

import static org.lwjgl.opengl.GL45C.*;

import java.io.IOException;
import java.nio.IntBuffer;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import rotp.addons.ger.state.GerRtzPackRoute;
import rotp.core.client.cosmos.CosmosDepthMask;
import rotp.core.client.cosmos.CosmosFinalPaint;
import rotp.core.client.cosmos.CosmosPicture;
import rotp.core.client.cosmos.CosmosShellDepth;
import rotp.core.client.cosmos.CosmosVoidShell;
import rotp.core.client.cosmos.CosmosWall;

/**
 * Return to Zero's cosmos under a shader pack, behind everything that stands in the world instead of mixed over the whole image. A
 * camera-centred box goes through the pack's entity program at a depth of its own, after the entities, so that Stands, players and plates
 * stay in front of it. Before the composites the box's depth moves to a plain distance, because a pack takes what lies at the far plane for
 * its sky. A pack that declares the marker then draws the cosmos itself after its upscaler, with the envelope it reads from the box's sky
 * light; any other gets it painted over its final image here, where the depth says the box still shows. The shell, the depth rewrite and
 * the paint are the core's.
 */
@OnlyIn(Dist.CLIENT)
public final class GerRtzVoidShell {
    private static final Logger LOGGER = LogUtils.getLogger();
    // One step nearer than King Crimson's own shell: where both are drawn this one stands in front, on every route and with no tie
    // between the two add-ons. The owner's rule: only this background outranks that one.
    private static final float MARKER = CosmosShellDepth.underOne(2);
    private static final float HALF_EDGE = 512.0F;
    // The distance King Crimson's shell moves to as well: past what a pack's fog and shading notice near the camera.
    private static final float COMPOSITE_DISTANCE = 32.0F;
    private static final int ENVELOPE_LIGHT_ZERO = 8;
    private static final int ENVELOPE_LIGHT_RANGE = 216;
    private static final int FALLBACK_LIGHT = LightTexture.pack(15, 0);
    // Not quite black: some packs discard a fragment whose vertex colour is, and then the depth holds no shell.
    private static final int BLACK = 0xFF010101;
    // A violet near the cosmos.
    private static final int WALL = 0xFF8165B2;
    private static final int SHELL_BYTES = 64 * 1024;
    private static final RenderType SHELL_TYPE =
            RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/misc/white.png"));
    private static final List<CosmosVoidShell.Corner> CORNERS = CosmosVoidShell.corners(HALF_EDGE);
    // A 24-bit depth reads back within a step of the marker; the next value up is King Crimson's and the plates stop further down.
    private static final CosmosDepthMask MASK = new CosmosDepthMask(
            CosmosShellDepth.bits(MARKER), CosmosShellDepth.bits(CosmosShellDepth.underOne(3)));
    private static final CosmosPicture PICTURE = new CosmosPicture();

    private static ShaderInstance paintProgram;
    private static Matrix4f worldProjection;
    private static float movedTo;
    private static boolean drawn;
    private static boolean moved;
    private static boolean faulted;
    private static boolean resourcesHeld;

    private GerRtzVoidShell() {}

    public static void onRegisterShaders(RegisterShadersEvent event) {
        paintProgram = null;
        try {
            event.registerShader(
                    new ShaderInstance(event.getResourceProvider(), GoldExperienceRequiemAddon.id("rtz_cosmos_paint"), DefaultVertexFormat.POSITION),
                    loaded -> paintProgram = loaded);
        } catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load Return to Zero's cosmos painter; the old mix over the image stays on such packs.", failure);
        }
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (GerRtzClientState.activeMode() != Mode.TIME_ERASE) {
            if (resourcesHeld) close();
            return;
        }
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && stage != RenderLevelStageEvent.Stage.AFTER_WEATHER
                && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        GerRtzPackRoute route = GerRtzPackAccess.route();
        if (route == GerRtzPackRoute.NO_SHADERS || GerRtzPackAccess.inShadowPass()) return;
        resourcesHeld = true;
        if (faulted) return;
        try {
            if (stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
                drawn = false;
                moved = false;
                float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                drawShell(route == GerRtzPackRoute.DECLARED, GerRtzClientState.lifecycleAlpha(partial));
                drawn = true;
            } else if (stage == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
                if (drawn) moveShellDepth();
            } else if (route == GerRtzPackRoute.UNDECLARED && moved) {
                float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                paint(event.getModelViewMatrix(), event.getProjectionMatrix(),
                        GerRtzClientState.elapsedTicks() + partial, GerRtzClientState.lifecycleAlpha(partial));
            }
        } catch (RuntimeException | LinkageError failure) {
            faulted = true;
            LOGGER.warn("Return to Zero's shell failed for this Return to Zero; the old mix over the image takes over.", failure);
        }
    }

    /** When the old whole-image mix must carry the cosmos: a pack that this shell cannot serve this time. */
    static boolean needsOldMix() {
        GerRtzPackRoute route = GerRtzPackAccess.route();
        if (route == GerRtzPackRoute.NO_SHADERS) return false;
        return faulted
                || !CosmosDepthMask.supported()
                || route == GerRtzPackRoute.DECLARED && !GerRtzPackAccess.canCaptureEntityId()
                || route == GerRtzPackRoute.UNDECLARED && paintProgram == null;
    }

    private static void drawShell(boolean declared, float envelope) {
        worldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        // Without our paint nothing covers the box, and it stays dark.
        boolean wall = !declared && paintProgram != null;
        // The envelope in the sky light: the pack reads it back as the low byte of the data it keeps for each pixel.
        int light = declared
                ? (ENVELOPE_LIGHT_ZERO + Math.round(Math.max(0.0F, Math.min(1.0F, envelope)) * ENVELOPE_LIGHT_RANGE)) << 16
                : FALLBACK_LIGHT;
        RenderType type = wall ? CosmosWall.type() : SHELL_TYPE;
        try (ByteBufferBuilder storage = new ByteBufferBuilder(SHELL_BYTES);
                MeshData mesh = wall ? CosmosWall.mesh(storage, CORNERS, WALL)
                        : GerRtzPackAccess.withEntityId(GerRtzPackRoute.MARKER_ID, declared, id -> {
                    BufferBuilder builder = new BufferBuilder(storage, type.mode(), type.format());
                    for (CosmosVoidShell.Corner c : CORNERS) {
                        builder.addVertex(c.x(), c.y(), c.z(), BLACK, 0.5F, 0.5F, OverlayTexture.NO_OVERLAY, light, c.nx(), c.ny(), c.nz());
                    }
                    return builder.buildOrThrow();
                })) {
            // The pack's shared entity source defers its real flush; this depth must be written now.
            CosmosVoidShell.inRenderState(type, () -> {
                CosmosVoidShell.drawAtDepth(mesh, MARKER);
                return null;
            });
        }
    }

    private static void moveShellDepth() {
        if (worldProjection == null || !CosmosDepthMask.supported()) {
            throw new IllegalStateException("OpenGL 4.5 depth copy unavailable");
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            int x = viewport.get(0);
            int y = viewport.get(1);
            int[] extent = GerRtzPackAccess.renderExtent(viewport.get(2), viewport.get(3));
            int width = extent[0];
            int height = extent[1];
            int depth = Minecraft.getInstance().getMainRenderTarget().getDepthTextureId();
            if (depth <= 0 || width <= 0 || height <= 0 || x < 0 || y < 0
                    || x + width > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_WIDTH)
                    || y + height > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_HEIGHT)) {
                throw new IllegalStateException("World viewport is outside the current depth texture");
            }
            float replacement = CosmosShellDepth.depthAtDistance(worldProjection, COMPOSITE_DISTANCE);
            if (!Float.isFinite(replacement) || replacement <= 0.0F || replacement >= MARKER) {
                throw new IllegalStateException("Invalid projected void depth " + replacement);
            }
            // A rejected copy must classify no pixels, never reuse the preceding frame's marker.
            MASK.capture(depth, x, y, width, height, replacement, true, viewport, stack);
            movedTo = replacement;
            moved = true;
        }
    }

    // Over the pack's final image, which is at display size while the depth it read may be at the render's: the moved depth says where the
    // box still shows, whatever came in front of it later, a hand included.
    private static void paint(Matrix4fc view, Matrix4fc projection, float time, float envelope) {
        ShaderInstance shader = paintProgram;
        if (shader == null) return;
        var target = Minecraft.getInstance().getMainRenderTarget();
        int[] extent = GerRtzPackAccess.renderExtent(target.width, target.height);
        PICTURE.take();
        CosmosFinalPaint.drawOver(shader, target.getDepthTextureId(), PICTURE.texture(), uniforms -> {
            uniforms.safeGetUniform("InvViewProj").set(new Matrix4f(projection).mul(view).invert());
            uniforms.safeGetUniform("Time").set(time);
            uniforms.safeGetUniform("Alpha").set(envelope);
            uniforms.safeGetUniform("MaskDepth").set(movedTo);
            uniforms.safeGetUniform("MaskSize").set((float) extent[0], (float) extent[1]);
            uniforms.safeGetUniform("UseMask").set(1);
        });
    }

    public static void close() {
        RenderSystem.assertOnRenderThread();
        MASK.close();
        PICTURE.close();
        worldProjection = null;
        drawn = false;
        moved = false;
        faulted = false;
        resourcesHeld = false;
    }
}
