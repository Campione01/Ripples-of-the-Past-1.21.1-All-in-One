package rotp.core.impl.stands.hierophant;

import javax.annotation.Nullable;

import rotp.core.impl.stands.hierophant.HierophantPuppetAbility.PuppetingAction;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Hierophant Green coming apart into threads on its way into a body, and together again on its way out. Every client reads
 * this off what it knows of the Stand anyway; only its look depends on it.
 */
public final class HierophantUnravelling {
	private static final int COMES_OUT_TICKS = 10;

	private final HierophantGreenEntity hierophant;
	/** The body it is in, or was in last for as long as it is still on its way out. */
	@Nullable private LivingEntity lastBody;
	/** 0 while it is inside. */
	private int ticksOutside;

	HierophantUnravelling(HierophantGreenEntity hierophant) {
		this.hierophant = hierophant;
	}

	void tick() {
		if (LivingComponentPossession.getEntityPossessedBy(hierophant) instanceof LivingEntity body) {
			lastBody = body;
			ticksOutside = 0;
		}
		else if (lastBody != null && (++ticksOutside > COMES_OUT_TICKS || lastBody.isRemoved())) {
			lastBody = null;
		}
	}

	/** Whose mouth its threads go in or come out at; null while it is whole. */
	@Nullable
	public LivingEntity body() {
		PuppetingAction goesIn = goesIn();
		return goesIn != null ? goesIn.targetEntity : lastBody;
	}

	/** How much of it is already on the way or inside: from 0, it is whole, to 1, nothing of it is left outside. */
	public float share(float partialTick) {
		PuppetingAction goesIn = goesIn();
		if (goesIn != null) {
			return goesIn.getPhase() == ActionPhase.WINDUP && goesIn.getCurPhaseLength() > 0.0F
					? Mth.clamp((goesIn.getPhaseTick() + partialTick) / goesIn.getCurPhaseLength(), 0.0F, 1.0F) : 1.0F;
		}
		if (lastBody == null) {
			return 0.0F;
		}
		return ticksOutside == 0 ? 1.0F
				: Mth.clamp(1.0F - (ticksOutside - 1 + partialTick) / COMES_OUT_TICKS, 0.0F, 1.0F);
	}

	@Nullable
	private PuppetingAction goesIn() {
		return hierophant.getCurStandAction() instanceof PuppetingAction action && !action.isOver()
				&& action.targetEntity != null && !action.targetEntity.isRemoved() ? action : null;
	}
}
