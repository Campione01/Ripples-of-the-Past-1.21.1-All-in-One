package rotp.core.subsystems.history.area;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaShape;
import rotp.core.api.time.TimeImmunities.Rewinder;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

/**
 * What is known of a note or a write without reading all of its file.
 *
 * @param number      rises with every write of this world, whatever its dimension; zero for a note. A chunk is stamped
 *                    with the number of the last write in it, and the stamp is saved with its blocks
 * @param undoes      for the undo of a write that write's id; null for any other write and for a note
 * @param whole       whether the write took the place back with all that was in it; false for one that brought back what
 *                    was missing and left what the blocks held, and for a note
 * @param chunks      the chunks a write changed something in; empty for a note
 * @param beings      the creatures and things a note holds; empty for a write
 * @param dataVersion the game's own number for the way it saves blocks and creatures
 */
record AreaHeader(AreaEntry entry, long number, @Nullable UUID undoes, boolean whole, List<ChunkPos> chunks,
		Set<UUID> beings, int dataVersion) {
	/** Of this mod's own files, header and body alike; another number than this one cannot be read. */
	private static final int FORMAT = 1;

	UUID id() {
		return entry.label().id();
	}

	/** Whose it is, as the rules about rewinds are told. */
	Rewinder writer() {
		AreaLabel label = entry.label();
		return new Rewinder(label.source(), label.owner());
	}

	static int currentDataVersion() {
		return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
	}

	CompoundTag save() {
		AreaLabel label = entry.label();
		AreaShape shape = entry.shape();
		CompoundTag saved = new CompoundTag();
		saved.putInt("format", FORMAT);
		saved.putInt("dataVersion", dataVersion);
		saved.putUUID("id", label.id());
		saved.putString("source", label.source().toString());
		if (label.owner() != null) {
			saved.putUUID("owner", label.owner());
		}
		saved.put("memo", label.memo());
		saved.putString("dimension", entry.dimension().location().toString());
		saved.putLong("centre", shape.centre().asLong());
		saved.putInt("radiusBlocks", shape.radiusBlocks());
		saved.putInt("upBlocks", shape.upBlocks());
		saved.putInt("downBlocks", shape.downBlocks());
		saved.putLong("gameTime", entry.gameTime());
		saved.putLong("realTimeMillis", entry.realTimeMillis());
		saved.putLong("number", number);
		if (undoes != null) {
			saved.putUUID("undoes", undoes);
		}
		saved.putBoolean("whole", whole);
		saved.putLongArray("chunks", chunks.stream().mapToLong(ChunkPos::toLong).toArray());
		saved.put("beings", SavedBeings.saveIds(beings));
		return saved;
	}

	/** Throws an unchecked exception for anything that is not a whole header of this format. */
	static AreaHeader load(CompoundTag saved) {
		if (saved.getInt("format") != FORMAT) {
			throw new IllegalArgumentException("Format " + saved.getInt("format") + " instead of " + FORMAT);
		}
		AreaLabel label = new AreaLabel(saved.getUUID("id"), ResourceLocation.parse(saved.getString("source")),
				saved.hasUUID("owner") ? saved.getUUID("owner") : null, saved.getCompound("memo"));
		AreaShape shape = new AreaShape(BlockPos.of(saved.getLong("centre")), saved.getInt("radiusBlocks"),
				saved.getInt("upBlocks"), saved.getInt("downBlocks"));
		AreaEntry entry = new AreaEntry(label,
				ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(saved.getString("dimension"))), shape,
				saved.getLong("gameTime"), saved.getLong("realTimeMillis"));
		List<ChunkPos> chunks = java.util.Arrays.stream(saved.getLongArray("chunks")).mapToObj(ChunkPos::new).toList();
		return new AreaHeader(entry, saved.getLong("number"), saved.hasUUID("undoes") ? saved.getUUID("undoes") : null,
				saved.getBoolean("whole"), chunks, SavedBeings.loadIds(saved.getList("beings", Tag.TAG_INT_ARRAY)),
				saved.getInt("dataVersion"));
	}
}
