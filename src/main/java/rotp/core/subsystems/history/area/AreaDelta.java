package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import rotp.core.subsystems.history.image.EntityImage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Everything one write changes, as it is before and as it is after. The writer works from it, and its saved form is the
 * body of the write's record: enough to finish the write after a crash and to undo it later. Nobody changes a delta once
 * its planner has returned it.
 *
 * @param cells        one entry a chunk
 * @param dataBefore   saved data of block entities the write takes away or replaces, by packed position
 * @param dataAfter    saved data the block entities get that it puts there; a block without any gets an empty one
 * @param ticksBefore  what the changed cells were about to do
 * @param ticksAfter   what they are about to do after the write
 * @param beingsBefore creatures and things that go, as they are
 * @param beingsAfter  creatures and things that come, as they will be
 * @param notUndone    what of all this its undo does not turn back
 */
record AreaDelta(List<ChunkDelta> cells, Long2ObjectMap<CompoundTag> dataBefore, Long2ObjectMap<CompoundTag> dataAfter,
		DueTicks ticksBefore, DueTicks ticksAfter, Map<UUID, EntityImage> beingsBefore,
		Map<UUID, EntityImage> beingsAfter, NotUndone notUndone) {

	int cellCount() {
		int count = 0;
		for (ChunkDelta chunk : cells) {
			count += chunk.size();
		}
		return count;
	}

	boolean isEmpty() {
		return cellCount() == 0 && dataAfter.isEmpty() && beingsBefore.isEmpty() && beingsAfter.isEmpty();
	}

	/** The cells, by packed chunk position. */
	Long2ObjectMap<ChunkDelta> byChunk() {
		Long2ObjectMap<ChunkDelta> byChunk = new Long2ObjectOpenHashMap<>();
		for (ChunkDelta chunk : cells) {
			byChunk.put(chunk.chunk.toLong(), chunk);
		}
		return byChunk;
	}

	/** Every chunk that is saved differently after the write. */
	Set<ChunkPos> chunks() {
		Set<ChunkPos> chunks = new LinkedHashSet<>();
		for (ChunkDelta chunk : cells) {
			chunks.add(chunk.chunk);
		}
		for (long pos : dataAfter.keySet()) {
			chunks.add(new ChunkPos(SectionPos.blockToSectionCoord(BlockPos.getX(pos)),
					SectionPos.blockToSectionCoord(BlockPos.getZ(pos))));
		}
		for (EntityImage image : beingsBefore.values()) {
			chunks.add(new ChunkPos(image.chunk()));
		}
		for (EntityImage image : beingsAfter.values()) {
			chunks.add(new ChunkPos(image.chunk()));
		}
		return chunks;
	}

	/** Whether a block belongs to a region: its middle says so. */
	static boolean isIn(AABB region, BlockPos pos) {
		return region.contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
	}

	/** What of it lies outside a region. Whoever stood in there before the write or after it is in it no more. */
	AreaDelta outside(AABB region) {
		Predicate<BlockPos> stays = pos -> !isIn(region, pos);
		Set<UUID> inside = new HashSet<>();
		for (Map<UUID, EntityImage> beings : List.of(beingsBefore, beingsAfter)) {
			beings.forEach((uuid, image) -> {
				if (region.contains(AreaCopies.position(image))) {
					inside.add(uuid);
				}
			});
		}
		return new AreaDelta(cells.stream().map(part -> part.only(stays)).filter(part -> part.size() > 0).toList(),
				only(dataBefore, stays), only(dataAfter, stays), ticksBefore.only(stays), ticksAfter.only(stays),
				without(beingsBefore, inside), without(beingsAfter, inside),
				new NotUndone(only(notUndone.cells(), stays), without(notUndone.beings(), inside)));
	}

	private static <V> Long2ObjectMap<V> only(Long2ObjectMap<V> byPos, Predicate<BlockPos> wanted) {
		Long2ObjectMap<V> some = new Long2ObjectLinkedOpenHashMap<>();
		for (Long2ObjectMap.Entry<V> entry : byPos.long2ObjectEntrySet()) {
			if (wanted.test(BlockPos.of(entry.getLongKey()))) {
				some.put(entry.getLongKey(), entry.getValue());
			}
		}
		return some;
	}

	private static <V> Map<UUID, V> without(Map<UUID, V> beings, Set<UUID> these) {
		Map<UUID, V> others = new LinkedHashMap<>(beings);
		others.keySet().removeAll(these);
		return others;
	}

	CompoundTag save() {
		CompoundTag saved = new CompoundTag();
		StatePalette palette = new StatePalette();
		ListTag savedCells = new ListTag();
		for (ChunkDelta chunk : cells) {
			savedCells.add(chunk.save(palette));
			saved.putInt("minBuildHeight", chunk.minBuildHeight);
		}
		saved.put("cells", savedCells);
		saved.put("palette", palette.save());
		saved.put("dataBefore", saveData(dataBefore));
		saved.put("dataAfter", saveData(dataAfter));
		saved.put("ticksBefore", ticksBefore.save());
		saved.put("ticksAfter", ticksAfter.save());
		saved.put("beingsBefore", SavedBeings.save(beingsBefore));
		saved.put("beingsAfter", SavedBeings.save(beingsAfter));
		saved.put("notUndone", notUndone.save());
		return saved;
	}

	static AreaDelta load(CompoundTag saved, ResourceKey<Level> dimension, HolderGetter<Block> blocks) {
		BlockState[] states = StatePalette.load(saved.getList("palette", Tag.TAG_COMPOUND), blocks);
		List<ChunkDelta> cells = new ArrayList<>();
		for (Tag chunk : saved.getList("cells", Tag.TAG_COMPOUND)) {
			cells.add(ChunkDelta.load((CompoundTag) chunk, states, saved.getInt("minBuildHeight")));
		}
		return new AreaDelta(List.copyOf(cells), loadData(saved.getList("dataBefore", Tag.TAG_COMPOUND)),
				loadData(saved.getList("dataAfter", Tag.TAG_COMPOUND)), DueTicks.load(saved.getCompound("ticksBefore")),
				DueTicks.load(saved.getCompound("ticksAfter")),
				SavedBeings.load(saved.getList("beingsBefore", Tag.TAG_COMPOUND), dimension),
				SavedBeings.load(saved.getList("beingsAfter", Tag.TAG_COMPOUND), dimension),
				NotUndone.load(saved.getCompound("notUndone")));
	}

	private static ListTag saveData(Long2ObjectMap<CompoundTag> data) {
		ListTag saved = new ListTag();
		for (Long2ObjectMap.Entry<CompoundTag> entry : data.long2ObjectEntrySet()) {
			CompoundTag tag = new CompoundTag();
			tag.putLong("pos", entry.getLongKey());
			tag.put("data", entry.getValue());
			saved.add(tag);
		}
		return saved;
	}

	private static Long2ObjectMap<CompoundTag> loadData(ListTag saved) {
		Long2ObjectMap<CompoundTag> data = new Long2ObjectLinkedOpenHashMap<>();
		for (int index = 0; index < saved.size(); index++) {
			CompoundTag tag = saved.getCompound(index);
			data.put(tag.getLong("pos"), tag.getCompound("data"));
		}
		return data;
	}
}
