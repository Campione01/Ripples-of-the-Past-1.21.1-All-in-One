package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import rotp.core.subsystems.history.area.NotUndone.Held;
import rotp.core.subsystems.history.area.Things.Placed;
import rotp.core.subsystems.history.area.Things.Thing;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds out, once the books of a place that goes back are settled, what the undo of that write has to leave:
 * <ul>
 * <li>A block somebody was handed, or has in their bag of the moment, would be there twice. It is known who has set a block
 * by hand; of all the others, and of what was set down, as many stay away as players have in their hands.</li>
 * <li>A creature that is back as who it was, or as what it was made of, would be there twice.</li>
 * <li>A block that is whole again and is broken once more would be gone together with what came out of it, unless somebody
 * still has that.</li>
 * </ul>
 * What was in a chest or lay loose does not come back with an undo. A block does not know the name its item had, so all
 * this goes by the item alone.
 */
final class UndoBooks {
	/** Some of a thing that a player has in their hands with the write. */
	private static final class Share {
		private final UUID player;
		private final Thing thing;
		private long left;

		private Share(UUID player, Thing thing, long count) {
			this.player = player;
			this.thing = thing;
			this.left = count;
		}
	}

	/**
	 * Something that comes back with the undo.
	 *
	 * @param count how many of the item it is
	 * @param stays called if it does not, with who has it
	 */
	private record Coming(Item item, long count, Consumer<Held> stays) {}

	/**
	 * A block that is there again with the write and goes with the undo.
	 *
	 * @param worth   how many of which item would go with it
	 * @param isHeld  whether somebody has in their hands what stood there before the write
	 * @param isGuess whether nothing is known to have come out of it
	 */
	private record Whole(long pos, Map<Item, Long> worth, boolean isHeld, boolean isGuess) {}

	private final Things things;
	private final AreaDelta delta;
	private final List<Share> shares = new ArrayList<>();
	/** What goes with the write and does not come back with the undo, for it was in something or lay loose. */
	private final Map<Item, Long> loose = new HashMap<>();
	/** How many there would be less of after the undo than before the write, blocks not counted; below zero for more. */
	private final Map<Item, Long> missing = new HashMap<>();
	private final Long2ObjectMap<Held> cells = new Long2ObjectLinkedOpenHashMap<>();
	private final Map<UUID, Held> beings = new LinkedHashMap<>();

	/**
	 * @param holders how many more of a thing everybody and everything holds now than after the write, as settled
	 * @param goers   those of them who are players, by their id
	 * @param handed  what players are handed back, with all that is in it
	 */
	UndoBooks(Things things, AreaDelta delta, Collection<Map<Thing, Long>> holders, Map<UUID, Map<Thing, Long>> goers,
			Map<UUID, Map<Thing, Long>> handed) {
		this.things = things;
		this.delta = delta;
		holders.forEach(more -> more.forEach((thing, count) -> {
			missing.merge(thing.item(), count, Long::sum);
			loose.merge(thing.item(), Math.max(0L, count), Long::sum);
		}));
		handed.forEach((player, given) -> given.forEach((thing, count) -> {
			missing.merge(thing.item(), -count, Long::sum);
			shares.add(new Share(player, thing, count));
		}));
		goers.forEach((player, more) -> more.forEach((thing, count) -> {
			if (count < 0L) {
				shares.add(new Share(player, thing, -count));
			}
		}));
	}

	/**
	 * @param builders      by packed position, who was the last to set a block there since the moment
	 * @param backOtherwise who goes and is there again as who or what they were
	 * @param made          the loose items that came into being since the moment
	 */
	NotUndone find(ServerLevel level, Long2ObjectMap<UUID> builders, Set<UUID> backOtherwise,
			List<ComingsAndGoings.Event> made) {
		List<Coming> byNumber = new ArrayList<>();
		blocks(builders, byNumber);
		beings(level, backOtherwise, byNumber);
		stayByNumber(byNumber);
		stayWhole(made);
		return new NotUndone(cells, beings);
	}

	// ---- what somebody has in their hands

	/** @param others gets the blocks of which it is not known who has them */
	private void blocks(Long2ObjectMap<UUID> builders, List<Coming> others) {
		Set<Item> inHands = shares.stream().map(share -> share.thing.item()).collect(Collectors.toSet());
		for (ChunkDelta chunk : inHands.isEmpty() ? List.<ChunkDelta>of() : delta.cells()) {
			for (int index = 0; index < chunk.size(); index++) {
				int cell = index;
				things.compare(chunk.before(cell), chunk.after(cell), (thing, more) -> {
					if (more > 0L && inHands.contains(thing.item())) {
						long pos = chunk.pos(cell).asLong();
						UUID builder = builders.get(pos);
						Coming block = new Coming(thing.item(), more, held -> cells.put(pos, held));
						if (builder == null || !stays(block, share -> share.player.equals(builder))) {
							others.add(block);
						}
					}
				});
			}
		}
	}

