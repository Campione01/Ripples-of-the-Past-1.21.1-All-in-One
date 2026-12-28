package rotp.addons.tusk.client.fx;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import rotp.core.client.rendertype.ModRenderTypes;

/** Render types of the Tusk effects (0.8.0's private RenderType subclasses, shared). */
public final class TuskRenderTypes extends RenderType {
    /** Additive, unlit, no cull, colour only: 0.8.0's air-slash and golden-spin glow. Drawn as {@link #glow()}. */
    public static final RenderType GLOW = create("rotp_t_glow", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 4096, false, true,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    /**
     * Alpha-blended, unlit, no cull, colour only: the execution bubble's fill and the Love Train anomaly. The core's Stand
     * queue's type, as a shader pack drew a position-colour type of our own as it pleased (an opaque white band, as it did
     * the gravity domain); a new one per call, so a caller ends its batch in the type it drew in.
     */
    public static RenderType flat() {
        return ModRenderTypes.standEmissiveNoDepthWrite(WHITE);
    }

    /**
     * {@link #GLOW} for one batch: under a shader pack, whose own lightning program would darken it, a new type of the
     * core's Stand queue, so a caller that ends its batch keeps the one it drew in.
     */
    public static RenderType glow() {
        return ModRenderTypes.standGlow(GLOW, false, false);
    }

    private TuskRenderTypes() {
        super("rotp_t_render_types", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 256, false, false,
                () -> {}, () -> {});
    }
}
