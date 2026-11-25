package rotp.core.subsystems.creature;

import java.util.HashMap;
import java.util.Map;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * A player's side of creature orders (attachment {@code jojo_ripples:creature_commander}, saved, kept through death):
 * the game time until which each order cools down for him.
 */
@ApiStatus.Internal
public final class CommanderState implements INBTSerializable<CompoundTag> {
	private static final int FORMAT = 1;
	private final Map<ResourceLocation, Long> cooldowns = new HashMap<>();

	public static CommanderState get(Player player) {
		return player.getData(ModDataAttachmentTypes.CREATURE_COMMANDER);
	}

	public long cooldownLeft(ResourceLocation orderId, long now) {
		Long until = cooldowns.get(orderId);
		return until != null && until > now ? until - now : 0L;
	}

	public void startCooldown(ResourceLocation orderId, long now, int ticks) {
		if (ticks > 0) {
			cooldowns.put(orderId, now + ticks);
		}
	}

	public void clearCooldowns() {
		cooldowns.clear();
	}

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag tag = new CompoundTag();
		tag.putInt("V", FORMAT);
		CompoundTag saved = new CompoundTag();
		cooldowns.forEach((id, until) -> saved.putLong(id.toString(), until));
		tag.put("Cooldowns", saved);
		return tag;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
		cooldowns.clear();
		CompoundTag saved = tag.getCompound("Cooldowns");
		for (String key : saved.getAllKeys()) {
			ResourceLocation id = ResourceLocation.tryParse(key);
			if (id != null) {
				cooldowns.put(id, saved.getLong(key));
			}
		}
	}
}
