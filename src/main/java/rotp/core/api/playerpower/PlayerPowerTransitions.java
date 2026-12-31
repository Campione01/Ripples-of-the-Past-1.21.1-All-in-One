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
 * Reversible exchanges and temporary conversions of the powers an entity has beside its Stand.
 *
 * <p>An entity holds any number of them. A temporary conversion adds one for a while and leaves the others at work.
 * A reversible exchange concerns one held type and leaves the others as they are: it hands that type's native data to the
 * caller for storage. The caller owns the archive and is responsible for checking that it belongs to the target before
 * reinstalling it.</p>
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
	 * Copies the main power on the server thread, or the one a view speaks for ({@link PlayerPower#heldPower}). Holding
	 * none is a successful snapshot. The outer optional is empty when a temporary conversion is active or the snapshot fails.
	 */
	public static Optional<SlotSnapshot> snapshotCurrent(PlayerPower power) {
		return Objects.requireNonNull(power, "power").snapshotReversibleSlot();
	}

	/**
	 * Exchanges one held type for the registered type's starting data, or only takes it out when {@code newType} is null.
	 * {@code expectedCurrent} is the registry ID of the held type that goes out, whether or not it is the main one; with
	 * null nothing goes out and the new type comes beside the others. A successful exchange returns what went out, an empty
	 * slot for nothing. The main power stays the main one unless it goes out itself or nothing does.
	 * A type that is not held to go out, one that is held already to come in, an active temporary conversion or a failed
	 * exchange returns an empty optional. Call on the server thread.
	 * From the callbacks PlayerPowerData#onReversiblePowerAttached and #onReversiblePowerDetached a power may give and take
	 * others with PlayerPower#givePower and #takePower; a failed exchange puts all of them back.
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
	 * Exchanges one held type for a caller-owned archive. Admission follows {@link #exchangeFresh},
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

	/**
	 * What a saved PlayerPower held, for whoever gives single powers back out of an earlier save: each with its data, the
	 * main one first, the others in the order they were got. The type of a temporary conversion and types whose mod is not
	 * installed are left out. Saves from before several could be held are read as the one they name.
	 *
	 * @param saved what {@link PlayerPower#serializeNBT} wrote; stays as it is
	 * @return never null, empty for a save without a power
	 */
	public static List<Snapshot> savedPowers(CompoundTag saved) {
		return PlayerPower.savedPowers(Objects.requireNonNull(saved, "saved"));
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
	 * Starts a temporary conversion: the type comes beside the held ones and is the main one until {@link #restore} or
	 * {@link #restoreAfterDeath} takes it away. Nothing else changes. Empty, with nothing done, on a client, for an entity
	 * without a power, for a type it holds already and while another conversion lasts.
	 *
	 * @return the main power of the moment the conversion began, for {@link #restoreAfterDeath}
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

	/**
	 * Ends a conversion as the entity gets its new body: that one holds all the old one held but the temporary type, each as
	 * it was at the death, whatever the settings for keeping powers say. With the same entity for both it is {@link #restore}.
	 * False, with nothing changed, on a client and where no conversion is going on.
	 *
	 * @param snapshot what {@link #forceTemporary} returned
	 */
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
				temporarySource.getTemporaryType();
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

	/** Ends a conversion on the living entity: only the temporary type goes. False where none is going on. */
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
