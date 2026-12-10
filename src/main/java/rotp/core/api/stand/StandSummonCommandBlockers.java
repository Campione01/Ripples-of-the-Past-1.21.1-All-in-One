package rotp.core.api.stand;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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
	// what the blockers are, read without a lock or a copy by the answers asked every tick
	private static volatile List<Map.Entry<ResourceLocation, StandSummonCommandBlocker>> snapshot = List.of();
	// the blockers whose failure the answers asked every tick logged already: once each, not every tick of every mob
	private static final Set<ResourceLocation> FAILED = ConcurrentHashMap.newKeySet();

	private StandSummonCommandBlockers() {}

	public static synchronized void register(ResourceLocation owner, StandSummonCommandBlocker blocker) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(blocker, "blocker");
		if (BLOCKERS.putIfAbsent(owner, blocker) != null) {
			throw new IllegalStateException("Duplicate Stand summon command blocker: " + owner);
		}
		List<Map.Entry<ResourceLocation, StandSummonCommandBlocker>> entries = new ArrayList<>();
		BLOCKERS.forEach((id, each) -> entries.add(Map.entry(id, each)));
		snapshot = List.copyOf(entries);
	}

	/**
	 * Whether a blocker refuses the command, asking none for its message: for an answer wanted every tick, as a mob
	 * Stand AI's (MobStandAI#maySummon). A blocker that throws refuses nothing, as in {@link #refusal}; its first failure
	 * is logged, the later ones are not.
	 */
	@ApiStatus.Internal
	public static boolean isRefused(LivingEntity user, StandPower power, boolean summoning) {
		Objects.requireNonNull(user, "user");
		for (var entry : snapshot) {
			try {
				if (entry.getValue().isBlocked(user, power, summoning)) {
					return true;
				}
			}
			catch (RuntimeException error) {
				if (FAILED.add(entry.getKey())) {
					JojoMod.getLogger().error("Stand summon command blocker {} failed; it refuses nothing while it fails, and "
							+ "its later failures here are not logged.", entry.getKey(), error);
				}
			}
		}
		return false;
	}

	/**
	 * Returns the first refusing blocker's available message, a silent negative check if only silent
	 * refusals were found, or null if the command is allowed.
	 */
	@ApiStatus.Internal
	@Nullable
	public static ConditionCheck refusal(LivingEntity user, StandPower power, boolean summoning) {
		Objects.requireNonNull(user, "user");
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
