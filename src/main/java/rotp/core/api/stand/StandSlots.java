package rotp.core.api.stand;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.slots.ClientStandSlots;
import rotp.core.powersystem.standpower.slots.StandSlotHolder;
import rotp.core.powersystem.standpower.slots.StandSlotScope;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Extra Stand slots: an opt-in capability an add-on enables per entity. Nothing has extra slots unless an add-on enables
 * them, and players never do (v1). Slot 0 is the entity's ordinary Stand power, untouched; slots 1..n are Stand powers
 * whose user is the host, so every rule that asks for a Stand user sees the host. All slots of a host share slot 0's
 * progression (StandProgression), so no two slots of one host hold the same Stand identity.
 *
 * <p>Change a slot's Stand with StandPowerTransitions on {@link #power}: insert, extract, clear, replace (fullReset is
 * refused for an extra slot); their queries name the slot.</p>
 */
public final class StandSlots {
	public static final int MAX_EXTRA_SLOTS = StandSlotHolder.MAX_EXTRA_SLOTS;

	private StandSlots() {}

	/**
	 * Server: gives the host this many extra slots (1 to 7), saved with it. Refused for a player, for a host another owner
	 * enabled, and for fewer slots than the highest one holding a Stand. The same owner may change the count.
	 */
	public static boolean enable(LivingEntity host, ResourceLocation owner, int extraSlots) {
		Objects.requireNonNull(host, "host");
		Objects.requireNonNull(owner, "owner");
		if (host instanceof Player || host.level().isClientSide() || extraSlots < 1 || extraSlots > MAX_EXTRA_SLOTS) {
			return false;
		}
		StandSlotHolder existing = holder(host);
		if (existing != null && existing.capacity() > 0
				&& (!owner.equals(existing.getOwner()) || existing.holdsFrom(extraSlots + 1))) {
			return false;
		}
		host.getData(ModDataAttachmentTypes.STAND_SLOTS.get()).enable(owner, extraSlots);
		return true;
	}

	/** Server: takes the extra slots away; only their owner, and only while every extra slot is empty. */
	public static boolean disable(LivingEntity host, ResourceLocation owner) {
		StandSlotHolder holder = holder(host);
		if (holder == null || host.level().isClientSide() || holder.capacity() == 0 || !owner.equals(holder.getOwner())
				|| holder.holdsFrom(1)) {
			return false;
		}
		holder.disable();
		host.removeData(ModDataAttachmentTypes.STAND_SLOTS.get());
		return true;
	}

	/** The number of extra slots; 0 when none were enabled. */
	public static int extraSlots(LivingEntity host) {
		StandSlotHolder holder = holder(host);
		return holder != null ? holder.capacity() : 0;
	}

	/**
	 * Slot 0 is the host's ordinary Stand power (null if it has none yet); an extra slot it does not have is null. On a
	 * client, an extra slot is what the host's slot packets told.
	 */
	@Nullable
	public static StandPower power(LivingEntity host, int slot) {
		if (slot == 0) {
			return basePower(host);
		}
		if (host.level().isClientSide()) {
			return ClientStandSlots.get(host, slot);
		}
		StandSlotHolder holder = holder(host);
		return holder != null ? holder.slot(slot) : null;
	}

	/** Slot 0 first, then every extra slot. */
	public static List<StandPower> powers(LivingEntity host) {
		List<StandPower> powers = new ArrayList<>();
		StandPower base = basePower(host);
		if (base != null) {
			powers.add(base);
		}
		int capacity = extraSlots(host);
		for (int k = 1; k <= capacity; k++) {
			StandPower power = power(host, k);
			if (power != null) {
				powers.add(power);
			}
		}
		return powers;
	}

	/** 0 for an ordinary Stand power. */
	public static int slotOf(StandPower power) {
		return power.getSlot();
	}

	/** The first extra slot that holds no Stand. */
	public static OptionalInt freeSlot(LivingEntity host) {
		int capacity = extraSlots(host);
		for (int k = 1; k <= capacity; k++) {
			StandPower power = power(host, k);
			if (power != null && power.getStandInstance().isEmpty()) {
				return OptionalInt.of(k);
			}
		}
		return OptionalInt.empty();
	}

