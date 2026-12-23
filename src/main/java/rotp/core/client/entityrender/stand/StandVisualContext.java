package rotp.core.client.entityrender.stand;

import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandInView;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.LivingEntity;

public record StandVisualContext(
		float lifecycleAlpha,
		float opacityMultiplier,
		float effectiveAlpha,
		boolean ownStand,
		boolean classicObstruction,
		boolean classicOutline) {

	public static StandVisualContext world(StandEntity entity, float lifecycleAlpha) {
		ClientModSettings.Settings settings = ClientModSettings.getSettingsReadOnly();
		LivingEntity user = entity.getUser();
		float multiplier = StandOpacityPolicy.opacityMultiplierForUser(user);
		float effectiveAlpha = StandOpacityPolicy.apply(lifecycleAlpha, user);
		StandVisualContext context = new StandVisualContext(
				lifecycleAlpha,
				multiplier,
				effectiveAlpha,
				StandOpacityPolicy.isOwnStandUser(user),
				settings.standInView != StandInView.TRANSLUCENT,
				settings.standInView == StandInView.OUTLINE);
		// a layer that asks for itself while the Stand is drawn follows the part being drawn
		StandEntityRenderState drawn = RenderStateCrutches.currentStandEntityRenderState;
		return drawn != null && drawn.entityId == entity.getId() ? context.withShare(drawn.viewShare) : context;
	}

	/** The same with a share of the opacity left (StandViewFade). */
	StandVisualContext withShare(float share) {
		return share == 1.0F ? this : new StandVisualContext(lifecycleAlpha, StandViewFade.times(opacityMultiplier, share),
				StandViewFade.times(effectiveAlpha, share), ownStand, classicObstruction, classicOutline);
	}

	// a menu asks for it every frame
	private static final StandVisualContext PREVIEW = new StandVisualContext(1.0F, 1.0F, 1.0F, false, false, false);

	public static StandVisualContext preview() {
		return PREVIEW;
	}
}
