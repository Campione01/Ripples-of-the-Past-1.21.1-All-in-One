package rotp.addons.twoh.client.realm;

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
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.client.cosmos.CosmosDepthMask;
import rotp.core.client.cosmos.CosmosEntityIds;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.cosmos.CosmosShellDepth;
import rotp.core.client.cosmos.CosmosVoidShell;

/**
 * The realm under a shader pack, by the general route (REALM-FX.md 6.1, 6.2): a camera-centred box drawn through the pack's
 * entity program at the realm's own depth step, wearing the baked picture of the realm's background (heaven_shell.png), so
 * what the pack shows of it is already the realm's colours; before the pack's composites its depth moves to a plain
 * distance and a mask keeps where it was; after the final image the background is painted there. As Made in Heaven's
 * cinematic shell, with eight steps under 1 (read back as nine): King Crimson 1, Gold Experience Requiem 2 and 3, Made in
 * Heaven 5 and 6.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenRealmShell {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final float DEPTH = CosmosShellDepth.underOne(8);
    static final float READ_BACK_DEPTH = CosmosShellDepth.underOne(9);
    private static final float COMPOSITE_DISTANCE = 32.0F;
    private static final int FACE = 256;
    private static final CosmosDepthMask MASK =
            new CosmosDepthMask(CosmosShellDepth.bits(DEPTH), CosmosShellDepth.bits(READ_BACK_DEPTH));
    private static final List<CosmosVoidShell.Corner> CORNERS = CosmosVoidShell.corners(CosmosVoidShell.HALF_EDGE);
    private static RenderType type;
    private static boolean drawnThisFrame;
    private static boolean faulted;
    private static boolean logged;
    private static Matrix4f worldProjection;

    private HeavenRealmShell() {}

    static void beginFrame() {
        drawnThisFrame = false;
    }

    static boolean drawn() {
        return drawnThisFrame && !faulted;
    }

    static boolean faulted() {
        return faulted || !CosmosDepthMask.supported();
    }

    /** The baked picture's u of a face's local u, for its 3 x 2 faces of 256 texels (as CosmosShellAtlas lays them out). */
    static float u(int face, float local) {
        return (face % 3 * FACE + 0.5F + local * (FACE - 1)) / (3.0F * FACE);
    }

    static float v(int face, float local) {
        return (face / 3 * FACE + 0.5F + local * (FACE - 1)) / (2.0F * FACE);
    }

    /** In the main pass at AFTER_ENTITIES, before the world's light sprites. */
    static boolean draw() {
        if (faulted()) {
            return false;
        }
        worldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        if (type == null) {
            type = RenderType.entitySolid(HeavenRealm.SHELL_PICTURE);
        }
        RenderType shellType = type;
        try (ByteBufferBuilder storage = new ByteBufferBuilder(CosmosVoidShell.BUFFER_BYTES);
                MeshData mesh = CosmosEntityIds.withEntityId(CosmosEntityIds.NO_ENTITY_ID, captured -> {
                    BufferBuilder builder = new BufferBuilder(storage, shellType.mode(), shellType.format());
                    for (CosmosVoidShell.Corner corner : CORNERS) {
                        builder.addVertex(corner.x(), corner.y(), corner.z(), 0xFFFFFFFF,
                                u(corner.face(), corner.texU()), v(corner.face(), corner.texV()),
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
        } catch (RuntimeException | LinkageError failure) {
            faulted = true;
            LOGGER.warn("Heaven realm: the void shell could not be drawn under the shader pack; the pack's own sky stays.",
                    failure);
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
            } else if (CosmosRenderExtent.unavailable()) {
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
                LOGGER.info("Heaven realm void shell: depth {} moved to {} over {}x{}", DEPTH, replacement, width, height);
            }
            MASK.capture(depth, x, y, width, height, replacement, true, viewport, stack);
        } catch (RuntimeException | LinkageError failure) {
            faulted = true;
            LOGGER.warn("Heaven realm: the void shell's depth could not be moved; the shell's own picture stays.", failure);
        }
    }

    static HeavenRealmPaint.Mask mask() {
        if (!drawn()) {
            return HeavenRealmPaint.Mask.NONE;
        }
        int texture = MASK.copy();
        return texture == 0 ? HeavenRealmPaint.Mask.NONE : new HeavenRealmPaint.Mask(texture, MASK.width(), MASK.height());
    }

    static void close() {
        RenderSystem.assertOnRenderThread();
        try {
            MASK.close();
        } finally {
            worldProjection = null;
            drawnThisFrame = false;
            faulted = false;
            logged = false;
        }
    }
}