	/** Whether any slot of the host, slot 0 included, holds a Stand that exists. */
	public static boolean holdsAnyStand(LivingEntity host) {
		StandPower base = basePower(host);
		return base != null && base.hasPower() || holdsExtraStand(host);
	}

	/** Whether an extra slot of the host holds a Stand that exists. */
	public static boolean holdsExtraStand(LivingEntity host) {
		StandSlotHolder holder = holder(host);
		return holder != null && holder.holdsAnyStand();
	}

	/**
	 * Server: summons the Stand of that slot as its user's summon key does, in that slot. False when the slot holds no Stand
	 * that exists, its Stand is out already, or the summon was refused.
	 */
	public static boolean summon(LivingEntity host, int slot) {
		StandPower power = host.level().isClientSide() ? null : power(host, slot);
		StandType type = power != null ? power.getPowerType() : null;
		if (type == null || !power.hasPower() || power.isSummoned()) {
			return false;
		}
		return inSlot(host, slot, () -> type.onTrySummon(host, power) && type.summon(host, power));
	}

	/** Server: puts the Stand of that slot away at once, in that slot. */
	public static void unsummon(LivingEntity host, int slot) {
		StandPower power = host.level().isClientSide() ? null : power(host, slot);
		StandType type = power != null ? power.getPowerType() : null;
		if (type != null && power.isSummoned()) {
			inSlot(host, slot, () -> {
				type.forceUnsummon(host, power);
				return null;
			});
		}
	}

	/** Server: puts away the Stands of every slot, the extra ones first. */
	public static void unsummonAll(LivingEntity host) {
		for (int k = extraSlots(host); k >= 0; k--) {
			unsummon(host, k);
		}
	}

	/**
	 * Runs the work as code of that slot: PowerClass.STAND answers the slot's power for the host meanwhile (StandPower.get,
	 * an ability's own lookups). Slot 0 runs it as the ordinary power, even inside another slot's work.
	 */
	public static <T> T inSlot(LivingEntity host, int slot, Supplier<T> work) {
		StandPower power = power(host, slot);
		if (power == null) {
			throw new IllegalArgumentException("No Stand slot " + slot + " on " + host);
		}
		return StandSlotScope.call(host, power, work);
	}

	/**
	 * Server: a mob's press of an ability of that slot's Stand, run in that slot (AbilityInput#keyPressMob), so the ability
	 * finds the slot's Stand. v1: an extra slot takes only the abilities its Stand entity performs, by a click, because the
	 * user-side action component and the held keys are the host's, one for all its slots. Null when refused.
	 */
	@Nullable
	public static HeldInputEntry press(LivingEntity host, int slot, Ability ability, FriendlyByteBuf extra,
			InputMethod method) {
		if (host.level().isClientSide() || ability == null || power(host, slot) == null) {
			return null;
		}
		if (slot > 0 && (!(ability instanceof StandEntityAbility) || method != InputMethod.CLICK)) {
			return null;
		}
		return inSlot(host, slot, () -> AbilityInput.keyPressMob(ability, host, extra, method));
	}

	/**
	 * Server: the gap between two Stands of the host's formation, in blocks (0.25 to 2, default 0.5): Stands with the same
	 * offset stand the widest of them plus the gap apart across the host's facing, in alternating lanes.
	 */
	public static void setSpacing(LivingEntity host, float gap) {
		StandSlotHolder holder = holder(host);
		if (holder != null && !host.level().isClientSide()) {
			holder.setGap(gap);
		}
	}

	/** The host's ordinary Stand power, whatever slot's code is running; null when it has none yet. */
	@Nullable
	public static StandPower basePower(@Nullable LivingEntity host) {
		return host != null ? host.getExistingData(ModDataAttachmentTypes.STAND_POWER.get()).orElse(null) : null;
	}

	@Nullable
	private static StandSlotHolder holder(@Nullable LivingEntity host) {
		return host != null ? host.getExistingData(ModDataAttachmentTypes.STAND_SLOTS.get()).orElse(null) : null;
	}
}
