package rotp.core.powersystem.playerpower;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.power.NativeGift;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerData;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;

public abstract class PlayerPowerData extends PowerData {
	
	public PlayerPowerData(PlayerPowerType<?> powerType) {
		super(powerType);
	}
	
	@Override
	public PlayerPowerType<?> getPowerType() {
		return (PlayerPowerType<?>) super.getPowerType();
	}

	boolean passiveEffectsWithdrawn;

	/**
	 * The level at which this power gives its holder {@code gift} at this moment, 1 being an effect's level I, 0 or less for
	 * not at all. Asked every tick, so whatever changes it needs to tell nobody. Server.
	 */
	protected int nativeGiftLevel(LivingEntity user, NativeGift gift) {
		return 0;
	}

	/** The user has got a new body that holds this data already (a death, the way back from the End). Server. */
	protected void onNewBody(LivingEntity user) {}

	/**
	 * The user's living body has been put back to a moment without this power, and this data, which the body had until now, is
	 * dropped: takes off it the modifiers this power has put on that no save holds. The saved ones, the health and the effects
	 * are that moment's already, so nothing else may be changed here. By default nothing. Server.
	 */
	protected void onBodyPutBack(LivingEntity user) {}

	/** The hidden vanilla effects this power can give; {@link PassiveEffects} puts them on and takes them off. */
	protected List<Holder<MobEffect>> passiveEffects() {
		return List.of();
	}

	/** The amplifier at which this power gives one of {@link #passiveEffects} at this moment, -1 for not at all. Server. */
	protected int passiveEffectLevel(LivingEntity user, Holder<MobEffect> effect) {
		return -1;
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
	 * Server: this data was read from a save or an archive to take the place of {@code before}, the same type's (never null),
	 * as a rewind does. The user's client keeps its own data meanwhile, so whatever it tells only once, and no save holds, has
	 * to be taken over from there. By default nothing.
	 */
	protected void keepWhatClientTold(PlayerPowerData before) {}

	/**
	 * Removes this type's passive state during a reversible exchange. The type is still held.
	 * {@code nextType} is null when nothing takes its place. The caller has already archived the native data.
	 * Implementations must keep the cleanup reversible through {@link #onReversiblePowerAttached}.
	 */
	public void onReversiblePowerDetached(PlayerPower power, @Nullable PlayerPowerType<?> nextType) {
		onTemporaryPowerSuspended(power, nextType);
	}

	/**
	 * Rebuilds passive state after this data has been installed by a reversible exchange.
	 * {@code previousType} is null when no other type went out for it. This may also rebuild the original
	 * state after a failed exchange. Implementations must restrict changes to reversible passive state.
	 */
	public void onReversiblePowerAttached(PlayerPower power, @Nullable PlayerPowerType<?> previousType) {
		onTemporaryPowerRestored(power, previousType);
	}

	/**
	 * Takes this data's passive state off the entity, for {@link #onReversiblePowerDetached}. This is deliberately separate
	 * from {@link #onPowerCleared}: nothing destructive may run. A temporary power beside this one does not call it, both
	 * stay at work.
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

	/** @deprecated No longer called: a power beside a temporary one has its ordinary {@link #tick}. */
	@Deprecated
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
