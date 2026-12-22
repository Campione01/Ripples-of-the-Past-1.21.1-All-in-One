package rotp.core.impl.stands.goldexperience;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGenes;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.NoPoseStandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;

public final class GoldExperienceExtractGeneAbility extends NoPoseStandEntityAbility {
	public static final String SLOT = "gene_extract";
	private static final int STAMINA = 100;
	private static final int COOLDOWN = 5 * 20;
	private static final double REACH_SQUARED = 64.0;

	public GoldExperienceExtractGeneAbility(AbilityType<?> abilityType, AbilityId id) {
		super(abilityType, id, ExtractAction::new);
		partsRequired(StandPart.ARMS);
		setDefaultPhaseLength(ActionPhase.PERFORM, 10);
	}

	@Override
	public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
		super.initActionFromConfig(action, level, user, performer);
		Entity target = aimed(user);
		if (target != null) action.standRotationTarget = new ActionTarget(target);
	}

	@Override
	protected boolean keepsTaskTargetType(StandEntity stand, ActionTarget target) {
		return target.getType() == ActionTarget.TargetType.ENTITY;
	}

	@Override
	protected boolean keepsTaskTargetEntity(StandEntity stand, Entity target) {
		return target instanceof LivingEntity && target.isAlive();
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		if (!(context instanceof StandPower power) || power.getUser() == null) return ConditionCheck.NEGATIVE;
		String unavailable = LifeformCopies.availabilityRefusal(power);
		if (unavailable != null) return ConditionCheck.createNegative(unavailable);
		LivingEntity user = power.getUser();
		Entity target = aimed(user);
		if (target == null) return ConditionCheck.createNegative("ge_gene_target");
		if (!user.level().isClientSide()) {
			String refusal = LifeformGenes.refusal(user, target);
			if (refusal != null) return ConditionCheck.createNegative(refusal);
		}
		ConditionCheck stamina = StandAbilityStamina.check(context, STAMINA);
		return stamina.isPositive() ? super.checkSpecificConditions(context) : stamina;
	}

	@Override public float getStaminaCost(Power<?> context) { return STAMINA; }

	@Override
	public void appendWarnings(List<Component> warnings, @Nullable Power<?> context, Player clientPlayerUser) {
		LifeformWarnings.forGenes(warnings, context instanceof StandPower power ? power : null);
	}

	@Override
	public boolean warnsWhileSelected() {
		return true;
	}

	private static Entity aimed(LivingEntity user) {
		ActionTarget target = GoldExperienceCreateLifeformAbility.getClientLookTarget(user.level(), user);
		double rangeSq = ActionTargetRange.scaledStandRangeSq(user, REACH_SQUARED);
		return target.getType() == ActionTarget.TargetType.ENTITY
				&& ActionTargetRange.isTargetWithinRange(ActionTargetRange.standPerformer(user), target, user.level(), rangeSq, rangeSq)
				? target.getMainEntity() : null;
	}

	private static final class ExtractAction extends EntityActionInstance {
		private UUID targetId;
		private boolean cancelled;

		ExtractAction(EntityActionType type) { super(type); }

		@Override
		public void actionPerformStart() {
			if (level().isClientSide()) return;
			Entity target = getTaskTarget(level()).getMainEntity();
			if (target == null || aimed(getPowerUser()) != target || LifeformGenes.refusal(getPowerUser(), target) != null) {
				cancelled = true;
				return;
			}
			targetId = target.getUUID();
		}

		@Override
		public void actionTick() {
			if (!level().isClientSide() && getPhase() == ActionPhase.PERFORM && targetId != null && !cancelled) {
				Entity target = aimed(getPowerUser());
				if (target == null || !targetId.equals(target.getUUID())) {
					cancelled = true;
					setPhase(ActionPhase.RECOVERY, 0);
				}
			}
		}

		@Override
		public void actionPerformEnd() {
			if (level().isClientSide() || cancelled || targetId == null) return;
			LivingEntity user = getPowerUser();
			StandPower power = StandPower.get(user);
			Entity target = aimed(user);
			if (target == null || !targetId.equals(target.getUUID()) || LifeformGenes.refusal(user, target) != null
					|| !StandAbilityStamina.canPay(power, STAMINA)) return;
			if (LifeformGenes.extract(user, target).isPresent()) {
				StandAbilityStamina.consume(ability, power, STAMINA, false);
				if (!power.isUserCreative()) power.setAbilityCooldown(SLOT, COOLDOWN, COOLDOWN);
			}
		}
	}
}
