package rotp.core.subsystems.history.area;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ObjLongConsumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.core.api.history.MadeOf;
import rotp.core.init.ModItemDataComponents;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.SavedStack;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.uniqueness.StandFamilies;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * The things in the books of a place that goes back, see {@link AreaBooks}: how many more of each its blocks, its
 * creatures and the players who go back hold now than after the write. An item proof against Stands is in no books, for
 * it stays where it is; a box with one in it counts as the box without it.
 */
final class Things {
	/** How many of its item one block stands for, where its state says so. */
	private static final List<IntegerProperty> NUMBERS = List.of(BlockStateProperties.CANDLES, BlockStateProperties.PICKLES,
			BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT, BlockStateProperties.LAYERS);

	/** Where an item keeps other items. */
	private static final List<DataComponentType<?>> CONTENTS = List.of(DataComponents.CONTAINER, DataComponents.BUNDLE_CONTENTS,
			DataComponents.CHARGED_PROJECTILES);

	/** What is no longer the same about an item that was used or filled, as saved data names it. */
	private static final Set<String> CHANGED_BY_USE = Stream.concat(CONTENTS.stream(), Stream.of(DataComponents.DAMAGE,
			ModItemDataComponents.BUBBLE_GLOVES_AMMO.get(), ModItemDataComponents.TOMMY_GUN_AMMO.get(),
			ModItemDataComponents.TOMMY_GUN_GUNSHOT_TICKS.get(), ModItemDataComponents.HAMON_OILED_USES.get(),
			ModItemDataComponents.WALKMAN_DATA.get(), ModItemDataComponents.TRACKER_ID.get()))
			.map(type -> BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type).toString()).collect(Collectors.toUnmodifiableSet());

	/** Whose a number in the books is. */
	enum Holder {
		/** A player who goes back. */
		PLAYER,
		/** A block, a creature or a thing with something in it that must not vanish with it. */
		CONTAINER,
		/** The place itself: its blocks, what its creatures came with, loot nobody had looked at then. That goes with it. */
		PLACE
	}

	/** What is followed through the time: all things of a kind together, or those of one form. */
	sealed interface Counted permits Kind, Thing {}

	/**
	 * Things that may stand for each other: those of one form; and of an item that does not stack, for use changes it, all
	 * that differ only in how far they were used and in what is in them. A sword with another enchantment is another kind.
	 */
	static final class Kind implements Counted {
		final Item item;
		/** Whether it is nothing but one {@link Thing}. */
		final boolean isOfOneForm;
		/** Now minus after the write: of what must not vanish, and of what belongs to the place. */
		private long goods;
		private long fixtures;
		/** The same, but only of those holders that have more now. */
		private long goodsGained;
		private long fixturesGained;
		private long lost;

		private Kind(Item item, boolean isOfOneForm) {
			this.item = item;
			this.isOfOneForm = isOfOneForm;
		}

		/** How many more those have now who have more, whatever others have less. */
		long gained() {
			return goodsGained + fixturesGained;
		}

		/** What blocks and creatures have less of now. */
		long lost() {
			return lost;
		}

		/** How many there would be less of in the world. */
		long open() {
			return Math.max(0L, goods + fixtures);
		}

		/** How many of those must not vanish; the others belong to the place. */
		long openGoods() {
			return Math.min(Math.max(0L, goods), open());
		}

		/** Those others: blocks, and what was set down. */
		long openFixtures() {
			return open() - openGoods();
		}

		/** How many come back that nobody has now. */
		long missing() {
			return Math.max(0L, Math.min(-goods, -(goods + fixtures)));
		}

		/** So many of the goods that nobody has now were used up here for something else. */
		void usedUp(long count) {
			goods += count;
		}

		/** So many were carried out of the place: as far as others have less, that is where it is, and nobody here has it. */
		void carriedOut(long count) {
			goods += Math.min(count, gained() - (goods + fixtures));
		}

		/** For so many it is settled what becomes of them; those that belong to the place come first. */
		void settle(long count) {
			long fixed = Math.min(count, Math.max(0L, fixtures));
			fixtures -= fixed;
			goods -= count - fixed;
			long fixedGained = Math.min(count, fixturesGained);
			fixturesGained -= fixedGained;
			goodsGained -= Math.min(count - fixedGained, goodsGained);
		}

		/** So many of the goods are kept by who has them, and are no concern of anybody else. */
		private void stay(long count) {
			goods -= count;
			goodsGained -= Math.min(count, goodsGained);
		}

		/** So many are no loss, as far as any would be missed. */
		void explain(long count) {
			settle(Math.clamp(count, 0L, open()));
		}

		/** Whatever there is of it goes with the write. */
		void giveUp() {
			goods = 0L;
			fixtures = 0L;
			goodsGained = 0L;
			fixturesGained = 0L;
		}
	}

	/** One item with all it says of itself, whatever the size of its stack. */
	static final class Thing implements Counted {
		final CompoundTag form;
		private final ItemStack one;
		final Kind kind;
		/** Everything that is in one of it, however deep, and how many of each. */
		final Map<Thing, Long> inside;
		/** On a disc that was taken from somebody, their Stand's identity; null for anything else. */
		@Nullable final ResourceLocation stand;
		private long gained;
		private long goods;

		private Thing(CompoundTag form, ItemStack one, Kind kind, Map<Thing, Long> inside, @Nullable ResourceLocation stand) {
			this.form = form;
			this.one = one;
			this.kind = kind;
			this.inside = inside;
			this.stand = stand;
		}

		boolean isBox() {
			return !inside.isEmpty();
		}

		Item item() {
			return one.getItem();
		}

		int maxStackSize() {
			return one.getMaxStackSize();
		}

		ItemStack stack(int count) {
			return one.copyWithCount(count);
		}

		boolean is(Predicate<ItemStack> which) {
			return which.test(one);
		}

		/** Whether it may be the same tool after some use, or before it. */
		boolean differsInWearOnly(Thing other) {
			return this != other && one.isDamageableItem() && ItemStack.isSameItemSameComponents(unworn(), other.unworn());
		}

		private ItemStack unworn() {
			ItemStack unworn = one.copy();
			unworn.remove(DataComponents.DAMAGE);
			return unworn;
		}

		/** How many more of exactly this those have now who have more. */
		long gained() {
			return Math.min(gained, kind.gained());
		}

		/** How many of the goods there would be less of in exactly this form. */
		long openGoods() {
			return Math.min(Math.max(0L, goods), kind.openGoods());
		}

		/** So many of it are there after the write, with all that is in them. They are charged to the kind they are here as. */
		void settle(long count, Kind here) {
			here.settle(count);
			gained -= Math.min(count, gained);
			goods -= count;
			inside.forEach((inner, each) -> {
				inner.kind.settle(Math.min(count * each, inner.kind.gained()));
				inner.goods -= count * each;
			});
		}

		/**
		 * So many of the goods stay on top of what is there after the write.
		 *
		 * @param isFull whether with all that is in them
		 */
		void stay(long count, boolean isFull) {
			kind.stay(count);
			goods -= count;
			gained -= Math.min(count, gained);
			if (isFull) {
				inside.forEach((inner, each) -> inner.stay(count * each, false));
			}
		}
	}

	/** @param thing what a block is as an item; null for one nobody can have in a bag */
	record Placed(@Nullable Thing thing, int count) {}

	private final HolderLookup.Provider registries;
	private final Map<CompoundTag, Thing> byForm = new HashMap<>();
	/** The kinds of what does not stack, by what all of a kind have in common. */
	private final Map<CompoundTag, Kind> bySameness = new HashMap<>();
	private final Map<BlockState, Placed> placed = new IdentityHashMap<>();

	Things(HolderLookup.Provider registries) {
		this.registries = registries;
	}

	/** Every one that was met so far. */
	List<Thing> all() {
		return byForm.values().stream().filter(Objects::nonNull).toList();
	}

	// ---- what something is

	/** Null for what is in no books, and for what no stack can be made of. */
	@Nullable
	Thing of(CompoundTag stack) {
		CompoundTag form = new CompoundTag();
		form.putString(SavedStack.ID, stack.getString(SavedStack.ID));
		if (stack.contains(SavedStack.COMPONENTS)) {
			form.put(SavedStack.COMPONENTS, stack.get(SavedStack.COMPONENTS));
		}
		if (!byForm.containsKey(form)) {
			CompoundTag own = form.copy();
			byForm.put(own, read(own));
		}
		return byForm.get(form);
	}

	/** {@link #of(CompoundTag)}, whatever the size of the stack. */
	@Nullable
	Thing of(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		try {
			return of((CompoundTag) stack.copyWithCount(1).save(registries));
		}
		catch (RuntimeException exception) {
			AreaCopies.reportOnce(stack.getItem(), "cannot be saved, so nobody can be given it back", exception);
			return null;
		}
	}

	@Nullable
	private Thing read(CompoundTag form) {
		ItemStack one = SavedStack.one(form, registries);
		ItemStack counted = StandProofHistory.withoutProof(one, registries);
		if (one.isEmpty() || counted != one) {
			return of(counted);
		}
		boolean isTakenOut = StandDiscItem.isPutOut(one);
		StandInstance stand = isTakenOut ? StandDiscItem.getStandInstance(one) : null;
		Kind kind = one.getMaxStackSize() > 1 || isTakenOut ? new Kind(one.getItem(), true)
				: bySameness.computeIfAbsent(samenessOf(form), same -> new Kind(one.getItem(), false));
		return new Thing(form, one, kind, inside(form.getCompound(SavedStack.COMPONENTS)),
				stand != null ? StandFamilies.identityOf(stand.getStandId()) : null);
	}

	/** An item without what use changes on it, and without what is in it, for that is in the books by itself. */
	private CompoundTag samenessOf(CompoundTag form) {
		CompoundTag components = form.getCompound(SavedStack.COMPONENTS);
		CompoundTag same = new CompoundTag();
		for (String name : components.getAllKeys()) {
			if (!CHANGED_BY_USE.contains(name) && !holdsSomething(name, components.get(name))) {
				same.put(name, components.get(name));
			}
		}
		CompoundTag sameness = new CompoundTag();
		sameness.putString(SavedStack.ID, form.getString(SavedStack.ID));
		sameness.put(SavedStack.COMPONENTS, same);
		return sameness;
	}

	private boolean holdsSomething(String name, Tag component) {
		CompoundTag alone = new CompoundTag();
		alone.put(name, component);
		return !inside(alone).isEmpty();
	}

	/** What an item holds, by all it says of itself or by a part of that. */
	private Map<Thing, Long> inside(CompoundTag components) {
		CompoundTag holder = new CompoundTag();
		holder.put("inside", components);
		return in(holder);
	}

	/** The same item as it is new: a block that was placed keeps no name and no pattern its item had. */
	@Nullable
	Thing plain(Thing thing) {
		return thing.form.contains(SavedStack.COMPONENTS) ? of(new ItemStack(thing.item())) : thing;
	}

	/** A box with nothing in it. As it was otherwise, if the game knows where its contents are; else as it is new. */
	Thing emptied(Thing box) {
		ItemStack empty = box.stack(1);
		CONTENTS.forEach(contents -> asNew(empty, contents));
		Thing emptied = of(empty);
		return emptied != null && !emptied.isBox() ? emptied : Objects.requireNonNullElse(plain(box), box);
	}

	private static <T> void asNew(ItemStack stack, DataComponentType<T> component) {
		stack.set(component, stack.getPrototype().get(component));
	}

	Placed of(BlockState state) {
		Placed known = placed.get(state);
		if (known == null) {
			known = asItem(state);
			placed.put(state, known);
		}
		return known;
	}

	private Placed asItem(BlockState state) {
		Item item = Halves.carriesItem(state) ? state.getBlock().asItem() : Items.AIR;
		if (state.getBlock() instanceof LiquidBlock) {
			item = state.getFluidState().isSource() ? state.getFluidState().getType().getBucket() : Items.AIR;
		}
		int count = state.hasProperty(BlockStateProperties.SLAB_TYPE)
				&& state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE ? 2 : 1;
		for (IntegerProperty number : NUMBERS) {
			if (state.hasProperty(number)) {
				count = state.getValue(number);
			}
		}
		return new Placed(of(new ItemStack(item)), count);
	}

	// ---- how many there are

	/** All that is in the saved data of a block or a player, also in boxes there. Null holds nothing. */
	Map<Thing, Long> in(@Nullable CompoundTag saved) {
		Map<Thing, Long> counts = new LinkedHashMap<>();
		if (saved != null) {
			BlockCopies.forEachStack(saved, (stack, count) -> add(counts, of(stack), count));
		}
		return counts;
	}

	/** {@link #in} for a creature or a thing that is an entity. */
	Map<Thing, Long> on(@Nullable CompoundTag saved) {
		Map<Thing, Long> counts = new LinkedHashMap<>();
		if (saved != null) {
			EntityCopies.forEachStackAnywhere(saved, (stack, count) -> add(counts, of(stack), count));
		}
		return counts;
	}

	/** Of what is {@link #on} a creature or a shot, that which it came with; the rest was put into it, as only ours are made. */
	Map<Thing, Long> ownOf(CompoundTag saved) {
		if (!EntityCopies.isOurs(saved)) {
			return on(saved);
		}
		Map<Thing, Long> counts = new LinkedHashMap<>();
		EntityCopies.forEachStack(saved, (stack, count) -> add(counts, of(stack), count));
		return counts;
	}

	/** {@link #in} for what a being was made of; the block or thing itself is one of them. */
	Map<Thing, Long> in(MadeOf source, Function<CompoundTag, ItemStack> asItem) {
		Map<Thing, Long> counts = new LinkedHashMap<>();
		if (source.entity() != null) {
			counts.putAll(on(source.entity()));
			add(counts, asItem.apply(source.entity()), 1);
		}
		else if (!source.item().isEmpty()) {
			add(counts, source.item(), 1);
		}
		else if (source.block() != null) {
			Placed block = of(source.block());
			counts.putAll(in(source.contents()));
			add(counts, block.thing(), block.count());
		}
		return counts;
	}

	/** Adds a stack, with what is in it. */
	void add(Map<Thing, Long> counts, ItemStack stack, int sign) {
		add(counts, of(stack), (long) sign * stack.getCount());
	}

	/** Tells how many more of which things a cell stands for with one state than with another; below zero for fewer. */
	void compare(BlockState state, BlockState other, ObjLongConsumer<Thing> more) {
		Placed here = of(state);
		Placed there = of(other);
		boolean isSame = here.thing() == there.thing();
		if (here.thing() != null) {
			more.accept(here.thing(), here.count() - (isSame ? there.count() : 0));
		}
		if (there.thing() != null && !isSame) {
			more.accept(there.thing(), -there.count());
		}
	}

	/** {@link #add(Map, ItemStack, int)} for so many of a thing; nothing for null. */
	static void add(Map<Thing, Long> counts, @Nullable Thing thing, long count) {
		if (thing != null) {
			counts.merge(thing, count, Long::sum);
			thing.inside.forEach((inner, each) -> counts.merge(inner, count * each, Long::sum));
		}
	}

	// ---- the books

	/** @param more so many more of it a holder has now than after the write, below zero for fewer */
	void book(@Nullable Thing thing, long more, Holder holder) {
		if (thing == null || more == 0L) {
			return;
		}
		Kind kind = thing.kind;
		long gained = Math.max(0L, more);
		if (holder == Holder.PLACE) {
			kind.fixtures += more;
			kind.fixturesGained += gained;
		}
		else {
			kind.goods += more;
			kind.goodsGained += gained;
			thing.goods += more;
		}
		thing.gained += gained;
		if (holder != Holder.PLAYER) {
			kind.lost += gained - more;
		}
	}
}
