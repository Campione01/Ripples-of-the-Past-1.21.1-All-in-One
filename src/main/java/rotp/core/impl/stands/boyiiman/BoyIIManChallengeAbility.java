package rotp.core.impl.stands.boyiiman;

import javax.annotation.Nullable;

import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * The donor's Challenge to Rock-Paper-Scissors and Forced Challenge: a 10-tick Stand action at the entity its user aims
 * at, which then challenges it (BoyIIManMatches). The forced one asks for the highest Resolve level with Resolve on.
 */
public class BoyIIManChallengeAbility extends StandEntityAbility {
	public static final int PERFORM_TICKS = 10;
	private final boolean forced;

	public BoyIIManChallengeAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		this(abilityType, abilityId, false);
	}

	public BoyIIManChallengeAbility(AbilityType<?> abilityType, AbilityId abilityId, boolean forced) {
		super(abilityType, abilityId, ChallengeAction::new);
		this.forced = forced;
		setDefaultPhaseLength(ActionPhase.PERFORM, PERFORM_TICKS);
	}

	public boolean isForced() {
		return forced;
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		if (forced && !BoyIIManMatches.isMaxResolveActive(PowerClass.STAND.cast(context))) {
			return ConditionCheck.createNegative("need_max_resolve");
		}
		LivingEntity user = context.getUser();
		// 1.16 TargetRequirement.ENTITY: aimed at a living entity, or not usable
		if (user == null || aimedLiving(user) == null) {
			return ConditionCheck.NEGATIVE;
		}
		return super.checkSpecificConditions(context);
	}

	@Override
	public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput, InputMethod inputMethod,
			float clickHoldResolveTime, BufferingState bufferingState) {
		if (!level.isClientSide() && user instanceof ServerPlayer challenger) {
			LivingEntity target = aimedLiving(user);
			if (target != null && BoyIIManMatches.refusesChallengePress(challenger, target, forced)) {
				return null;
			}
		}
		return super.onKeyPress(level, user, extraClientInput, inputMethod, clickHoldResolveTime, bufferingState);
	}

	@Nullable
	static LivingEntity aimedLiving(LivingEntity user) {
		ActionTarget target = LivingComponentAction.getAimTarget(user);
		if (target == null || target.getType() != ActionTarget.TargetType.ENTITY) {
			return null;
		}
		ActionTarget resolved = target.copy().resolveEntityId(user.level());
		return resolved.getEntity() instanceof LivingEntity living && living != user && living.isAlive() ? living : null;
	}

	public static class ChallengeAction extends EntityActionInstance {
		@Nullable private LivingEntity challenged;

		public ChallengeAction(EntityActionType ability) {
			super(ability);
		}

		@Override
		public void onActionSet(@Nullable EntityActionInstance prevAction) {
			LivingEntity user = getPowerUser();
			if (!level().isClientSide() && user != null) {
				challenged = aimedLiving(user);
			}
		}

		@Override
		public void actionPerformStart() {
			Level level = level();
			if (level.isClientSide() || !(getPowerUser() instanceof ServerPlayer user) || challenged == null || !challenged.isAlive()) {
				return;
			}
			boolean forced = ability instanceof BoyIIManChallengeAbility challenge && challenge.isForced();
			BoyIIManMatches.voice(user, forced ? ModSoundEvents.OYANAGI_FORCED_CHALLENGE : ModSoundEvents.OYANAGI_CHALLENGE);
			BoyIIManMatches.challenge(user, challenged, forced);
		}
	}
}
