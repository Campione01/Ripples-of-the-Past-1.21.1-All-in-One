package rotp.core.subsystems.history.area;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ObjLongConsumer;
import java.util.function.ToLongFunction;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.subsystems.history.area.Things.Thing;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.uniqueness.StandFamilies;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * What everybody and everything a write changes holds now beyond what they hold after it, and where so much of it goes as
 * would be gone otherwise: it stays with whoever has it, on top of what they hold then, or it lies where that was.
 */
final class Accounts {
	/**
	 * Somebody or something that holds other things now than after the write.
	 *
	 * @param more      now minus after the write
	 * @param keepOnTop lets it have so many of a thing after the write as well
	 */
	record Account(Map<Thing, Long> more, ObjLongConsumer<Thing> keepOnTop) {}

	final Things things;
	private final AreaChange change;
	private final AreaDelta delta;
	private final NotTaken without;
	private final String write;
	private final ServerLevel level;
	private final List<Account> accounts = new ArrayList<>();
	/** What blocks will hold, by their position. */
	private final Map<BlockPos, AreaCopies.Made> fills = new LinkedHashMap<>();
	/** The Stands on the discs that are there after the write. */
	private final Set<ResourceLocation> standsOnDiscs = new HashSet<>();
	private final List<AreaGifts.Gift> gifts;
	/** What blocks keep on top, by packed position. */
	private final Long2ObjectMap<List<ItemStack>> onTop = new Long2ObjectLinkedOpenHashMap<>();
	private final Map<UUID, EntityImage> laidDown = new LinkedHashMap<>();

	/**
	 * @param change  a finished plan
	 * @param without what an earlier try of the same write was refused
	 * @param write   names the write: a stack that lies down has the same id in each try of it
	 */
	Accounts(AreaChange change, NotTaken without, String write) {
		this.change = change;
		this.delta = change.delta();
		this.without = without;
		this.write = write;
		this.level = change.chunks().level;
		this.things = new Things(level.registryAccess());
		this.gifts = new ArrayList<>(change.handout().stacks());
		change.fills().forEach(fill -> fills.put(fill.pos(), fill));
	}

	List<Account> all() {
		return accounts;
	}

	// ---- who holds more now than after the write

	/** @param keepOnTop see {@link Account}; of what belongs to the place itself nothing stays */
	void book(Map<Thing, Long> more, Things.Holder holder, ObjLongConsumer<Thing> keepOnTop) {
		more.values().removeIf(count -> count == 0L);
		more.forEach((thing, count) -> things.book(thing, count, holder));
		if (holder != Things.Holder.PLACE) {
			accounts.add(new Account(more, keepOnTop));
		}
	}

	/** Takes off what somebody holds now all that they hold after the write. */
	void takeOff(Map<Thing, Long> now, Map<Thing, Long> then) {
		then.forEach((thing, count) -> {
			now.merge(thing, -count, Long::sum);
			if (thing.stand != null) {
				standsOnDiscs.add(thing.stand);
			}
		});
	}

	/** Every block that holds something else after the write or is gone then, by packed position. */
	LongSet blocks() {
		LongSet blocks = new LongLinkedOpenHashSet(delta.dataBefore().keySet());
		blocks.addAll(delta.dataAfter().keySet());
		return blocks;
	}

	/** How many more of each thing such a block holds now. */
	Map<Thing, Long> moreIn(long block) {
		Map<Thing, Long> more = things.in(delta.dataBefore().get(block));
		takeOff(more, things.in(delta.dataAfter().get(block)));
		AreaCopies.Made fill = fills.get(BlockPos.of(block));
		if (fill != null) {
			fill.noRoom().forEach(stack -> things.add(more, stack, -1));
		}
		return more;
	}

	/** Whether nobody has looked into it yet. */
	static boolean hasLoot(@Nullable CompoundTag saved) {
		return saved != null && saved.contains(RandomizableContainer.LOOT_TABLE_TAG, Tag.TAG_STRING);
	}

	/** There is one of each Stand: a disc with one that somebody or another disc has again goes, whoever put it there. */
	void giveUpDiscs() {
		List<Thing> discs = things.all().stream().filter(thing -> thing.stand != null && thing.kind.gained() > 0L).toList();
		if (discs.isEmpty()) {
			return;
		}
		Set<ResourceLocation> back = new HashSet<>(standsOnDiscs);
		Stream.concat(delta.beingsAfter().values().stream(), change.players().stream().map(AreaChange.PlayerChange::after))
				.forEach(image -> StandUniqueness.takeStandsOut(image.data().decode(), null, stand -> {
					back.add(StandFamilies.identityOf(stand));
					return false;
				}));
		discs.stream().filter(disc -> back.contains(disc.stand)).forEach(disc -> disc.kind.giveUp());
	}

