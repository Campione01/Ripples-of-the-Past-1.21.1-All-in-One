package rotp.core.powersystem.standpower.slots;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Client: the extra Stand slots of the hosts this client tracks, as their slot packets told (Stand, Stand entity, Resolve
 * level). Client thread only. A slot's power holds its host, so the weak keys alone let nobody go: a host drops out as it
 * leaves the level, all of them with the level.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class ClientStandSlots {
	private static final Map<LivingEntity, SlotStandPower[]> SLOTS = new WeakHashMap<>();

	private ClientStandSlots() {}

	@SubscribeEvent
	public static void onHostLeaves(EntityLeaveLevelEvent event) {
		// in a single-player game the server's entities leave on the server's thread
		if (event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity host) {
			SLOTS.remove(host);
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			SLOTS.clear();
		}
	}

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
		if (standEntityId <= 0) {
			StandEntity previous = power.getSummonedStandEntity();
			if (previous != null) {
				EntityStandType.settleStandBeforeForcedUnsummon(previous);
			}
			power.setSummonedStand(null);
		}
		else if (host.level().getEntity(standEntityId) instanceof StandEntity standEntity
				&& standEntity.getStandSlot() == slot && power.getSummonedStand() != standEntity) {
			power.setSummonedStand(standEntity);
		}
		// a Stand entity not here yet binds itself to this slot when its spawn data comes (StandEntity#readSpawnData)
	}
}
