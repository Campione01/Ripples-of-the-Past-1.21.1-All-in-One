package rotp.addons.tusk.client.fx;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/** Render types of the Tusk effects (0.8.0's private RenderType subclasses, shared). */
public final class TuskRenderTypes extends RenderType {
    /** Additive, unlit, no cull, colour only: 0.8.0's air-slash and golden-spin glow. */
    public static final RenderType GLOW = create("rotp_t_glow", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 4096, false, true,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));

    /** Alpha-blended, unlit, no cull, colour only: dark shapes such as the hole vortex. */
    public static final RenderType FLAT = create("rotp_t_flat", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 4096, false, true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));

    private TuskRenderTypes() {
        super("rotp_t_render_types", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 256, false, false,
                () -> {}, () -> {});
    }
}
