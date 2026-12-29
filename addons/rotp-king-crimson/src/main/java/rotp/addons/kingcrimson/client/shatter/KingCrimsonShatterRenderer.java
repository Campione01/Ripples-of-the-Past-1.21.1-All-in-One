package rotp.addons.kingcrimson.client.shatter;

import java.util.function.IntFunction;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPlan;
import rotp.core.client.cosmos.CosmosEntityIds;
import rotp.core.client.cosmos.CosmosPlateMesh;
import rotp.core.client.cosmos.CosmosPlatePresentation;
import rotp.core.client.cosmos.CosmosPlateRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * How King Crimson presents its plates to the core's plate renderer: its own render types, and under a pack that declares the void
 * the ids that pack lights the plates, the cracks and the rising blocks by.
 */
@OnlyIn(Dist.CLIENT)
final class KingCrimsonShatterRenderer implements CosmosPlatePresentation {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    // The entity shaders with the terrain's mipmapped atlas: without mipmaps far grass sparkles as the plates move.
    private static final RenderType PLATE_SOLID = RenderType.create(
            "rotp_kingcrimson_plate_solid",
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
    private static final RenderType PLATE_CUTOUT = RenderType.create(
            "rotp_kingcrimson_plate_cutout",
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
    /** To the plate renderer: each block's own light, as without a shader pack. */
    private static final int OWN_LIGHT = -1;
    private static final KingCrimsonShatterRenderer PRESENTATION = new KingCrimsonShatterRenderer();

    private KingCrimsonShatterRenderer() {}

    /** Vanilla bakes immediately; Iris prepares the draw ranges and bakes at frame boundaries. */
    static CosmosPlateRenderer create(KingCrimsonShatterPlan plan, CosmosPlateMesh mesh, boolean iris) {
        return new CosmosPlateRenderer(plan, mesh, iris, PRESENTATION);
    }

    @Override
    public RenderType solid() {
        return PLATE_SOLID;
    }

    @Override
    public RenderType cutout() {
        return PLATE_CUTOUT;
    }

    @Override
    public RenderType flat() {
        return FLAT;
    }

    @Override
    public <T> T withEntityId(int entityId, IntFunction<T> write) {
        // In full block light the ground would turn dark at noon and glare at night, the moment its plates take over.
        return KingCrimsonShatterIrisPresentation.withEntityId(entityId,
                light -> write.apply(light == CosmosEntityIds.FALLBACK_LIGHT ? OWN_LIGHT : light));
    }

    @Override
    public boolean readsEntityIds() {
        return KingCrimsonShatterIrisPresentation.readsEntityIds();
    }

    @Override
    public boolean widePlateLight() {
        return KingCrimsonShatterPackRouter.widePlateLight();
    }

    @Override
    public void nextEntityId(int entityId) {
        KingCrimsonShatterIrisPresentation.nextEntityId(entityId);
    }

    @Override
    public int plateId(int code, boolean wide) {
        return KingCrimsonShatterIrisConstants.plateId(code, wide);
    }

    @Override
    public int plateEmissiveId() {
        return KingCrimsonShatterIrisConstants.PLATE_EMISSIVE_ID;
    }

    @Override
    public int detailEmissiveId() {
        return KingCrimsonShatterIrisConstants.DETAIL_EMISSIVE_ID;
    }

    @Override
    public float detailWidthPerBlock() {
        return KingCrimsonShatterIrisConstants.DETAIL_WIDTH_PER_BLOCK;
    }

    @Override
    public boolean velocityOff() {
        return KingCrimsonShatterDiagnostics.VELOCITY_OFF;
    }
}
