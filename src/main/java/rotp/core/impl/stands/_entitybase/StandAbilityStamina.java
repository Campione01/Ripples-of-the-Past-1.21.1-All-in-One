package rotp.core.impl.stands._entitybase;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.world.entity.LivingEntity;

public final class StandAbilityStamina {
	private static final String NOT_ENOUGH_STAMINA = "not_enough_stamina";

	private StandAbilityStamina() {}

	/** For a one-off payment without an ability. */
	public static ConditionCheck check(Power<?> context, float amount) {
		return check(null, context, amount, false);
	}

	/** Check the same base cost and payment kind as consume, without spending stamina. */
	public static ConditionCheck check(@Nullable Ability ability, Power<?> context, float amount, boolean ticking) {
		if (!(context instanceof StandPower standPower)) {
			return ConditionCheck.NEGATIVE;
		}
		return canPay(ability, standPower, amount, ticking) ? ConditionCheck.POSITIVE : ConditionCheck.createNegative(NOT_ENOUGH_STAMINA);
	}

	/** For a one-off payment without an ability. */
	public static boolean canPay(@Nullable StandPower standPower, float amount) {
		return canPay(null, standPower, amount, false);
	}

	public static boolean canPay(@Nullable Ability ability, @Nullable StandPower standPower, float amount, boolean ticking) {
		if (standPower == null) {
			return false;
		}
		amount = standPower.getStaminaCostShare(StandStaminaCostFactors.apply(ability, standPower, amount, ticking));
		if (amount <= 0 || standPower.isStaminaInfinite() || standPower.getStamina() >= amount) {
			return true;
		}
		LivingEntity user = standPower.getUser();
		return user != null && ResolveModeEffect.getResolveEffectLvl(user) >= 0;
	}

	public static float effectiveCost(@Nullable StandPower standPower, float amount) {
		return standPower != null ? StandStaminaCostFactors.apply(null, standPower, amount, false) : amount;
	}

	/** Also what the ability reports as its cost from now on, if it does not report its own (Ability#getStaminaCost). */
	public static boolean consume(@Nullable Ability ability, @Nullable StandPower standPower, float amount, boolean ticking) {
		if (ability != null) {
			ability.rememberStaminaCostAsked(amount, ticking);
		}
		return standPower != null && standPower.consumeStamina(StandStaminaCostFactors.apply(ability, standPower, amount, ticking), ticking);
	}

	public static boolean consume(@Nullable EntityActionType ability, @Nullable StandPower standPower, float amount, boolean ticking) {
		return consume(ability instanceof Ability abilityObj ? abilityObj : null, standPower, amount, ticking);
	}

	public static boolean consumeOrMessage(EntityActionType ability, @Nullable StandPower standPower,
			LivingEntity user, float amount) {
		return consumeOrMessage(ability, standPower, user, amount, false);
	}

	public static boolean consumeOrMessage(@Nullable Ability ability, @Nullable StandPower standPower,
			LivingEntity user, float amount) {
		return consumeOrMessage(ability, standPower, user, amount, false);
	}

	public static boolean consumeOrMessage(@Nullable Ability ability, @Nullable StandPower standPower,
			LivingEntity user, float amount, boolean ticking) {
		if (consume(ability, standPower, amount, ticking)) {
			return true;
		}
		ConditionCheck.sendActionFailedMessage(ability, ConditionCheck.createNegative(NOT_ENOUGH_STAMINA), user);
		return false;
	}

	public static boolean consumeOrMessage(EntityActionType ability, @Nullable StandPower standPower,
			LivingEntity user, float amount, boolean ticking) {
		return consumeOrMessage(
				ability instanceof Ability abilityObj ? abilityObj : null,
				standPower,
				user,
				amount,
				ticking);
	}
}
