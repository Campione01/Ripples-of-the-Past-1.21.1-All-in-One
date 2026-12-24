package rotp.core.subsystems.history.area;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * What the undo of a write leaves as the write has made it, or everything would be there twice or not at all: a player has
 * been handed what stood there, a creature is back as what it was before, or what fell out of a block is gone and the block
 * is whole. A {@link SecondWriting} reads from it that nobody misses these.
 *
 * @param cells  by packed position
 * @param beings creatures and things the write took away, by their id; also the loose items that came out of what is back,
 *               which no undo brings anyway
 */
record NotUndone(Long2ObjectMap<Held> cells, Map<UUID, Held> beings) {
	static final NotUndone NOTHING = new NotUndone(Long2ObjectMaps.emptyMap(), Map.of());

	/**
	 * Who has it now. Whoever made the write can give it back to the place, anybody else keeps it.
	 *
	 * @param player null if nobody can give it back
	 * @param form   the item in the form they were handed it in, as {@link Things.Thing#form}
	 * @param count  how many of the item it takes
	 */
	record Held(@Nullable UUID player, CompoundTag form, int count) {
		static final Held FOR_GOOD = new Held(null, new CompoundTag(), 0);

		private CompoundTag save() {
			CompoundTag saved = new CompoundTag();
			if (player != null) {
				saved.putUUID("player", player);
				saved.put("form", form);
				saved.putInt("count", count);
			}
			return saved;
		}

		private static Held load(CompoundTag saved) {
			return saved.hasUUID("player") ? new Held(saved.getUUID("player"), saved.getCompound("form"), saved.getInt("count"))
					: FOR_GOOD;
		}
	}

	CompoundTag save() {
		ListTag savedCells = new ListTag();
		for (Long2ObjectMap.Entry<Held> cell : cells.long2ObjectEntrySet()) {
			CompoundTag tag = cell.getValue().save();
			tag.putLong("pos", cell.getLongKey());
			savedCells.add(tag);
		}
		ListTag savedBeings = new ListTag();
		beings.forEach((uuid, held) -> {
			CompoundTag tag = held.save();
			tag.putUUID("uuid", uuid);
			savedBeings.add(tag);
		});
		CompoundTag saved = new CompoundTag();
		saved.put("cells", savedCells);
		saved.put("beings", savedBeings);
		return saved;
	}

	static NotUndone load(CompoundTag saved) {
		Long2ObjectMap<Held> cells = new Long2ObjectLinkedOpenHashMap<>();
		for (Tag cell : saved.getList("cells", Tag.TAG_COMPOUND)) {
			CompoundTag tag = (CompoundTag) cell;
			cells.put(tag.getLong("pos"), Held.load(tag));
		}
		Map<UUID, Held> beings = new LinkedHashMap<>();
		for (Tag being : saved.getList("beings", Tag.TAG_COMPOUND)) {
			CompoundTag tag = (CompoundTag) being;
			beings.put(tag.getUUID("uuid"), Held.load(tag));
		}
		return new NotUndone(cells, beings);
	}
}
