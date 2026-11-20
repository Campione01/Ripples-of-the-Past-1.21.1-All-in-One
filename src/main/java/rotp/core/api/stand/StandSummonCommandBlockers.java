package rotp.core.api.stand;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/** Owner-keyed, deny-dominant vetoes for users' Stand summon and recall commands. */
public final class StandSummonCommandBlockers {
	private static final Map<ResourceLocation, StandSummonCommandBlocker> BLOCKERS = new LinkedHashMap<>();

	private StandSummonCommandBlockers() {}

	public static synchronized void register(ResourceLocation owner, StandSummonCommandBlocker blocker) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(blocker, "blocker");
		if (BLOCKERS.putIfAbsent(owner, blocker) != null) {
			throw new IllegalStateException("Duplicate Stand summon command blocker: " + owner);
		}
	}

	/**
	 * Returns the first refusing blocker's available message, a silent negative check if only silent
	 * refusals were found, or null if the command is allowed.
	 */
	@ApiStatus.Internal
	@Nullable
	public static ConditionCheck refusal(LivingEntity user, StandPower power, boolean summoning) {
		Objects.requireNonNull(user, "user");
		List<Map.Entry<ResourceLocation, StandSummonCommandBlocker>> snapshot;
		synchronized (StandSummonCommandBlockers.class) {
			snapshot = new ArrayList<>(BLOCKERS.entrySet());
		}
		boolean blocked = false;
		for (var entry : snapshot) {
			StandSummonCommandBlocker blocker = entry.getValue();
			try {
				if (!blocker.isBlocked(user, power, summoning)) {
					continue;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("Stand summon command blocker {} failed.", entry.getKey(), error);
				continue;
			}
			blocked = true;
			try {
				Component message = blocker.refusalMessage(user, power, summoning);
				if (message != null) {
					return ConditionCheck.createNegative(message);
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("Stand summon command blocker {} failed to give its message.", entry.getKey(), error);
			}
		}
		return blocked ? ConditionCheck.NEGATIVE : null;
	}
}
