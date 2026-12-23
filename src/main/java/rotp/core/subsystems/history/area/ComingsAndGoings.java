package rotp.core.subsystems.history.area;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongPredicate;

import javax.annotation.Nullable;

import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Which creatures and things came into being, arrived, left or ended in the remembered chunks, in the order it happened.
 * Two moments alone cannot tell somebody born in a place from somebody who walked in, nor a death from a departure.
 * Walking about inside loaded chunks is no event. Players are no part of it.
 */
final class ComingsAndGoings {
	private static final int BYTES_PER_EVENT = 96;

	enum What {
		/** New to the world: born, dropped, shot, placed. */
		BEGAN,
		/** Read with its chunk, or come from another dimension. */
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
	 */
	record Event(long tick, ResourceKey<Level> dimension, UUID uuid, What what, long at, @Nullable TagBytes kept) {}

	/** What happened to somebody after a moment. */
	record Since(Event first, Event last) {}

	private final ArrayDeque<Event> events = new ArrayDeque<>();
	/** Who left for another dimension in this tick and will join it before the tick is over. */
	private final Set<UUID> underway = new HashSet<>();

	/** @param covered whether a chunk of the entity's level is remembered, by its packed position */
	void joined(long tick, Entity entity, boolean fromDisk, LongPredicate covered) {
		if (EntityImages.concerns(entity)) {
			boolean arrives = underway.remove(entity.getUUID()) || fromDisk;
			add(tick, entity, arrives ? What.ARRIVED : What.BEGAN, null, covered);
		}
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
			add(tick, entity, What.LEFT, null, covered);
			return;
		}
		CompoundTag kept = AttachmentHistory.sampleKeptEntityData(entity);
		add(tick, entity, What.ENDED, kept != null ? TagBytes.of(kept) : null, covered);
	}

	private void add(long tick, Entity entity, What what, @Nullable TagBytes kept, LongPredicate covered) {
		BlockPos pos = TrailMoment.standsAt(entity);
		if (covered.test(ChunkPos.asLong(pos))) {
			events.add(new Event(tick, entity.level().dimension(), entity.getUUID(), what, pos.asLong(), kept));
		}
	}

	/** Everything that happened to somebody after the end of this tick, by their id. */
	Map<UUID, Since> after(ResourceKey<Level> dimension, long tick) {
		Map<UUID, Since> since = new HashMap<>();
		for (Event event : events) {
			if (event.tick() > tick && event.dimension().equals(dimension)) {
				since.merge(event.uuid(), new Since(event, event), (known, next) -> new Since(known.first(), next.last()));
			}
		}
		return since;
	}

	void tickOver() {
		underway.clear();
	}

	/** Nobody can go back to before this tick any more. */
	void forgetBefore(long tick) {
		while (!events.isEmpty() && events.peek().tick() <= tick) {
			events.poll();
		}
	}

	void clear() {
		events.clear();
		underway.clear();
	}

	long bytes() {
		return (long) events.size() * BYTES_PER_EVENT;
	}
}
