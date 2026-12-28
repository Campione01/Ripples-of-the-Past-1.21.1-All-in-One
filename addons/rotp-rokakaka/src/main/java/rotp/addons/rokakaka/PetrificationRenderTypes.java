package rotp.addons.rokakaka;

import java.util.function.Function;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The petrification overlays drawn on the same geometry as the skin. Each sits in the skin's own transparency class,
 * so a shader pack's entity batching (Iris sorts opaque before translucent) draws it in the skin's pass, and carries a
 * constant polygon offset, so it wins the depth test against the coplanar skin whatever order the batches come in.
 */
final class PetrificationRenderTypes extends RenderType {
    // No slope term: vanilla's layering offset grows at oblique angles and pushed the crust through worn clothes.
    // 4 units stay above the clothes' own 2-unit depth bias under Iris, so the crust covers the flat clothes texels
    // there as it does without Iris.
    private static final LayeringStateShard PETRIFICATION_LAYERING = new LayeringStateShard(
            "rotp_rokakaka_petrification_layering", () -> {
                RenderSystem.polygonOffset(0.0F, -4.0F);
                RenderSystem.enablePolygonOffset();
            }, () -> {
                RenderSystem.polygonOffset(0.0F, 0.0F);
                RenderSystem.disablePolygonOffset();
            });
    private static final Function<ResourceLocation, RenderType> SKIN = Util.memoize(texture -> overlay(
            "rotp_rokakaka_skin_overlay", texture, RENDERTYPE_ENTITY_TRANSLUCENT_SHADER, TRANSLUCENT_TRANSPARENCY, true));
    private static final Function<ResourceLocation, RenderType> MOB = Util.memoize(texture -> overlay(
            "rotp_rokakaka_mob_overlay", texture, RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER, NO_TRANSPARENCY, false));

    private PetrificationRenderTypes() {
        super("rotp_rokakaka_overlays", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false,
                () -> {}, () -> {});
    }

    /** A player's overlay, third person and first-person arm alike: the player model and its sleeves draw translucent. */
    static RenderType skin(ResourceLocation texture) {
        return SKIN.apply(texture);
    }

    /** A mob's overlay: mob skins are cut out. */
    static RenderType mob(ResourceLocation texture) {
        return MOB.apply(texture);
    }

    private static RenderType overlay(String name, ResourceLocation texture, ShaderStateShard shader,
            TransparencyStateShard transparency, boolean sortOnUpload) {
        return create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, sortOnUpload,
                CompositeState.builder()
                        .setShaderState(shader)
                        .setTextureState(new TextureStateShard(texture, false, false))
                        .setTransparencyState(transparency)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setLayeringState(PETRIFICATION_LAYERING)
                        .createCompositeState(true));
    }
}
