package rotp.addons.tomboftheboom.client;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.addons.tomboftheboom.TombStandEntity;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;

/** The two legs on each side share the native left/right leg visibility group. */
public final class TombRenderer extends StandEntityRenderer<TombStandEntity, StandEntityRenderState,
        StandEntityModel<TombStandEntity, StandEntityRenderState>> {
    private static final ResourceLocation CLIPS = TombOfTheBoomAddon.id("tomb_of_the_boom");

    public TombRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    /** Register once at client setup. The renderer itself can be rebuilt on every resource reload. */
    public static void registerAnimations() {
        AddonStandAnimations.register(CLIPS, (stand, partialTick) -> {
            if (!(stand instanceof TombStandEntity tomb)) {
                return null;
            }
            String clip = tomb.tombAnimation();
            // Leave summon, idle and ordinary Stand actions to the active skin.
            if (clip.isEmpty()) {
                return null;
            }
            return new StandAnimationState(CLIPS, clip, tomb.tombAnimationTicks() + partialTick);
        });
    }
}
