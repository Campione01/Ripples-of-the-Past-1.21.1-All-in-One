package rotp.core.powersystem.playerpower;

import javax.annotation.Nullable;

import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerData;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

public abstract class PlayerPowerData extends PowerData {
	
	public PlayerPowerData(PlayerPowerType<?> powerType) {
		super(powerType);
	}
	
	@Override
	public PlayerPowerType<?> getPowerType() {
		return (PlayerPowerType<?>) super.getPowerType();
	}

	public float getAbilityCooldownRatio(String abilityName, float partialTick) {
		return 0.0F;
	}

	/**
	 * 1.16 resetCooldowns (entering Creative): clears every ability cooldown and syncs.
	 * Add-ons may override this without @Override so they still load on cores without it.
	 */
	public void resetAbilityCooldowns(LivingEntity user) {}

	/**
	 * Server: sends the user's client what is left of this data's ability cooldowns. PlayerPower asks it every 10 ticks
	 * while the user's cooldowns count down at another rate than 1 (PlayerPower#getCooldownSteps), and once when they
	 * are back to 1, as the client counts them down by itself and may not know the rate. A data that counts its
	 * cooldowns down by PlayerPower#cooldownSteps sends them here (syncToPlayer while one runs); by default nothing.
	 * Add-ons may override this without @Override so they still load on cores without it.
	 */
	public void syncCooldownsAtRate(ServerPlayer user) {}

	/**
	 * Removes this slot's passive state during a reversible exchange. The type is still current.
	 * {@code nextType} is null for an empty slot. The caller has already archived the native data.
	 * Implementations must keep the cleanup reversible through {@link #onReversiblePowerAttached}.
	 */
	public void onReversiblePowerDetached(PlayerPower power, @Nullable PlayerPowerType<?> nextType) {
		onTemporaryPowerSuspended(power, nextType);
	}

	/**
	 * Rebuilds passive state after this data has been installed by a reversible exchange.
	 * {@code previousType} is null when coming from an empty slot. This may also rebuild the original
	 * state after a failed exchange. Implementations must restrict changes to reversible passive state.
	 */
	public void onReversiblePowerAttached(PlayerPower power, @Nullable PlayerPowerType<?> previousType) {
		onTemporaryPowerRestored(power, previousType);
	}

	/**
	 * Suspends passive state that cannot safely remain on the entity while a
	 * temporary power is active. This is deliberately separate from
	 * {@link #onPowerCleared}; temporary transitions retain this data and must
	 * not run destructive clear behavior.
	 */
	public void onTemporaryPowerSuspended(
			PlayerPower power,
			PlayerPowerType<?> temporaryType) {}

	/**
	 * Removes passive state owned by a temporary power from both the source
	 * entity and its post-death replacement before the retained power is
	 * restored.
	 */
	public void onTemporaryPowerEnded(
			PlayerPower temporaryPower,
			PlayerPower restoredPower,
			PlayerPowerType<?> restoredType) {}

	/**
	 * Reapplies passive state after retained data is installed directly,
	 * without invoking acquisition behavior such as energy grants or sounds.
	 */
	public void onTemporaryPowerRestored(
			PlayerPower power,
			PlayerPowerType<?> temporaryType) {}

	/**
	 * Advances only state that the 1.16.5 shared power tracker continued to
	 * tick while a temporary power was active. Implementations must not run
	 * ordinary energy, passive-effect, or ability behavior here.
	 */
	public void tickWhileTemporarilySuspended(
			PlayerPower power) {}

	/**
	 * Energy hooks for /jojoenergy and /jojo_ripples power_energy on powers without their own branch
	 * (1.16 NonStandPower getEnergy / getMaxEnergy / setEnergy). A max of 0 means no energy.
	 * Add-ons may override these without @Override so they still load on cores without them.
	 */
	public float getCommandMaxEnergy(LivingEntity user) {
		return 0.0F;
	}

	public float getCommandEnergy() {
		return 0.0F;
	}

	/** Sets energy clamped to [0, max] and syncs it. */
	public void setCommandEnergy(LivingEntity user, float amount) {}

	@Override public PowerClass<?> getPowerClass() { return PowerClass.PLAYER_POWER; }
}
