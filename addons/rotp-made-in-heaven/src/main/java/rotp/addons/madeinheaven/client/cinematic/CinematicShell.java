package rotp.addons.madeinheaven.client.cinematic;

import static org.lwjgl.opengl.GL45C.GL_TEXTURE_HEIGHT;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_WIDTH;
import static org.lwjgl.opengl.GL45C.GL_VIEWPORT;
import static org.lwjgl.opengl.GL45C.glGetIntegerv;
import static org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri;

import java.nio.IntBuffer;
import java.util.List;

import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.logging.LogUtils;

import rotp.core.client.cosmos.CosmosDepthMask;
import rotp.core.client.cosmos.CosmosEntityIds;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.cosmos.CosmosShellAtlas;
import rotp.core.client.cosmos.CosmosShellDepth;
import rotp.core.client.cosmos.CosmosVoidShell;
import rotp.core.client.cosmos.CosmosWall;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The cinematic's sky under a shader pack, by the general route (DESIGN B.3; the owner's rule: no pack edit, so no
 * marker of its own): a camera-centred void shell drawn through the pack's entity program at Made in Heaven's own depth
 * step, which the pack shades as a dark wall; before the pack's composites its depth moves to a plain distance and a
 * mask keeps where it was; after the pack's final image the black hole or the Big Bang is painted there.
 */
@OnlyIn(Dist.CLIENT)
final class CinematicShell {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Five steps under 1, a free step either side of the other effects' (CosmosShellDepth); six is read back too. */
    static final float DEPTH = CosmosShellDepth.underOne(5);
    static final float READ_BACK_DEPTH = CosmosShellDepth.underOne(6);
    private static final float COMPOSITE_DISTANCE = 32.0F;
    /** Grey: before the black of the void any colour of the wall is seen on dark bodies. */
    private static final int WALL = 0xFF747474;
    private static final CosmosDepthMask MASK =
            new CosmosDepthMask(CosmosShellDepth.bits(DEPTH), CosmosShellDepth.bits(READ_BACK_DEPTH));
    private static final CosmosShellAtlas ATLAS = new CosmosShellAtlas(MadeInHeavenAddon.id("universe/void_atlas"),
            0xFF020104, 0xFFFFF2E0, 24, 1.2F, CosmosVoidShell.HALF_EDGE, 0x4D49485EAL);
    private static final List<CosmosVoidShell.Corner> CORNERS = CosmosVoidShell.corners(CosmosVoidShell.HALF_EDGE);
    private static RenderType type;
    private static boolean drawnThisFrame;
    private static boolean faulted;
    private static boolean logged;
    private static Matrix4f worldProjection;

    private CinematicShell() {}

    /** At each frame start: nothing of the last frame's shell is trusted. */
    static void beginFrame() {
        drawnThisFrame = false;
    }

    /** Whether this frame's shell was drawn and its mask can be trusted. */
    static boolean drawn() {
        return drawnThisFrame && !faulted;
    }

    static boolean faulted() {
        return faulted || !CosmosDepthMask.supported();
    }

    /**
     * In the main pass at AFTER_ENTITIES, before the plates.
     *
     * @param painted whether this frame's sky is sure to be painted over the shell: then it is the wall a pack's exposure can
     *        measure, else its own stars, which are seen
     */
    static boolean draw(boolean painted) {
        if (faulted() || !ATLAS.fill()) {
            return false;
        }
        worldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        if (type == null) {
            type = RenderType.entitySolid(ATLAS.texture());
        }
        RenderType shellType = painted ? CosmosWall.type() : type;
        try (ByteBufferBuilder storage = new ByteBufferBuilder(CosmosVoidShell.BUFFER_BYTES);
                MeshData mesh = painted ? CosmosWall.mesh(storage, CORNERS, WALL)
                        : CosmosEntityIds.withEntityId(CosmosEntityIds.NO_ENTITY_ID, captured -> {
                    BufferBuilder builder = new BufferBuilder(storage, shellType.mode(), shellType.format());
                    for (CosmosVoidShell.Corner corner : CORNERS) {
                        builder.addVertex(corner.x(), corner.y(), corner.z(), 0xFFFFFFFF,
                                CosmosShellAtlas.u(corner.face(), corner.texU()), CosmosShellAtlas.v(corner.face(), corner.texV()),
                                OverlayTexture.NO_OVERLAY, CosmosEntityIds.FALLBACK_LIGHT, corner.nx(), corner.ny(), corner.nz());
                    }
                    return builder.buildOrThrow();
                })) {
            drawnThisFrame = CosmosVoidShell.inRenderState(shellType, () -> {
                ShaderInstance shader = RenderSystem.getShader();
                if (shader == null) {
                    return false;
                }
                CosmosVoidShell.drawAtDepth(mesh, DEPTH);
                return true;
            });
            return drawnThisFrame;
        }
        catch (RuntimeException | LinkageError failure) {
            faulted = true;
            LOGGER.warn("The universe's void shell could not be drawn under the shader pack; its overlay stands in.", failure);
            return false;
        }
    }

    /** The core's pre-composite hook: the shell's depth goes to a plain distance, its mask kept. */
    static void beforeComposites() {
        if (!drawnThisFrame || faulted || worldProjection == null) {
            return;
        }
        RenderSystem.assertOnRenderThread();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            int x = viewport.get(0);
            int y = viewport.get(1);
            int width = viewport.get(2);
            int height = viewport.get(3);
            int[] scaled = CosmosRenderExtent.scaledOrNull(width, height);
            if (scaled != null) {
                width = scaled[0];
                height = scaled[1];
            }
            else if (CosmosRenderExtent.unavailable()) {
                throw new IllegalStateException("the render extent is unavailable");
            }
            int depth = Minecraft.getInstance().getMainRenderTarget().getDepthTextureId();
            if (depth <= 0 || width <= 0 || height <= 0 || x < 0 || y < 0
                    || x + width > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_WIDTH)
                    || y + height > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_HEIGHT)) {
                throw new IllegalStateException("the world's viewport is outside its depth texture");
            }
            float replacement = CosmosShellDepth.depthAtDistance(worldProjection, COMPOSITE_DISTANCE);
            if (!Float.isFinite(replacement) || replacement <= 0.0F || replacement >= DEPTH) {
                throw new IllegalStateException("invalid shell depth " + replacement);
            }
            if (!logged) {
                logged = true;
                LOGGER.info("Universe cinematic void shell: depth {} moved to {} over {}x{}", DEPTH, replacement, width, height);
            }
            MASK.capture(depth, x, y, width, height, replacement, true, viewport, stack);
        }
        catch (RuntimeException | LinkageError failure) {
            faulted = true;
            LOGGER.warn("The universe's void shell depth could not be moved; its overlay stands in.", failure);
        }
    }

    /** This frame's mask, 0 when there is none to trust. */
    static UniverseSkyPass.Mask mask() {
        if (!drawn()) {
            return UniverseSkyPass.Mask.NONE;
        }
        int texture = MASK.copy();
        return texture == 0 ? UniverseSkyPass.Mask.NONE : new UniverseSkyPass.Mask(texture, MASK.width(), MASK.height());
    }

    static void close() {
        RenderSystem.assertOnRenderThread();
        try {
            MASK.close();
        }
        finally {
            try {
                ATLAS.close();
                UniverseSkyPass.close();
            }
            finally {
                worldProjection = null;
                drawnThisFrame = false;
                faulted = false;
                logged = false;
            }
        }
    }
}
