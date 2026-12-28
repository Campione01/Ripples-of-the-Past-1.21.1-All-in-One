package rotp.addons.ger.client.evolution;

import rotp.addons.ger.entity.GerStandEntity;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandOpacityPolicy;
import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * How solid the Stand of an evolution is, whatever the viewer's Stand transparency: Gold Experience and Requiem as the core
 * draws them, and the picture between the two ({@link EvolutionPicture}). One number for all, {@link EvolutionView#solid}.
 */
public final class EvolutionOpacity {
    private static final float LEAST_FADE = 1.0E-3F;

    private EvolutionOpacity() {}

    /** 0 to 1. Who has made Stands wholly invisible sees none here either. */
    static float of(EvolutionView view, LivingEntity user, float partialTick) {
        float own = StandOpacityPolicy.opacityMultiplierForUser(user);
        return own <= 0.0F ? 0.0F : Mth.lerp(view.solid(partialTick), own, 1.0F);
    }

    /** Just before the core draws a Stand: its opacity and that of its aura for this frame. */
    public static void beforeStand(RenderLivingEvent.Pre<?, ?> event) {
        if (!(event.getEntity() instanceof StandEntity stand) || !(stand.getUser() instanceof Player user)) {
            return;
        }
        EvolutionView view = GerEvolutionClient.view(user.getId());
        if (view == null || !(stand instanceof GerStandEntity)
                && !(GerEvolutionClient.isGoldExperience(stand)
                        && view.shows(stand.getId(), GerEvolutionClient.usersCurrentStand(user, stand)))) {
            return;
        }
        StandEntityRenderState state = RenderStateCrutches.currentStandEntityRenderState;
        float own = StandOpacityPolicy.opacityMultiplierForUser(user);
        if (state == null || state.visualContext == null || state.alpha <= 0.0F || own <= 0.0F) {
            return;
        }
        float partialTick = event.getPartialTick();
        float comes = 1.0F;
        if (stand instanceof GerStandEntity requiem
                && (requiem.isComingIn() || GerEvolutionClient.usersCurrentStand(user, stand))) {
            // she has stood there, solid, in the picture: she does not fade in as a Stand that is summoned
            comes = Math.max(state.visualContext.lifecycleAlpha(), LEAST_FADE);
        }
        // what else has taken from it, as the core's fade before the user's own eyes, stays taken
        state.alpha = Math.min(state.alpha / comes * of(view, user, partialTick) / own, 1.0F);
        if (event.getRenderer().getModel() instanceof StandEntityModel<?, ?> model) {
            model.setAlpha(state.alpha);
        }
        StandVisualContext seen = state.visualContext;
        // the core's aura is as strong as this says, and nothing else in the renderer asks for it
        state.visualContext = new StandVisualContext(seen.lifecycleAlpha() / comes, seen.opacityMultiplier(),
                seen.effectiveAlpha() * view.aura(partialTick), seen.ownStand(), seen.classicObstruction(), seen.classicOutline());
    }
}
