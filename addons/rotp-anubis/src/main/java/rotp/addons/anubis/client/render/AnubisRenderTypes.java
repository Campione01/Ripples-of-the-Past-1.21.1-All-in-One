package rotp.addons.anubis.client.render;

import java.util.function.Function;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.anubis.AnubisAddon;

/** What the effects of the blade and the spirit are drawn with. Everything but the eyes takes the light it is given. */
final class AnubisRenderTypes extends RenderType {
    private static final int BUFFER_BYTES = 1536;
    /** One white texel: whatever is only a colour is drawn with it. */
    static final ResourceLocation WHITE = AnubisAddon.id("textures/particle/white.png");
    /** Texels on the very place of those of a model, before them. */
    static final RenderType TEXELS = entityCutoutNoCullZOffset(WHITE);

    private static final Function<ResourceLocation, RenderType> VEILS = Util.memoize(texture -> create("rotp_anubis_veil",
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .setWriteMaskState(COLOR_WRITE)));
    private static final Function<ResourceLocation, RenderType> OUTSIDES = Util.memoize(texture -> create("rotp_anubis_outside",
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .setWriteMaskState(DEPTH_WRITE)));
    private static final Function<ResourceLocation, RenderType> SHINING = Util.memoize(texture -> create("rotp_anubis_shining",
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_EYES_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)));

    private static final Function<ResourceLocation, RenderType> GLOWS = Util.memoize(texture -> create("rotp_anubis_glow",
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_EYES_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)));

    private static final Function<ResourceLocation, RenderType> GLINTS = Util.memoize(texture -> create("rotp_anubis_glint",
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_EYES_SHADER)
                    .setTextureState(new TextureStateShard(texture, true, false))
                    .setTransparencyState(GLINT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .setWriteMaskState(COLOR_WRITE)));

    /** See-through, seen from both sides, and in nobody's way: what lies behind it is still drawn. */
    static final RenderType VEIL = veil(WHITE);

    private AnubisRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling,
            boolean sortOnUpload, Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    static RenderType veil(ResourceLocation texture) {
        return VEILS.apply(texture);
    }

    /** Nothing to be seen, but whatever is drawn after it shows only where it is not behind this: the insides of a veil stay hidden. */
    static RenderType outside(ResourceLocation texture) {
        return OUTSIDES.apply(texture);
    }

    /** In the colours of the picture itself, by day and by night. */
    static RenderType shining(ResourceLocation texture) {
        return SHINING.apply(texture);
    }

    /** The same, added to whatever is behind it. */
    static RenderType glow(ResourceLocation texture) {
        return GLOWS.apply(texture);
    }

    /** Over {@link #TEXELS}, on the same corners. */
    static RenderType glint(ResourceLocation texture) {
        return GLINTS.apply(texture);
    }

    private static RenderType create(String name, CompositeState.CompositeStateBuilder state) {
        return create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, BUFFER_BYTES, false, true,
                state.createCompositeState(false));
    }
}
