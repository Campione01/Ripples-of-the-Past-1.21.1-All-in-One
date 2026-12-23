package rotp.core.subsystems.history.area;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.time.TimeImmunities;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

/**
 * A place as it was noted: what each cell held, what those blocks held and were about to do, and who lived there.
 * Nobody changes it once it is made.
 *
 * @param states    by the numbers in {@code cells}; null where the note says nothing or the block's mod is gone
 * @param cells     one number for each cell of the layout
 * @param blockData saved data of block entities, by packed position
 * @param beings    creatures and things that belong to the place; see {@link #belongsHere}
 */
record NoteBody(AreaLayout layout, BlockState[] states, char[] cells, Long2ObjectMap<TagBytes> blockData, DueTicks ticks,
		Map<UUID, EntityImage> beings) {
	/** Asked where an animal or a monster would disappear by itself with nobody near. */
	private static final double NOBODY_NEAR = Double.MAX_VALUE;

	// ---- noting

	static NoteBody read(AreaChunks chunks, AreaShape shape) {
		ServerLevel level = chunks.level;
		long now = level.getGameTime();
		AreaLayout layout = new AreaLayout(shape, Math.max(shape.minY(), level.getMinBuildHeight()),
				Math.min(shape.maxY(), level.getMaxBuildHeight() - 1));
		StateTraits traits = new StateTraits();
		StatePalette palette = new StatePalette();
		char air = (char) palette.number(Blocks.AIR.defaultBlockState());
		char[] cells = new char[layout.size()];
		// a block whose contents cannot be copied is left out whole: the note says nothing about it
		LongSet leftOut = new LongOpenHashSet();
		Long2ObjectMap<TagBytes> blockData = new Long2ObjectLinkedOpenHashMap<>();
		for (LevelChunk chunk : chunks.all()) {
			for (BlockPos pos : chunk.getBlockEntitiesPos()) {
				if (!shape.contains(pos)) {
					continue;
				}
				CompoundTag copy = AreaCopies.takeForNote(chunk, pos);
				if (copy != null) {
					blockData.put(pos.asLong(), TagBytes.of(copy));
				}
				else {
					leftOut.add(pos.asLong());
				}
			}
		}
		for (int index = 0; index < layout.chunks.size(); index++) {
			ChunkPos pos = layout.chunks.get(index);
			LevelChunk chunk = chunks.at(pos);
			int[] columns = layout.columns(index);
			int number = layout.firstCell(index);
			for (int y = layout.minY; y <= layout.maxY; y++) {
				LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
				if (section.hasOnlyAir()) {
					Arrays.fill(cells, number, number + columns.length, air);
					number += columns.length;
					continue;
				}
				for (int column : columns) {
					BlockState state = section.getBlockState(column & 15, y & 15, column >> 4);
					if (state.isAir()) {
						cells[number++] = air;
						continue;
					}
					BlockPos block = new BlockPos(pos.getBlockX(column & 15), y, pos.getBlockZ(column >> 4));
					StateTraits.Traits known = traits.of(state);
					if (known.untouchable() || TimeImmunities.exemptFromRewind(level, block, now)
							|| state.hasBlockEntity() && leftOut.contains(block.asLong())) {
						leftOut.add(block.asLong());
						blockData.remove(block.asLong());
						cells[number++] = StatePalette.NOTHING;
						continue;
					}
					int stateNumber = palette.number(known.atRest());
					if (stateNumber > Character.MAX_VALUE) {
						throw new IllegalStateException("More block states than a note can number");
					}
					cells[number++] = (char) stateNumber;
				}
			}
		}
		Predicate<BlockPos> noted = pos -> shape.contains(pos) && !leftOut.contains(pos.asLong());
		Map<UUID, EntityImage> beings = new LinkedHashMap<>();
		chunks.forEachEntity(entity -> {
			if (shape.contains(entity.blockPosition()) && belongsHere(entity)
					&& !TimeImmunities.exemptFromRewind(entity, now)) {
				EntityImage image = AreaCopies.takeForNote(entity);
				if (image != null) {
					beings.put(entity.getUUID(), image);
				}
			}
		});
		return new NoteBody(layout, palette.states(), cells, blockData, DueTicks.read(level, chunks.all(), noted), beings);
	}

	/**
	 * Whether a creature or thing belongs to the place it stands in: those the game itself keeps there with nobody near,
	 * and what was set up. Not players, not monsters that come and go, not loose items or shots. The dragon belongs to
	 * its fight, which is no place's.
	 */
	private static boolean belongsHere(Entity entity) {
		if (!EntityImages.concerns(entity) || !entity.isAlive() || entity instanceof EnderDragon) {
			return false;
		}
		if (entity instanceof Mob mob) {
			return mob.isPersistenceRequired() || mob.requiresCustomPersistence() || !mob.removeWhenFarAway(NOBODY_NEAR)
					|| mob.getType().is(Tags.EntityTypes.BOSSES);
		}
		return entity instanceof LivingEntity || entity instanceof HangingEntity || entity instanceof VehicleEntity
				|| entity instanceof EndCrystal || entity instanceof Display || entity instanceof Interaction;
	}

	// ---- writing it back

	/**
	 * What is still there is left, what is gone comes back.
	 *
	 * @param gameTime when the place was noted
	 * @param died     whether one of its creatures and things is known to have died since
	 * @param without  what an earlier try of the same write was refused
	 */
	AreaChange plan(AreaChunks chunks, AreaShape shape, long gameTime, Predicate<UUID> died, AreaRules rules,
			NotTaken without, boolean forWrite) {
		ServerLevel level = chunks.level;
		StateTraits traits = new StateTraits();
		LongSet unknown = new LongOpenHashSet();
		AreaPlanner planner = new AreaPlanner(chunks, rules, gameTime,
				pos -> shape.contains(pos) && pos.getY() >= layout.minY && pos.getY() <= layout.maxY
						&& !unknown.contains(pos.asLong()), this::dataAt, without, forWrite);
		for (int index = 0; index < layout.chunks.size(); index++) {
			ChunkPos pos = layout.chunks.get(index);
			LevelChunk chunk = chunks.at(pos);
			int[] columns = layout.columns(index);
			int number = layout.firstCell(index);
			for (int y = layout.minY; y <= layout.maxY; y++) {
				if (level.isOutsideBuildHeight(y)) {
					number += columns.length;
					continue;
				}
				LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
				for (int column : columns) {
					char noted = cells[number++];
					BlockState becomes = states[noted];
					BlockState now = section.getBlockState(column & 15, y & 15, column >> 4);
					if (becomes == now || becomes != null && (becomes.isAir() && now.isAir()
							|| becomes == traits.of(now).atRest())) {
						continue;
					}
					BlockPos block = new BlockPos(pos.getBlockX(column & 15), y, pos.getBlockZ(column >> 4));
					if (becomes != null) {
						planner.want(chunk, block, now, becomes);
						continue;
					}
					unknown.add(block.asLong());
					if (noted != StatePalette.NOTHING) {
						planner.blocksUnknown++;
					}
				}
			}
		}
		bringBack(chunks, gameTime, died, without, planner);
		return planner.finish(ticks);
	}

	/** Null if the block held nothing of its own. */
	@Nullable
	private CompoundTag dataAt(BlockPos pos) {
		TagBytes data = blockData.get(pos.asLong());
		return data != null ? data.decode() : null;
	}

	private void bringBack(AreaChunks chunks, long gameTime, Predicate<UUID> died, NotTaken without, AreaPlanner planner) {
		ServerLevel level = chunks.level;
		Map<UUID, EntityImage> coming = new LinkedHashMap<>();
		beings.forEach((uuid, noted) -> {
			Entity present = NotedBeings.find(level.getServer(), uuid);
			// a body that lies dying is not gone yet; it makes room for the one who comes back
			boolean dying = present != null && !present.isAlive() && present.level() == level;
			if (!dying && (present != null || !died.test(uuid)) || TimeImmunities.exemptFromRewind(level, uuid, gameTime)) {
				return;
			}
			// it may lie outside the place; its chunk is written too then
			EntityImage body = dying && chunks.of(present.blockPosition()) != null ? AreaCopies.take(present) : null;
			EntityImage comes = without.contains(uuid) || dying && body == null ? null : AreaCopies.returning(level, noted);
			if (comes == null) {
				planner.beingsLeft++;
				return;
			}
			if (dying) {
				planner.take(uuid, body);
			}
			coming.put(uuid, comes);
		});
		coming.forEach((uuid, image) -> planner.bring(uuid, ridesStill(level, image, coming) ? image
				: new EntityImage(image.data(), image.dimension(), null, image.chunk())));
	}

	/** A rider who comes back mounts what comes back with them or still stands where they sat, and nothing far away. */
	private static boolean ridesStill(ServerLevel level, EntityImage rider, Map<UUID, EntityImage> coming) {
		if (rider.vehicle() == null || coming.containsKey(rider.vehicle())) {
			return true;
		}
		Entity vehicle = level.getEntity(rider.vehicle());
		ListTag pos = rider.data().decode().getList("Pos", Tag.TAG_DOUBLE);
		return vehicle != null && vehicle.isAlive()
				&& vehicle.position().distanceToSqr(new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2))) < 4.0;
	}

	// ---- its file

	CompoundTag save() {
		CompoundTag saved = new CompoundTag();
		saved.putInt("minY", layout.minY);
		saved.putInt("maxY", layout.maxY);
		StatePalette palette = new StatePalette();
		for (int number = 1; number < states.length; number++) {
			palette.number(states[number]);
		}
		saved.put("palette", palette.save());
		ByteBuffer bytes = ByteBuffer.allocate(cells.length * Character.BYTES);
		bytes.asCharBuffer().put(cells);
		saved.putByteArray("cells", bytes.array());
		ListTag data = new ListTag();
		for (Long2ObjectMap.Entry<TagBytes> entry : blockData.long2ObjectEntrySet()) {
			CompoundTag tag = new CompoundTag();
			tag.putLong("pos", entry.getLongKey());
			tag.putByteArray("data", entry.getValue().raw());
			data.add(tag);
		}
		saved.put("blockData", data);
		saved.put("ticks", ticks.save());
		saved.put("beings", SavedBeings.save(beings));
		return saved;
	}

	static NoteBody load(CompoundTag saved, AreaShape shape, ResourceKey<Level> dimension, HolderGetter<Block> blocks) {
		AreaLayout layout = new AreaLayout(shape, saved.getInt("minY"), saved.getInt("maxY"));
		byte[] bytes = saved.getByteArray("cells");
		if (bytes.length != layout.size() * Character.BYTES) {
			throw new IllegalArgumentException(bytes.length + " bytes for " + layout.size() + " cells");
		}
		char[] cells = new char[layout.size()];
		ByteBuffer.wrap(bytes).asCharBuffer().get(cells);
		Long2ObjectMap<TagBytes> blockData = new Long2ObjectLinkedOpenHashMap<>();
		for (Tag element : saved.getList("blockData", Tag.TAG_COMPOUND)) {
			CompoundTag tag = (CompoundTag) element;
			blockData.put(tag.getLong("pos"), TagBytes.ofRaw(tag.getByteArray("data")));
		}
		return new NoteBody(layout, StatePalette.load(saved.getList("palette", Tag.TAG_COMPOUND), blocks), cells, blockData,
				DueTicks.load(saved.getCompound("ticks")),
				SavedBeings.load(saved.getList("beings", Tag.TAG_COMPOUND), dimension));
	}
}