	// ---- what stays

	/** Some of what an account has stays on top; a box with all that is in it, or as the empty one it is. */
	void keep(Account account, Thing thing, long count, boolean isFull) {
		if (count > 0L) {
			account.more().merge(thing, -count, Long::sum);
			if (isFull) {
				thing.inside.forEach((inner, each) -> account.more().computeIfPresent(inner, (same, more) -> more - count * each));
			}
			thing.stay(count, isFull);
			account.keepOnTop().accept(isFull ? thing : things.emptied(thing), count);
		}
	}

	/** All that there would be less of in the world stays with those who have it. */
	void keepTheRest() {
		for (boolean isBox : new boolean[] {true, false}) {
			// of a kind rather what is in its very form nowhere else after the write
			keepTheRest(isBox, Thing::openGoods);
			keepTheRest(isBox, thing -> thing.kind.openGoods());
		}
	}

	private void keepTheRest(boolean isBox, ToLongFunction<Thing> most) {
		for (Account account : accounts) {
			for (Thing thing : List.copyOf(account.more().keySet())) {
				if (thing.isBox() == isBox) {
					keep(account, thing, Math.min(account.more().get(thing), most.applyAsLong(thing)), true);
				}
			}
		}
	}

	// ---- where it goes

	private static List<ItemStack> stacks(Thing thing, long count) {
		List<ItemStack> stacks = new ArrayList<>();
		for (long left = count; left > 0L; left -= thing.maxStackSize()) {
			stacks.add(thing.stack((int) Math.min(left, thing.maxStackSize())));
		}
		return stacks;
	}

	void give(UUID player, Thing thing, long count) {
		stacks(thing, count).forEach(stack -> gifts.add(new AreaGifts.Gift(player, stack)));
	}

	/**
	 * Lets a block keep so many of what it holds now: in it, if it is still the same one after the write and does not wait
	 * for its loot then; else they lie where it stood.
	 *
	 * @return how many found no place
	 */
	long keepIn(long block, Thing thing, long count) {
		BlockPos pos = BlockPos.of(block);
		CompoundTag now = delta.dataBefore().get(block);
		CompoundTag then = delta.dataAfter().get(block);
		if (fills.containsKey(pos) && now != null && now.getString("id").equals(then.getString("id")) && !hasLoot(then)) {
			onTop.computeIfAbsent(block, key -> new ArrayList<>()).addAll(stacks(thing, count));
			return 0L;
		}
		return layDown(pos.toShortString(), new Vec3(pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5), thing, count);
	}

	/**
	 * @param holder what held it; the next try knows a stack that was refused by this
	 * @return how many found no place
	 */
	long layDown(String holder, Vec3 spot, Thing thing, long count) {
		long noPlace = 0L;
		int number = 0;
		for (ItemStack stack : stacks(thing, count)) {
			UUID uuid;
			do {
				String name = write + "/" + holder + "/" + thing.form + "/" + number++;
				uuid = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
			}
			while (laidDown.containsKey(uuid));
			EntityImage image = without.contains(uuid) || laidDown.size() == Leftovers.MAX_LAID_STACKS ? null
					: AreaCopies.lying(level, uuid, stack, spot);
			if (image != null) {
				laidDown.put(uuid, image);
			}
			else {
				noPlace += stack.getCount();
			}
		}
		return noPlace;
	}

	// ---- the plan

	/**
	 * The plan with everything that stays; the given one is not changed.
	 *
	 * @param experience see {@link AreaGifts.Handout}
	 */
	AreaChange balanced(Map<UUID, Integer> experience, NotUndone notUndone) {
		Long2ObjectMap<CompoundTag> dataAfter = new Long2ObjectLinkedOpenHashMap<>(delta.dataAfter());
		Map<BlockPos, AreaCopies.Made> filled = new LinkedHashMap<>(fills);
		onTop.forEach((packed, stacks) -> {
			AreaCopies.Made with = AreaCopies.withMore(filled.get(BlockPos.of(packed)), delta.dataBefore().get(packed.longValue()),
					stacks);
			filled.put(with.pos(), with);
			dataAfter.put(packed.longValue(), with.copy());
		});
		Map<UUID, EntityImage> beingsAfter = new LinkedHashMap<>(delta.beingsAfter());
		beingsAfter.putAll(laidDown);
		return new AreaChange(change.chunks(), new AreaDelta(delta.cells(), delta.dataBefore(), dataAfter, delta.ticksBefore(),
				delta.ticksAfter(), delta.beingsBefore(), beingsAfter, notUndone), List.copyOf(filled.values()), change.written(),
				change.settled(), change.counts(), new AreaGifts.Handout(List.of(), gifts, experience), change.rewind());
	}
}
