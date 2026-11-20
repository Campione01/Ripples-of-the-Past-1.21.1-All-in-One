package rotp.core.api.stand;

import java.util.Objects;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

/** Add-on veto for a user's Stand summon and recall commands. */
@FunctionalInterface
public interface StandSummonCommandBlocker {
	/** Summoning is true for a summon request and false for a recall request. */
	boolean isBlocked(LivingEntity user, StandPower power, boolean summoning);

	/** The message for a refused key press, or null for a silent refusal. */
	@Nullable
	default Component refusalMessage(LivingEntity user, StandPower power, boolean summoning) {
		return null;
	}

	static StandSummonCommandBlocker withMessage(StandSummonCommandBlocker blocker, Component message) {
		Objects.requireNonNull(blocker, "blocker");
		Objects.requireNonNull(message, "message");
		return new StandSummonCommandBlocker() {
			@Override
			public boolean isBlocked(LivingEntity user, StandPower power, boolean summoning) {
				return blocker.isBlocked(user, power, summoning);
			}

			@Override
			public Component refusalMessage(LivingEntity user, StandPower power, boolean summoning) {
				return message;
			}
		};
	}
}
