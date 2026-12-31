package rotp.core.subsystems.history.area;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongPredicate;
import java.util.function.ToLongFunction;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import rotp.core.api.history.AreaShape;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.ReadFromData;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Which creatures and things came into being, arrived, left or ended in the remembered chunks, who of them went on as
 * somebody else, and what players made, in the order it happened. Two moments alone cannot tell somebody born in a place
 * from somebody who walked in, nor a death from a departure. Walking about inside loaded chunks is no event. Of players
 * only what they made and where they set blocks is a part of it.
 */
final class ComingsAndGoings {
	/** Of each kind of row, about. */
	private static final int BYTES_PER_ROW = 144;

	enum What {
		/** New to the world: born, dropped, shot, placed. */
		BEGAN,
		/** Read with its chunk, come from another dimension, or out of data somebody carried: it existed before. */
		ARRIVED,
		/** Killed, used up, picked up, broken or turned into something else. */
		ENDED,
		/** Stored with its chunk, or gone to another dimension: it still exists. */
		LEFT
	}

	/**
	 * @param tick in the trail's own count
	 * @param at   the block they stood in, packed
	 * @param kept for one who ended, the data attachments a rewind leaves alone, as they were last; null for none
	 * @param made for a loose item that began, a copy of its stack; null if it was there before: thrown by somebody, let
	 *             fall by a player who died, or spilled by the container it was in
	 * @param from who it fell from as they died, or whose hands it left; null if from nobody
	 */
	record Event(long tick, ResourceKey<Level> dimension, UUID uuid, What what, long at, @Nullable TagBytes kept,
			@Nullable ItemStack made, @Nullable UUID from) {}

	/** What happened to somebody after a moment. */
	record Since(Event first, Event last) {}

	/**
	 * Somebody went on as somebody else: turned into another creature, or a bee into a hive or out of one.
	 *
	 * @param from null for one who comes out of a hive
	 * @param into null for one who goes into a hive
	 * @param hive where the hive stands, packed; only with a bee
	 * @param bee  what the hive keeps of them, the only thing it knows them by; null for one who was turned
	 */
	record Change(long tick, ResourceKey<Level> dimension, @Nullable UUID from, @Nullable UUID into, long hive,
			@Nullable CustomData bee) {}

	/** A player gave some stacks away for others that were made of them, or that a trader had. */
	record Exchange(long tick, ResourceKey<Level> dimension, UUID player, long at, List<ItemStack> got,
			List<ItemStack> given) {}

	/**
	 * A player set a block with their own hands.
	 *
	 * @param used one of the item it was made of and that they have no longer; null for another part of the same block
	 */
	record Placed(long tick, ResourceKey<Level> dimension, UUID player, long at, @Nullable ItemStack used) {}

	/**
	 * A write took a place back to an earlier tick, and some players with it. What has happened in the place since then and
	 * what these players have done is undone.
	 *
	 * @param to the place is again what it was at the end of this tick
	 */
	private record WentBack(long tick, ResourceKey<Level> dimension, long to, AreaShape shape, Set<UUID> players) {
		private boolean undid(long then) {
			return to < then && then <= tick;
		}
	}

	private final ArrayDeque<Event> events = new ArrayDeque<>();
	private final ArrayDeque<Change> changes = new ArrayDeque<>();
	private final ArrayDeque<Exchange> exchanges = new ArrayDeque<>();
	private final ArrayDeque<Placed> placed = new ArrayDeque<>();
	private final ArrayDeque<WentBack> wentBack = new ArrayDeque<>();
	/** Who existed before and will join before the tick is over: out of another dimension, or let out by a write. */
	private final Set<UUID> underway = new HashSet<>();
	/** By the id of a loose item that joins in this tick, who it fell from. */
	private final Map<UUID, Entity> droppedBy = new HashMap<>();

	// ---- what the hooks report

