package rotp.core.powersystem.standpower.slots;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

import net.minecraft.world.entity.LivingEntity;

/**
 * Client: the extra Stand slots of the hosts this client tracks, as their slot packets told (Stand, Stand entity, Resolve
 * level). Client thread only; a host that is gone drops out with it.
 */
@ApiStatus.Internal
public final class ClientStandSlots {
	private static final Map<LivingEntity, SlotStandPower[]> SLOTS = new WeakHashMap<>();

	private ClientStandSlots() {}

	@Nullable
	public static SlotStandPower get(LivingEntity host, int slot) {
		SlotStandPower[] slots = SLOTS.get(host);
		return slots != null && slot >= 1 && slot <= slots.length ? slots[slot - 1] : null;
	}

	public static SlotStandPower getOrCreate(LivingEntity host, int slot) {
		SlotStandPower[] slots = SLOTS.computeIfAbsent(host, h -> new SlotStandPower[StandSlotHolder.MAX_EXTRA_SLOTS]);
		if (slots[slot - 1] == null) {
			slots[slot - 1] = new SlotStandPower(host, slot);
		}
		return slots[slot - 1];
	}

	public static void apply(LivingEntity host, int slot, Optional<StandInstance> stand, int standEntityId, int resolveLevel) {
		SlotStandPower power = getOrCreate(host, slot);
		power.setStandInstance(stand);
		StandType type = power.getPowerType();
		if (type != null && power.getPowerTypeData(type) instanceof StandTypePersistentData data) {
			data.setResolveLevel(power, resolveLevel);
		}
	}
}
