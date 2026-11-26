package rotp.core.subsystems.creature;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.BirthOrder;
import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * A player's side of creature orders (attachment {@code jojo_ripples:creature_commander}, saved, kept through death):
 * the game time until which each order cools down for him, and the birth orders he picked for each profile.
 */
@ApiStatus.Internal
public final class CommanderState implements INBTSerializable<CompoundTag> {
	private static final int FORMAT = 1;
	/** More than any profile's birth slots; what a save holds beyond it is dropped. */
	public static final int MAX_PRESET = 4;
	private final Map<ResourceLocation, Long> cooldowns = new HashMap<>();
	private final Map<ResourceLocation, List<BirthOrder>> presets = new HashMap<>();
	private static final long NEVER = Long.MIN_VALUE;
	// not saved: his squad (CreatureSquads), while he is online
	private final Set<UUID> squad = new LinkedHashSet<>();
	// not saved: when his follower panel last had its rows built
	private long lastPanelAsk = NEVER;
	@Nullable private UUID panelAim;
	private long panelAimAt = NEVER;

	public static CommanderState get(Player player) {
		return player.getData(ModDataAttachmentTypes.CREATURE_COMMANDER);
	}

	/** His squad's creatures by UUID, in the order he picked them (not saved). */
	public Set<UUID> squad() {
		return squad;
	}

	/** Whether his follower panel may have rows built now (at most once in {@code interval} ticks); counts the ask. */
	public boolean askPanel(long now, int interval) {
		if (lastPanelAsk != NEVER && now >= lastPanelAsk && now - lastPanelAsk < interval) {
			return false;
		}
		lastPanelAsk = now;
		return true;
	}

	public void setPanelAim(@Nullable UUID entity, long now) {
		panelAim = entity;
		panelAimAt = now;
	}

	@Nullable
	public UUID panelAim(long now) {
		return now >= panelAimAt ? panelAim : null;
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

	/** The birth orders he picked for this profile, none when he picked none. */
	public List<BirthOrder> presets(ResourceLocation profile) {
		return presets.getOrDefault(profile, List.of());
	}

	public void setPresets(ResourceLocation profile, List<BirthOrder> orders) {
		if (orders.isEmpty()) {
			presets.remove(profile);
		}
		else {
			presets.put(profile, List.copyOf(orders.subList(0, Math.min(orders.size(), MAX_PRESET))));
		}
	}

	public Map<ResourceLocation, List<BirthOrder>> allPresets() {
		return Map.copyOf(presets);
	}

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag tag = new CompoundTag();
		tag.putInt("V", FORMAT);
		CompoundTag saved = new CompoundTag();
		cooldowns.forEach((id, until) -> saved.putLong(id.toString(), until));
		tag.put("Cooldowns", saved);
		CompoundTag savedPresets = new CompoundTag();
		presets.forEach((profile, orders) -> {
			ListTag list = new ListTag();
			orders.forEach(order -> list.add(order.save()));
			savedPresets.put(profile.toString(), list);
		});
		tag.put("Presets", savedPresets);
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
		presets.clear();
		CompoundTag savedPresets = tag.getCompound("Presets");
		for (String key : savedPresets.getAllKeys()) {
			ResourceLocation profile = ResourceLocation.tryParse(key);
			if (profile == null) {
				continue;
			}
			List<BirthOrder> orders = new ArrayList<>();
			ListTag list = savedPresets.getList(key, Tag.TAG_COMPOUND);
			for (int i = 0; i < list.size() && orders.size() < MAX_PRESET; i++) {
				BirthOrder order = BirthOrder.load(list.getCompound(i));
				if (order != null) {
					orders.add(order);
				}
			}
			setPresets(profile, orders);
		}
	}
}
