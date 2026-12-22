package rotp.core.api.playerpower;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.util.mod.LogOnce;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * Reversible exchanges and temporary conversions of the non-Stand power slot.
 *
 * <p>Temporary conversions keep the previous type's data attached, so its retained cooldowns can advance.
 * A reversible exchange hands the previous type's native data to the caller for storage. The caller owns
 * the archive and is responsible for checking that it belongs to the target before reinstalling it.</p>
 */
public final class PlayerPowerTransitions {
	private static final String TYPE_KEY = "PowerType";
	private static final String DATA_KEY = "PowerData";
	private static final String EMPTY_KEY = "Empty";
	private static volatile List<ExchangeBlocker> exchangeBlockers = List.of();

	private PlayerPowerTransitions() {}

	public interface Registration extends AutoCloseable {
		@Override
		void close();
	}

	private record ExchangeBlocker(ResourceLocation owner, Predicate<LivingEntity> ownsConversion) {}

	/**
	 * Registers an addon-owned temporary conversion that can hold the slot outside the core temporary API,
	 * for example one started from an empty slot. The predicate reads that addon's existing conversion state
	 * on the server thread. It blocks reversible snapshots and exchanges for its targets while the conversion lasts.
	 */
	public static synchronized Registration registerExchangeBlocker(
			ResourceLocation owner, Predicate<LivingEntity> ownsConversion) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(ownsConversion, "ownsConversion");
		if (exchangeBlockers.stream().anyMatch(blocker -> blocker.owner().equals(owner))) {
			throw new IllegalArgumentException("Duplicate PlayerPower exchange blocker: " + owner);
		}
		var blocker = new ExchangeBlocker(owner, ownsConversion);
		var updated = new ArrayList<>(exchangeBlockers);
		updated.add(blocker);
		exchangeBlockers = List.copyOf(updated);
		return () -> unregisterExchangeBlocker(blocker);
	}

	private static synchronized void unregisterExchangeBlocker(ExchangeBlocker removed) {
		exchangeBlockers = exchangeBlockers.stream().filter(blocker -> blocker != removed).toList();
	}

	@ApiStatus.Internal
	public static boolean isExchangeBlocked(LivingEntity user) {
		for (ExchangeBlocker blocker : exchangeBlockers) {
			try {
				if (blocker.ownsConversion().test(user)) {
					return true;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("PlayerPower exchange blocker {} failed for {}",
						blocker.owner(), user.getScoreboardName(), error);
				return true;
			}
		}
		return false;
	}

	/**
	 * Copies the current slot on the server thread. An empty slot is a successful snapshot.
	 * The outer optional is empty when a temporary conversion is active or the snapshot fails.
	 */
	public static Optional<SlotSnapshot> snapshotCurrent(PlayerPower power) {
		return Objects.requireNonNull(power, "power").snapshotReversibleSlot();
	}

	/**
	 * Exchanges the current slot for the registered type's starting data, or for an empty slot when
	 * {@code newType} is null. A successful exchange returns the displaced slot, including an empty slot.
	 * {@code expectedCurrent} is the current type's registry ID, with null matching an empty slot.
	 * A stale expectation, the same type, an active temporary conversion or a failed exchange returns
	 * an empty optional. Call on the server thread.
	 *
	 * <p>This is a server-side mutation primitive. Ability callers must check their targeting rules,
	 * PvP and region permissions, and use {@link PowerEffectImmunity#test} for previews and
	 * {@link PowerEffectImmunity#resolve} at execution with the actual source, intent and
	 * {@link PowerEffectImmunity.Kind#POWER}. Call the exchange after a passing verdict.</p>
	 */
	public static Optional<SlotSnapshot> exchangeFresh(
			PlayerPower power,
			@Nullable ResourceLocation expectedCurrent,
			@Nullable PlayerPowerType<?> newType) {
		return Objects.requireNonNull(power, "power").exchangeReversibleSlot(expectedCurrent, newType, null);
	}

	/**
	 * Exchanges the current slot for a caller-owned archive. Admission follows {@link #exchangeFresh},
	 * except that a same-type archive may replace the current training with the saved training.
	 * Both exchanges rebuild passive effects without running power acquisition.
	 */
	public static Optional<SlotSnapshot> exchangeArchived(
			PlayerPower power,
			@Nullable ResourceLocation expectedCurrent,
			SlotSnapshot archive) {
		Objects.requireNonNull(power, "power");
		Optional<Snapshot> saved = Objects.requireNonNull(archive, "archive").power();
		if (saved.isEmpty()) {
			return exchangeFresh(power, expectedCurrent, null);
		}
		Snapshot snapshot = saved.get();
		PlayerPowerType<?> type = PlayerPowerType.fromId(snapshot.powerTypeId());
		return type != null
				? power.exchangeReversibleSlot(expectedCurrent, type, snapshot.powerDataNbt())
				: Optional.empty();
	}

	/** A detached, persistable copy of one slot, including a slot without a power. */
	public record SlotSnapshot(Optional<Snapshot> power) {
		public SlotSnapshot {
			Objects.requireNonNull(power, "power");
		}

		public static SlotSnapshot empty() {
			return new SlotSnapshot(Optional.empty());
		}

		public static SlotSnapshot of(ResourceLocation powerTypeId, CompoundTag powerDataNbt) {
			return new SlotSnapshot(Optional.of(new Snapshot(powerTypeId, powerDataNbt)));
		}

		@Nullable
		public ResourceLocation powerTypeId() {
			return power.map(Snapshot::powerTypeId).orElse(null);
		}

		public CompoundTag save() {
			if (power.isPresent()) {
				return power.get().save();
			}
			CompoundTag tag = new CompoundTag();
			tag.putBoolean(EMPTY_KEY, true);
			return tag;
		}

		public static Optional<SlotSnapshot> load(CompoundTag tag) {
			if (tag != null && tag.contains(EMPTY_KEY)) {
				return tag.contains(EMPTY_KEY, Tag.TAG_BYTE) && tag.getBoolean(EMPTY_KEY)
						&& !tag.contains(TYPE_KEY) && !tag.contains(DATA_KEY)
						? Optional.of(empty()) : Optional.empty();
			}
			return Snapshot.load(tag).map(snapshot -> new SlotSnapshot(Optional.of(snapshot)));
		}
	}

	/**
	 * Starts a temporary conversion while retaining the original data. Narrow passive-state suspension hooks
	 * bridge differences between 1.16.5 and 1.21.1, and retained built-in cooldowns continue to advance.
	 */
	public static Optional<Snapshot> forceTemporary(
			PlayerPower power,
			PlayerPowerType<?> temporaryType) {
		Objects.requireNonNull(power, "power");
		Objects.requireNonNull(temporaryType, "temporaryType");
		if (power.getUser().level().isClientSide()) {
			return Optional.empty();
		}

		PlayerPowerType<?> previousType = power.getPowerType();
		PowerData previousData = power.getCurTypeData();
		if (previousType == null || previousData == null
				|| previousType == temporaryType) {
			return Optional.empty();
		}

		Snapshot snapshot = new Snapshot(
				previousType.getId(),
				previousData.serializeNBT(
						power.getUser().registryAccess()));
		return power.beginTemporaryTransition(temporaryType)
				? Optional.of(snapshot)
				: Optional.empty();
	}

	public static boolean restoreAfterDeath(
			PlayerPower target,
			PlayerPower temporarySource,
			Snapshot snapshot) {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(temporarySource, "temporarySource");
		Objects.requireNonNull(snapshot, "snapshot");
		if (target.getUser().level().isClientSide()
				|| temporarySource.getUser().level().isClientSide()) {
			return false;
		}
		PlayerPowerType<?> restoredType =
				JojoRegistries.PLAYER_POWER_TYPES_REG.get(
						snapshot.powerTypeId());
		if (restoredType == null) {
			return false;
		}
		PlayerPowerType<?> temporaryType =
				temporarySource.getPowerType();
		CompoundTag retainedDataNbt = snapshot.powerDataNbt();
		try {
			retainedDataNbt = temporarySource
					.serializeRetainedTemporaryData(restoredType)
					.orElse(retainedDataNbt);
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error(
					"Failed to serialize retained PlayerPower {}; using its transition snapshot",
					restoredType.getId(),
					error);
		}
		return target.restoreTemporaryTypeData(
				restoredType,
				retainedDataNbt,
				temporarySource.getLeapCooldown(),
				temporarySource,
				temporaryType);
	}

	/**
	 * Restores the retained type on the same living entity.
	 */
	public static boolean restore(PlayerPower power) {
		Objects.requireNonNull(power, "power");
		return power.endTemporaryTransition();
	}

	public record Snapshot(
			ResourceLocation powerTypeId,
			CompoundTag powerDataNbt) {
		public Snapshot {
			Objects.requireNonNull(powerTypeId, "powerTypeId");
			Objects.requireNonNull(powerDataNbt, "powerDataNbt");
			powerDataNbt = powerDataNbt.copy();
		}

		@Override
		public CompoundTag powerDataNbt() {
			return powerDataNbt.copy();
		}

		public CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			tag.putString(TYPE_KEY, powerTypeId.toString());
			tag.put(DATA_KEY, powerDataNbt.copy());
			return tag;
		}

		public static Optional<Snapshot> load(CompoundTag tag) {
			if (tag == null
					|| !tag.contains(TYPE_KEY, Tag.TAG_STRING)
					|| !tag.contains(DATA_KEY, Tag.TAG_COMPOUND)) {
				return Optional.empty();
			}
			String type = tag.getString(TYPE_KEY);
			ResourceLocation typeId = ResourceLocation.tryParse(type);
			if (typeId == null) {
				LogOnce.warn(JojoMod.getLogger(), type,
						"A stored player power cannot be read and is not given back: \"{}\"", type);
				return Optional.empty();
			}
			return Optional.of(new Snapshot(
					typeId, tag.getCompound(DATA_KEY)));
		}
	}
}
