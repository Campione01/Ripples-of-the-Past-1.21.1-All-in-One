package rotp.core.subsystems.creature;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/** Scoreboard names survive a player leaving and eviction from the profile cache. */
public final class CreatureOwnerNames extends SavedData {
	private static final Factory<CreatureOwnerNames> FACTORY = new Factory<>(CreatureOwnerNames::new, CreatureOwnerNames::load);
	private final Map<UUID, String> names = new HashMap<>();

	private static CreatureOwnerNames get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "jojo_ripples_creature_owner_names");
	}

	static void remember(ServerPlayer player) {
		CreatureOwnerNames saved = get(player.serverLevel().getServer());
		String name = player.getScoreboardName();
		if (!name.equals(saved.names.put(player.getUUID(), name))) {
			saved.setDirty();
		}
	}

	@Nullable
	public static String nameOf(MinecraftServer server, UUID id) {
		var cache = server.getProfileCache();
		String cached = cache != null ? cache.get(id).map(GameProfile::getName).orElse(null) : null;
		return cached != null ? cached : get(server).names.get(id);
	}

	private static CreatureOwnerNames load(CompoundTag tag, HolderLookup.Provider registries) {
		CreatureOwnerNames saved = new CreatureOwnerNames();
		CompoundTag entries = tag.getCompound("Players");
		for (String key : entries.getAllKeys()) {
			String name = entries.getString(key);
			if (!name.isEmpty()) {
				try {
					saved.names.put(UUID.fromString(key), name);
				}
				catch (IllegalArgumentException ignored) {}
			}
		}
		return saved;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		CompoundTag entries = new CompoundTag();
		names.forEach((id, name) -> entries.putString(id.toString(), name));
		tag.put("Players", entries);
		return tag;
	}
}
