package rotp.addons.kingcrimson.client.shatter;

import java.util.List;
import java.util.function.IntFunction;

import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.logging.LogUtils;

import rotp.addons.kingcrimson.compat.voxy.KcVoxyDepth;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPackRoute;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterProjection;
import rotp.core.client.cosmos.CosmosCulling;
import rotp.core.client.cosmos.CosmosEntityIds;
import rotp.core.client.cosmos.CosmosVoidShell;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Client presentation owned by the local shader-pack erase session: the core's shell, ids and culling, with King Crimson's values. */
public final class KingCrimsonShatterIrisPresentation {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static String lastVoidProjection;

    private KingCrimsonShatterIrisPresentation() {}

    public static void syncCull(boolean active) {
        CosmosCulling.sync(active);
    }

    static void refreshTerrainVisibility() {
        CosmosCulling.refreshTerrainVisibility();
    }

    public static void registerEntityCullingWhitelist() {
        CosmosCulling.registerEntityCullingWhitelist();
    }

    /** Called in the main pass at AFTER_ENTITIES, before the immediate plate draws. */
    public static boolean drawVoid() {
        if (!KingCrimsonShatterVoidTexture.fill(Util.getNanos() * 1.0E-9D)) return false;
        KingCrimsonShatterVoidDepth.rememberWorldProjection();
        RenderType type = VoidShell.RENDER_TYPE;
        try (ByteBufferBuilder storage = new ByteBufferBuilder(CosmosVoidShell.BUFFER_BYTES);
                MeshData mesh = withEntityId(
                        KingCrimsonShatterIrisConstants.VOID_EMISSIVE_ID, light -> {
                            BufferBuilder builder = new BufferBuilder(storage, type.mode(), type.format());
                            for (CosmosVoidShell.Corner corner : VoidShell.CORNERS) {
                                builder.addVertex(corner.x(), corner.y(), corner.z(), 0xFFFFFFFF,
                                        KingCrimsonShatterVoidTexture.u(corner.face(), corner.texU()),
                                        KingCrimsonShatterVoidTexture.v(corner.face(), corner.texV()),
                                        OverlayTexture.NO_OVERLAY, light, corner.nx(), corner.ny(), corner.nz());
                            }
                            return builder.buildOrThrow();
                        })) {
            return CosmosVoidShell.inRenderState(type, () -> {
                ShaderInstance shader = RenderSystem.getShader();
                if (shader == null) {
                    return false;
                }
                try {
                    drawVoidAtFarDepth(mesh);
                } catch (RuntimeException | LinkageError failure) {
                    try {
                        shader.clear();
                    } catch (RuntimeException | LinkageError cleanup) {
                        failure.addSuppressed(cleanup);
                    }
                    throw failure;
                }
                return true;
            });
        }
    }

    private static void drawVoidAtFarDepth(MeshData mesh) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            float projectionFar = KingCrimsonShatterProjection.farPlane(RenderSystem.getProjectionMatrix());
            int renderDistance = minecraft.options.getEffectiveRenderDistance();
            String signature = minecraft.level.dimension().location() + ":" + renderDistance
                    + ":" + Math.round(projectionFar);
            if (!signature.equals(lastVoidProjection)) {
                lastVoidProjection = signature;
                LOGGER.info("King Crimson shatter projection: {} RD{}, game far={}, projection far={}",
                        minecraft.level.dimension().location(), renderDistance, minecraft.gameRenderer.getDepthFar(),
                        projectionFar);
            }
        }
        // Keep the cube's rays, put its depth behind the world but below the pack's sky marker.
        boolean shielded = KcVoxyDepth.beforeShell();
        try {
            CosmosVoidShell.drawAtDepth(mesh, KingCrimsonShatterProjection.VOID_DEPTH);
        } finally {
            if (shielded) KcVoxyDepth.afterShell();
        }
    }

    /**
     * Captures an ID in the written vertices, without changing the next entity's ID. Only a pack that declares the void reads these ids
     * as we mean them: any other could mean anything by them, so it gets no id and lights the geometry itself from block light.
     */
    public static <T> T withEntityId(int entityId, IntFunction<T> write) {
        boolean declared = readsEntityIds();
        return CosmosEntityIds.withEntityId(declared ? entityId : CosmosEntityIds.NO_ENTITY_ID,
                captured -> write.apply(captured && declared ? CosmosEntityIds.EMISSIVE_LIGHT : CosmosEntityIds.FALLBACK_LIGHT));
    }

    static boolean readsEntityIds() {
        return CosmosEntityIds.available()
                && KingCrimsonShatterPackRouter.current() == KingCrimsonShatterPackRoute.DECLARED;
    }

    /** Inside {@link #withEntityId}, on a pack that reads them: the id the next vertices take. */
    static void nextEntityId(int entityId) {
        CosmosEntityIds.nextEntityId(entityId);
    }

    private static final class VoidShell {
        private static final RenderType RENDER_TYPE = RenderType.entitySolid(KingCrimsonShatterVoidTexture.TEXTURE);
        private static final List<CosmosVoidShell.Corner> CORNERS =
                CosmosVoidShell.corners(KingCrimsonShatterIrisConstants.VOID_HALF_EDGE);
    }
}
