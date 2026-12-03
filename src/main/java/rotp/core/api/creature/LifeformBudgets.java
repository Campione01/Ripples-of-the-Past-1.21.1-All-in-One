package rotp.core.api.creature;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.standpower.StandPower;

public final class LifeformBudgets {
	public static final int MAX_HELD = LifeformTier.MAX_POINT_CAP;
	private LifeformBudgets() {}

	public enum Reason { OVER_LIMIT, ABOVE_CAP, NOT_ENOUGH, BOSS_NEEDS_EMPTY }

	public record Refusal(Reason reason, int points, LifeformBudget budget) {
		public Component message(Component kind) {
			return switch (reason) {
				case OVER_LIMIT -> Component.translatable("jojo.message.action_condition.ge_points_over", budget.used(), budget.cap());
				case ABOVE_CAP -> Component.translatable("jojo.message.action_condition.ge_points_above_cap", kind, points, budget.cap());
				case NOT_ENOUGH -> Component.translatable("jojo.message.action_condition.ge_points_insufficient", kind, points, budget.remaining());
				case BOSS_NEEDS_EMPTY -> Component.translatable("jojo.message.action_condition.ge_points_boss_empty");
			};
		}
	}

	public record Held(UUID id, @Nullable ResourceLocation type, @Nullable Component name, int points, int ticksLeft, boolean geneCopy) {}

	public static LifeformBudget of(@Nullable StandPower power) {
		long used = active(power).mapToLong(GECreatedLifeformEffect::lifeformPoints).sum();
		return new LifeformBudget((int) Math.min(used, Integer.MAX_VALUE), LifeformTier.of(power).pointCap());
	}

	@Nullable
	public static Refusal refusal(StandPower power, int points) {
		return refusal(of(power), points);
	}

	@Nullable
	public static Refusal refusal(LifeformBudget budget, int points) {
		if (budget.over()) return new Refusal(Reason.OVER_LIMIT, points, budget);
		if (points > budget.cap()) return new Refusal(Reason.ABOVE_CAP, points, budget);
		return budget.fits(points) ? null : new Refusal(Reason.NOT_ENOUGH, points, budget);
	}

	@Nullable
	public static Refusal bossRefusal(StandPower power) {
		return bossRefusal(of(power));
	}

	@Nullable
	public static Refusal bossRefusal(LifeformBudget budget) {
		return budget.used() == 0 ? null : new Refusal(Reason.BOSS_NEEDS_EMPTY, budget.cap(), budget);
	}

	/** A humanoid creature, which only a user who makes humanoids (Requiem) creates. */
	public static Component humanoidMessage(Component kind) {
		return Component.translatable("jojo.message.action_condition.ge_lifeform_humanoid", kind);
	}

	/**
	 * What a creating press is told about its choice, in the order the server asks: a humanoid without Requiem, then the
	 * points against the budget (a boss needs them all free). Null when it may be created.
	 */
	@Nullable
	public static Component choiceRefusal(LifeformBudget budget, int points, boolean humanoid, boolean createsHumanoids,
			boolean boss, Component kind) {
		if (humanoid && !createsHumanoids) return humanoidMessage(kind);
		Refusal refusal = boss ? bossRefusal(budget) : refusal(budget, points);
		return refusal != null ? refusal.message(kind) : null;
	}

	public static List<Held> held(StandPower power) {
		long now = power.getUser().level().getGameTime();
		return active(power).filter(effect -> effect.getTargetUUID() != null).limit(MAX_HELD)
				.map(effect -> new Held(effect.getTargetUUID(), effect.getLifeformType(), effect.getLifeformName(),
						effect.lifeformPoints(), effect.remainingCountedTicks(now), effect.isGeneCopy())).toList();
	}

	private static Stream<GECreatedLifeformEffect> active(@Nullable StandPower power) {
		if (power == null || power.getUser() == null) return Stream.empty();
		long now = power.getUser().level().getGameTime();
		return power.userStandEffects.getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
				.filter(effect -> !effect.isStopped() && effect.countsTowardLimit(now));
	}
}
