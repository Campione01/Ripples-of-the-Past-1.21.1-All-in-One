package rotp.addons.ger.client;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerFieldEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * Nothing is drawn where a field stands: the Disabler's ball goes over the finished picture ({@link GerDisablerPostEffect}),
 * and the evolution's picture is client.evolution's.
 */
public final class GerFieldRenderer
        extends EntityRenderer<GerFieldEntity> {
    private static final ResourceLocation DISABLER =
            GoldExperienceRequiemAddon.id(
                    "textures/effect/disabler.png");

    public GerFieldRenderer(
            EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(
            GerFieldEntity entity) {
        return DISABLER;
    }
}
