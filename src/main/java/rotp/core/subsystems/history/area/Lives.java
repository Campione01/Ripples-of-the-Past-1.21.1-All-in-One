package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.component.CustomData;

/**
 * Creatures that went on under another id since a moment: turned into another kind, or a bee, which is no creature while
 * it is in a hive and a new one when it comes out. By its ids alone a bee that flew in from a hive next door would have
 * been born in the place, and one that flew out would be in two places.
 */
final class Lives {
	/** In a hive's list of those inside, the data of one of them; the game keeps the name to itself. */
	private static final String BEE_DATA = "entity_data";
	/** A hive with another number in it never counts as full. */
	private static final int MOST_BEES = 3;

	static final class Life {
		/** The id it had at the moment; null for a bee that was in a hive then. */
		@Nullable private final UUID idThen;
		private final long hiveThen;
		@Nullable private final CustomData beeThen;
		/** The id it has now, or had last. */
		private UUID id;
		private long hive;
		/** Not null while it is in a hive. */
		@Nullable private CustomData bee;

		private Life(@Nullable UUID idThen, long hiveThen, @Nullable CustomData beeThen) {
			this.idThen = idThen;
			this.hiveThen = hiveThen;
			this.beeThen = beeThen;
			this.id = idThen;
		}

		UUID id() {
			return id;
		}

		BlockPos hive() {
			return BlockPos.of(hive);
		}
	}

	private final List<Life> all = new ArrayList<>();
	/** By the id it has now; none that is in a hive. */
	private final Map<UUID, Life> byId = new HashMap<>();
	private final Predicate<UUID> wasHere;
	private final Predicate<UUID> goesAlong;
	private final Predicate<BlockPos> hiveGoesBack;

	/**
	 * @param changes      what is known since the moment, in its order
	 * @param wasHere      whether the creature with this id was in the place at the moment, or came into being there since
	 * @param goesAlong    whether the creature that has this id now goes with the write or has ended in the place; asked only
	 *                     by {@link #isElsewhere}
	 * @param hiveGoesBack whether a hive belongs to what goes back
	 */
	Lives(List<ComingsAndGoings.Change> changes, Predicate<UUID> wasHere, Predicate<UUID> goesAlong,
			Predicate<BlockPos> hiveGoesBack) {
		this.wasHere = wasHere;
		this.goesAlong = goesAlong;
		this.hiveGoesBack = hiveGoesBack;
		for (ComingsAndGoings.Change change : changes) {
			Life life = change.from() != null ? known(change.from()) : outOfHive(change.hive(), change.bee());
			byId.remove(life.id);
			life.hive = change.hive();
			if (change.into() != null) {
				life.id = change.into();
				life.bee = null;
				byId.put(life.id, life);
			}
			else {
				life.bee = change.bee();
			}
		}
	}

	private Life known(UUID id) {
		Life known = byId.get(id);
		return known != null ? known : begin(new Life(id, 0L, null));
	}

	// one of several who are the same in every detail is as good as the other
	private Life outOfHive(long hive, CustomData bee) {
		return all.stream().filter(life -> life.hive == hive && bee.equals(life.bee)).findFirst()
				.orElseGet(() -> begin(new Life(null, hive, bee)));
	}

	private Life begin(Life life) {
		all.add(life);
		return life;
	}

	/** Who this creature is; null if nothing is known but its id. */
	@Nullable
	Life of(UUID id) {
		return byId.get(id);
	}

	/** Who has become of a creature of the moment; null if it has kept its id. */
	@Nullable
	Life startedAs(UUID idThen) {
		return all.stream().filter(life -> idThen.equals(life.idThen)).findFirst().orElse(null);
	}

	/** Whether the place had it at the moment, or it came into being there since. */
	boolean belongs(Life life) {
		return life.idThen != null ? wasHere.test(life.idThen) : hiveGoesBack.test(BlockPos.of(life.hiveThen));
	}

	/**
	 * Whether a creature that goes with the place is in it again as who it was at the moment: under its old id, or in a hive.
	 *
	 * @param comes whether somebody comes back or goes back under this id
	 */
	boolean isBackAsBefore(UUID id, Predicate<UUID> comes) {
		Life life = byId.get(id);
		return life != null && (life.idThen == null || comes.test(life.idThen));
	}

	/** Whether it is, or has ended, where the write does not reach. It does not come back with the place then. */
	boolean isElsewhere(Life life) {
		return life.bee != null ? !hiveGoesBack.test(life.hive()) : !goesAlong.test(life.id);
	}

	// ---- hives

	/**
	 * Those who came from elsewhere and are in a hive of the place now, with what the hive keeps of each.
	 *
	 * @param present what a block holds now; null for nothing
	 */
	Map<Life, CompoundTag> guests(Function<BlockPos, CompoundTag> present) {
		Map<Life, CompoundTag> guests = new LinkedHashMap<>();
		for (Life life : all) {
			CompoundTag holds = life.bee != null && hiveGoesBack.test(life.hive()) && !belongs(life)
					? present.apply(life.hive()) : null;
			CompoundTag entry = holds != null ? entryOf(beesIn(holds), life.bee) : null;
			// otherwise it was carried away in the hive
			if (entry != null) {
				guests.put(life, entry);
			}
		}
		return guests;
	}

	/**
	 * What a hive holds when it goes back: none of those who are elsewhere, and as many of its guests as it has room for.
	 *
	 * @param copy   the hive as it was at the moment; is changed
	 * @param guests see {@link #guests}; those who stay in this hive are taken out
	 */
	void settle(BlockPos hive, CompoundTag copy, Map<Life, CompoundTag> guests) {
		if (all.isEmpty() || !copy.contains(AreaContents.BEES_TAG, Tag.TAG_LIST)) {
			return;
		}
		ListTag bees = beesIn(copy);
		for (Life life : all) {
			if (life.beeThen != null && life.hiveThen == hive.asLong() && isElsewhere(life)) {
				bees.remove(entryOf(bees, life.beeThen));
			}
		}
		guests.entrySet().removeIf(guest -> guest.getKey().hive().equals(hive) && bees.size() < MOST_BEES
				&& bees.add(guest.getValue().copy()));
		copy.put(AreaContents.BEES_TAG, bees);
	}

	private static ListTag beesIn(CompoundTag hive) {
		return hive.getList(AreaContents.BEES_TAG, Tag.TAG_COMPOUND);
	}

	@Nullable
	private static CompoundTag entryOf(ListTag bees, CustomData bee) {
		for (Tag entry : bees) {
			if (CustomData.of(dataOf((CompoundTag) entry)).equals(bee)) {
				return (CompoundTag) entry;
			}
		}
		return null;
	}

	/** What a hive's entry says of the creature itself. */
	static CompoundTag dataOf(CompoundTag entry) {
		return entry.getCompound(BEE_DATA);
	}
}