	/**
	 * @param ownWork whether the history put it there: for a later rewind it began then, whatever it had been before
	 * @param covered whether a chunk of the entity's level is remembered, by its packed position
	 */
	void joined(long tick, Entity entity, boolean fromDisk, boolean ownWork, LongPredicate covered) {
		if (!EntityImages.concerns(entity)) {
			return;
		}
		boolean arrives = underway.remove(entity.getUUID()) || fromDisk
				|| !ownWork && ((ReadFromData) entity).jojo_ripples$hasReadItsId();
		boolean isNewItem = !arrives && !ownWork && entity instanceof ItemEntity item && item.getOwner() == null
				&& !(droppedBy.get(item.getUUID()) instanceof Player) && !isSpilled(item);
		add(tick, entity, arrives ? What.ARRIVED : What.BEGAN, null, isNewItem ? ((ItemEntity) entity).getItem().copy() : null,
				covered);
	}

	/** A container that goes drops what it held while it is still on record in a cell that is no longer its own. */
	private static boolean isSpilled(ItemEntity item) {
		BlockPos pos = item.blockPosition();
		LevelChunk chunk = item.level().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		BlockEntity container = chunk != null ? chunk.getBlockEntities().get(pos) : null;
		return container != null && !container.getType().isValid(chunk.getBlockState(pos));
	}

	/** These items are about to fall from somebody who dies, or out of a player's hands. */
	void dropped(Entity from, Collection<ItemEntity> items) {
		items.forEach(item -> droppedBy.put(item.getUUID(), from));
	}

	/** What these creatures were in or on goes back without them; they are about to join. */
	void letOut(Set<UUID> creatures) {
		underway.addAll(creatures);
	}

	void left(long tick, Entity entity, LongPredicate covered) {
		if (!EntityImages.concerns(entity)) {
			return;
		}
		Entity.RemovalReason reason = entity.getRemovalReason();
		if (reason == Entity.RemovalReason.CHANGED_DIMENSION) {
			underway.add(entity.getUUID());
		}
		if (reason != Entity.RemovalReason.KILLED && reason != Entity.RemovalReason.DISCARDED) {
			add(tick, entity, What.LEFT, null, null, covered);
			return;
		}
		CompoundTag kept = AttachmentHistory.sampleKeptEntityData(entity);
		add(tick, entity, What.ENDED, kept != null ? TagBytes.of(kept) : null, null, covered);
	}

	private void add(long tick, Entity entity, What what, @Nullable TagBytes kept, @Nullable ItemStack made,
			LongPredicate covered) {
		BlockPos pos = TrailMoment.standsAt(entity);
		if (covered.test(ChunkPos.asLong(pos))) {
			Entity from = droppedBy.get(entity.getUUID());
			events.add(new Event(tick, entity.level().dimension(), entity.getUUID(), what, pos.asLong(), kept, made,
					from != null ? from.getUUID() : null));
		}
	}

	void turned(long tick, Entity from, Entity into) {
		changes.add(new Change(tick, from.level().dimension(), from.getUUID(), into.getUUID(), 0L, null));
	}

	/** The turned body ended where it was, which may be another dimension than the one the old body is in again. */
	void turnedBack(long tick, UUID former, Entity into) {
		Set<ResourceKey<Level>> dimensions = new HashSet<>();
		dimensions.add(into.level().dimension());
		events.stream().filter(event -> event.uuid().equals(former)).forEach(event -> dimensions.add(event.dimension()));
		dimensions.forEach(dimension -> changes.add(new Change(tick, dimension, former, into.getUUID(), 0L, null)));
	}

	void wentIntoHive(long tick, ResourceKey<Level> dimension, BlockPos hive, Entity bee, CustomData data) {
		changes.add(new Change(tick, dimension, bee.getUUID(), null, hive.asLong(), data));
	}

	void cameOutOfHive(long tick, ResourceKey<Level> dimension, BlockPos hive, Entity bee, CustomData data) {
		changes.add(new Change(tick, dimension, null, bee.getUUID(), hive.asLong(), data));
	}

	void exchanged(long tick, Entity player, List<ItemStack> got, List<ItemStack> given) {
		exchanges.add(new Exchange(tick, player.level().dimension(), player.getUUID(), player.blockPosition().asLong(), got,
				given));
	}

	void placed(long tick, Entity player, BlockPos pos, @Nullable ItemStack used) {
		placed.add(new Placed(tick, player.level().dimension(), player.getUUID(), pos.asLong(), used));
	}

