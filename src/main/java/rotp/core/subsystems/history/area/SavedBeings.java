package rotp.core.subsystems.history.area;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Creatures and things of one place in a file, in their order. */
final class SavedBeings {
	private SavedBeings() {}

	static ListTag save(Map<UUID, EntityImage> beings) {
		ListTag saved = new ListTag();
		beings.forEach((uuid, image) -> {
			CompoundTag tag = new CompoundTag();
			tag.putUUID("uuid", uuid);
			tag.putByteArray("data", image.data().raw());
			tag.putLong("chunk", image.chunk());
			if (image.vehicle() != null) {
				tag.putUUID("vehicle", image.vehicle());
			}
			saved.add(tag);
		});
		return saved;
	}

	static Map<UUID, EntityImage> load(ListTag saved, ResourceKey<Level> dimension) {
		Map<UUID, EntityImage> beings = new LinkedHashMap<>();
		for (int index = 0; index < saved.size(); index++) {
			CompoundTag tag = saved.getCompound(index);
			beings.put(tag.getUUID("uuid"), new EntityImage(TagBytes.ofRaw(tag.getByteArray("data")), dimension,
					tag.hasUUID("vehicle") ? tag.getUUID("vehicle") : null, tag.getLong("chunk")));
		}
		return beings;
	}

	static ListTag saveIds(Collection<UUID> uuids) {
		ListTag saved = new ListTag();
		for (UUID uuid : uuids) {
			saved.add(NbtUtils.createUUID(uuid));
		}
		return saved;
	}

	static Set<UUID> loadIds(ListTag saved) {
		Set<UUID> uuids = new LinkedHashSet<>();
		for (Tag uuid : saved) {
			uuids.add(NbtUtils.loadUUID(uuid));
		}
		return uuids;
	}
}
