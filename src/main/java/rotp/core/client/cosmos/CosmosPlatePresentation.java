package rotp.core.client.cosmos;

import java.util.function.IntFunction;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * How a plate renderer presents its plates to what the player runs: the render types of the three layers, and under a shader
 * pack the entity ids that a pack declaring the effect's marker lights them by. {@link #general()} is the general route's: no ids,
 * the pack lights the plates as plain entities from full block light.
 */
@OnlyIn(Dist.CLIENT)
public interface CosmosPlatePresentation {
    /** The real blocks' solid faces. */
    RenderType solid();

    /** The real blocks' cut-out faces: plants, leaves. */
    RenderType cutout();

    /** Flat colours, cracks: the white texture. */
    RenderType flat();

    /** Runs {@code write} with {@code entityId} captured in its vertices for a pack that reads ids; it gets the light to write. */
    <T> T withEntityId(int entityId, IntFunction<T> write);

    /** Whether the running pack reads the ids as the effect means them. */
    boolean readsEntityIds();

    /** Whether the running pack reads plate levels above the narrow range. */
    boolean widePlateLight();

    /** Inside {@link #withEntityId}, on a pack that reads them: the id the next vertices take. */
    void nextEntityId(int entityId);

    /** The id that carries a plate level code ({@link CosmosPlateLevels}) to the pack. */
    int plateId(int code, boolean wide);

    /** The id the plates are baked under. */
    int plateEmissiveId();

    /** The id the cracks, the rising blocks and the extras are drawn under. */
    int detailEmissiveId();

    /** How wide a crack is drawn per block of distance under a pack. */
    float detailWidthPerBlock();

    /** Diagnostics: no motion vectors. */
    default boolean velocityOff() {
        return false;
    }

    /** The general route's presentation, with the core's own render types. */
    static CosmosPlatePresentation general() {
        return General.INSTANCE;
    }

    final class General implements CosmosPlatePresentation {
        private static final General INSTANCE = new General();
        private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
        // The entity shaders with the terrain's mipmapped atlas: without mipmaps far grass sparkles as the plates move.
        private static final RenderType SOLID = RenderType.create(
                "rotp_cosmos_plate_solid",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                1536,
                false,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_SOLID_SHADER)
                        .setTextureState(RenderStateShard.BLOCK_SHEET_MIPPED)
                        .setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
                        .setLightmapState(RenderStateShard.LIGHTMAP)
                        .setOverlayState(RenderStateShard.OVERLAY)
                        .createCompositeState(false));
        private static final RenderType CUTOUT = RenderType.create(
                "rotp_cosmos_plate_cutout",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                1536,
                false,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
                        .setTextureState(RenderStateShard.BLOCK_SHEET_MIPPED)
                        .setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setLightmapState(RenderStateShard.LIGHTMAP)
                        .setOverlayState(RenderStateShard.OVERLAY)
                        .createCompositeState(false));
        private static final RenderType FLAT = RenderType.entityCutoutNoCull(WHITE);

        private General() {}

        @Override
        public RenderType solid() {
            return SOLID;
        }

        @Override
        public RenderType cutout() {
            return CUTOUT;
        }

        @Override
        public RenderType flat() {
            return FLAT;
        }

        @Override
        public <T> T withEntityId(int entityId, IntFunction<T> write) {
            return CosmosEntityIds.withEntityId(CosmosEntityIds.NO_ENTITY_ID, captured -> write.apply(CosmosEntityIds.FALLBACK_LIGHT));
        }

        @Override
        public boolean readsEntityIds() {
            return false;
        }

        @Override
        public boolean widePlateLight() {
            return false;
        }

        @Override
        public void nextEntityId(int entityId) {}

        @Override
        public int plateId(int code, boolean wide) {
            return CosmosEntityIds.NO_ENTITY_ID;
        }

        @Override
        public int plateEmissiveId() {
            return CosmosEntityIds.NO_ENTITY_ID;
        }

        @Override
        public int detailEmissiveId() {
            return CosmosEntityIds.NO_ENTITY_ID;
        }

        @Override
        public float detailWidthPerBlock() {
            return 0.00525F;
        }
    }
}