	/** @param to see {@link WentBack} */
	void wentBack(long tick, ResourceKey<Level> dimension, long to, AreaShape shape, Set<UUID> players) {
		wentBack.add(new WentBack(tick, dimension, to, shape, players));
	}

	// ---- looking back

	/** Whether a write has undone since what happened in this cell at a tick. Asked for each of many cells. */
	boolean isUndone(ResourceKey<Level> dimension, long at, long tick) {
		for (WentBack write : wentBack) {
			if (write.undid(tick) && write.dimension().equals(dimension) && write.shape().contains(BlockPos.of(at))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a write has undone since what a player did at a tick, wherever that was.
	 *
	 * @param notBefore only a write counts that put them back to the end of this tick or a later one
	 */
	boolean isUndone(UUID player, long tick, long notBefore) {
		return wentBack.stream().anyMatch(write -> write.undid(tick) && write.to() >= notBefore
				&& write.players().contains(player));
	}

	/** Everything that happened to somebody after the end of this tick, by their id; what a failed write did to them too. */
	Map<UUID, Since> after(ResourceKey<Level> dimension, long tick) {
		Map<UUID, Since> since = new HashMap<>();
		for (Event event : events) {
			if (event.tick() > tick && event.dimension().equals(dimension)) {
				since.merge(event.uuid(), new Since(event, event), (known, next) -> new Since(known.first(), next.last()));
			}
		}
		return since;
	}

	/** The loose items that came into being after the end of this tick, whatever has become of them. */
	List<Event> madeAfter(ResourceKey<Level> dimension, long tick) {
		return events.stream()
				.filter(event -> event.made() != null && event.tick() > tick && event.dimension().equals(dimension)).toList();
	}

	List<Change> changesAfter(ResourceKey<Level> dimension, long tick) {
		return changes.stream().filter(change -> change.tick() > tick && change.dimension().equals(dimension)).toList();
	}

	/** In every dimension, but for what is undone: what somebody makes elsewhere is in their bag when they come back. */
	List<Exchange> exchangesAfter(long tick) {
		return exchanges.stream().filter(exchange -> exchange.tick() > tick
				&& !isUndone(exchange.player(), exchange.tick(), Long.MIN_VALUE)).toList();
	}

	/** The blocks that were set by hand after the end of this tick, whatever has become of them. */
	List<Placed> placedAfter(ResourceKey<Level> dimension, long tick) {
		return placed.stream().filter(block -> block.tick() > tick && block.dimension().equals(dimension)).toList();
	}

	/** By packed position, who was the last to set a block there after the end of this tick, but for what is undone. */
	Long2ObjectMap<UUID> buildersAfter(ResourceKey<Level> dimension, long tick) {
		Long2ObjectMap<UUID> builders = new Long2ObjectOpenHashMap<>();
		placedAfter(dimension, tick).stream().filter(block -> !isUndone(dimension, block.at(), block.tick()))
				.forEach(block -> builders.put(block.at(), block.player()));
		return builders;
	}

	// ---- forgetting

	void tickOver() {
		underway.clear();
		droppedBy.clear();
	}

	/** Nobody can go back to before this tick any more. */
	void forgetBefore(long tick) {
		forgetBefore(events, Event::tick, tick);
		forgetBefore(changes, Change::tick, tick);
		forgetBefore(exchanges, Exchange::tick, tick);
		forgetBefore(placed, Placed::tick, tick);
		forgetBefore(wentBack, WentBack::tick, tick);
	}

	private static <T> void forgetBefore(ArrayDeque<T> rows, ToLongFunction<T> tickOf, long tick) {
		while (!rows.isEmpty() && tickOf.applyAsLong(rows.peek()) <= tick) {
			rows.poll();
		}
	}

	void clear() {
		events.clear();
		changes.clear();
		exchanges.clear();
		placed.clear();
		wentBack.clear();
		underway.clear();
		droppedBy.clear();
	}

	long bytes() {
		return (long) (events.size() + changes.size() + exchanges.size() + placed.size() + wentBack.size()) * BYTES_PER_ROW;
	}
}