	private void beings(ServerLevel level, Set<UUID> backOtherwise, List<Coming> others) {
		for (UUID uuid : delta.beingsBefore().keySet()) {
			Entity entity = delta.beingsAfter().containsKey(uuid) ? null : level.getEntity(uuid);
			if (entity == null || !AreaCopies.isLasting(entity)) {
				continue;
			}
			if (backOtherwise.contains(uuid)) {
				beings.put(uuid, Held.FOR_GOOD);
				continue;
			}
			ItemStack item = AreaCopies.asItem(entity);
			if (!item.isEmpty()) {
				others.add(new Coming(item.getItem(), item.getCount(), held -> beings.put(uuid, held)));
			}
		}
	}

	private void stayByNumber(List<Coming> all) {
		Map<Item, Long> inHands = new HashMap<>();
		shares.forEach(share -> inHands.merge(share.thing.item(), share.left, Long::sum));
		// it is rather what lay loose or in something that somebody was handed
		loose.forEach((item, count) -> inHands.computeIfPresent(item, (same, held) -> held - count));
		for (Coming one : all) {
			if (inHands.getOrDefault(one.item(), 0L) >= one.count() && stays(one, share -> true)) {
				inHands.merge(one.item(), -one.count(), Long::sum);
			}
		}
	}

	/** @return whether one of these shares is large enough for it */
	private boolean stays(Coming one, Predicate<Share> which) {
		for (Share share : shares) {
			if (share.thing.item() == one.item() && share.left >= one.count() && which.test(share)) {
				share.left -= one.count();
				missing.merge(one.item(), one.count(), Long::sum);
				// for a box with something in it an empty one would stand there
				one.stays().accept(share.thing.isBox() ? Held.FOR_GOOD
						: new Held(share.player, share.thing.form, (int) one.count()));
				return true;
			}
		}
		return false;
	}

	// ---- what nobody has any more

	/** So many blocks stay whole that nothing of it is gone; first those out of which it is known to have come. */
	private void stayWhole(List<ComingsAndGoings.Event> made) {
		if (missing.values().stream().noneMatch(count -> count > 0L)) {
			return;
		}
		Map<Long, Map<Item, Long>> cameOut = new HashMap<>();
		for (ComingsAndGoings.Event event : made) {
			if (event.from() == null) {
				cameOut.computeIfAbsent(event.at(), pos -> new HashMap<>())
						.merge(event.made().getItem(), (long) event.made().getCount(), Long::sum);
			}
		}
		List<Whole> all = new ArrayList<>();
		for (ChunkDelta chunk : delta.cells()) {
			for (int index = 0; index < chunk.size(); index++) {
				BlockState after = chunk.after(index);
				if (AreaPlanner.isEmpty(after) || chunk.before(index).is(after.getBlock())) {
					continue;
				}
				long pos = chunk.pos(index).asLong();
				Map<Item, Long> known = cameOut.get(pos);
				Map<Item, Long> worth = worth(after, known);
				if (isMissing(worth)) {
					all.add(new Whole(pos, worth, cells.containsKey(pos), known == null));
				}
			}
		}
		all.sort(Comparator.comparing(Whole::isHeld).thenComparing(Whole::isGuess));
		for (Whole block : all) {
			if (isMissing(block.worth())) {
				cells.put(block.pos(), Held.FOR_GOOD);
				block.worth().forEach((item, count) -> missing.merge(item, -count, Long::sum));
			}
		}
	}

	private boolean isMissing(Map<Item, Long> worth) {
		return worth.keySet().stream().anyMatch(item -> missing.getOrDefault(item, 0L) > 0L);
	}

	/** @param cameOut what came into being where the block stands, null for nothing */
	private Map<Item, Long> worth(BlockState block, @Nullable Map<Item, Long> cameOut) {
		Placed placed = things.of(block);
		if (cameOut == null) {
			return placed.thing() != null ? Map.of(placed.thing().item(), (long) placed.count()) : Map.of();
		}
		if (placed.thing() != null) {
			// an explosion lays in one spot what comes out of many blocks
			cameOut.computeIfPresent(placed.thing().item(), (item, count) -> Math.min(count, placed.count()));
		}
		return cameOut;
	}
}
