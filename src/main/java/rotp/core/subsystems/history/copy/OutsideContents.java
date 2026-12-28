package rotp.core.subsystems.history.copy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenCustomHashMap;

import rotp.core.api.stand.StandProofItems;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.EntityArmorInvWrapper;
import net.neoforged.neoforge.items.wrapper.EntityEquipmentInvWrapper;
import net.neoforged.neoforge.items.wrapper.EntityHandsInvWrapper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/**
 * What a block or a being holds as everybody outside sees it: its container, or its item, fluid and energy handlers.
 * Read as data, and put back by making what is there equal to that data, never by adding: done twice, the second time
 * changes nothing.
 */
public final class OutsideContents {
	private static final Logger LOGGER = LogUtils.getLogger();

	private static final String ITEMS = "items";
	private static final String FLUIDS = "fluids";
	private static final String ENERGY = "energy";
	private static final String SIDE = "side";
	private static final String SLOTS = "slots";
	private static final String SLOT = "slot";
	private static final String STACKS = "stacks";
	private static final String COUNT = "count";
	private static final String STACK = "stack";

	/**
	 * Sides as they are written: what a creature wears and holds in hand, the thing's own container, no side in
	 * particular, then the six directions.
	 */
	private static final int EQUIPMENT = -2;
	private static final int CONTAINER = -1;
	private static final int NO_SIDE = 0;

	/** A handler that shows more places than this is a window on something else, not a content. */
	private static final int MAX_SLOTS = 65_536;
	/** Energy handlers may take a little at a time. */
	private static final int MAX_ENERGY_STEPS = 4096;

	/** For a look at a type: one of these goes into most kinds of slots. */
	private static final List<Item> PROBES = List.of(Items.COBBLESTONE, Items.IRON_INGOT, Items.COAL, Items.WHEAT,
			Items.WATER_BUCKET, Items.PAPER, Items.IRON_PICKAXE, Items.REDSTONE);
	private static final int MAX_PROBED_SLOTS = 64;

	/** What could not be made equal. */
	static final class Rest {
		/** Items that belong in here and did not fit. */
		final List<ItemStack> items = new ArrayList<>();
		/** Something that belongs elsewhere stayed in, or a fluid or energy is not what it was. */
		boolean inexact;
		/** A handler the record was read from is not there (yet): what is inside cannot be said. */
		boolean unseen;

		boolean isEmpty() {
			return items.isEmpty() && !inexact && !unseen;
		}
	}

	/** How to ask one thing for its handlers. */
	private interface Outside {
		Object type();

		@Nullable ResourceLocation id();

		@Nullable IItemHandler equipment();

		/** Null while its contents are not decided yet (a loot table): looking would decide them. */
		@Nullable Container container();

		boolean undecided();

		@Nullable IItemHandler items(@Nullable Direction side);

		@Nullable IFluidHandler fluids(@Nullable Direction side);

		@Nullable IEnergyStorage energy(@Nullable Direction side);
	}

	private record OfBlock(BlockEntity block) implements Outside {
		@Override
		public Object type() {
			return block.getType();
		}

		@Override
		public ResourceLocation id() {
			return BlockEntityType.getKey(block.getType());
		}

		@Override
		public IItemHandler equipment() {
			return null;
		}

		@Override
		public Container container() {
			return block instanceof Container container ? container : null;
		}

		@Override
		public boolean undecided() {
			return block instanceof RandomizableContainer container && container.getLootTable() != null;
		}

		@Override
		public IItemHandler items(Direction side) {
			return Capabilities.ItemHandler.BLOCK.getCapability(block.getLevel(), block.getBlockPos(), block.getBlockState(),
					block, side);
		}

		@Override
		public IFluidHandler fluids(Direction side) {
			return Capabilities.FluidHandler.BLOCK.getCapability(block.getLevel(), block.getBlockPos(), block.getBlockState(),
					block, side);
		}

		@Override
		public IEnergyStorage energy(Direction side) {
			return Capabilities.EnergyStorage.BLOCK.getCapability(block.getLevel(), block.getBlockPos(), block.getBlockState(),
					block, side);
		}
	}

	private record OfBeing(Entity being) implements Outside {
		@Override
		public Object type() {
			return being.getType();
		}

		@Override
		public ResourceLocation id() {
			return EntityType.getKey(being.getType());
		}

		// what a creature shows as its items may be another mod's bag and not its own hands
		@Override
		public IItemHandler equipment() {
			if (!(being instanceof LivingEntity creature)) {
				return null;
			}
			return being instanceof Mob ? new CombinedInvWrapper(new EntityHandsInvWrapper(creature),
					new EntityArmorInvWrapper(creature),
					new EntityEquipmentInvWrapper(creature, EquipmentSlot.Type.ANIMAL_ARMOR) {})
					: new CombinedInvWrapper(new EntityHandsInvWrapper(creature), new EntityArmorInvWrapper(creature));
		}

		@Override
		public Container container() {
			return being instanceof Container container ? container : null;
		}

		@Override
		public boolean undecided() {
			return being instanceof ContainerEntity container && container.getLootTable() != null;
		}

		@Override
		public IItemHandler items(Direction side) {
			return side == null ? being.getCapability(Capabilities.ItemHandler.ENTITY)
					: being.getCapability(Capabilities.ItemHandler.ENTITY_AUTOMATION, side);
		}

		@Override
		public IFluidHandler fluids(Direction side) {
			return being.getCapability(Capabilities.FluidHandler.ENTITY, side);
		}

		@Override
		public IEnergyStorage energy(Direction side) {
			return being.getCapability(Capabilities.EnergyStorage.ENTITY, side);
		}
	}

	private OutsideContents() {}

	// ---- reading

	static void read(BlockEntity block, CompoundTag parts, HolderLookup.Provider registries) {
		read(new OfBlock(block), parts, registries);
	}

	static void read(Entity being, CompoundTag parts, HolderLookup.Provider registries) {
		read(new OfBeing(being), parts, registries);
	}

	private static void read(Outside outside, CompoundTag parts, HolderLookup.Provider registries) {
		Consumer<Throwable> failed = failure -> LogOnce.warn(LOGGER, outside.type(),
				"World history: what {} holds could not be read from outside", outside.id(), failure);
		Written<IItemHandler> items = handler -> {
			CompoundTag view = new CompoundTag();
			view.putInt(SLOTS, handler.getSlots());
			view.put(STACKS, stacks(handler, registries, outside.id()));
			return view;
		};
		ListTag itemViews = new ListTag();
		IItemHandler equipment = outside.equipment();
		CompoundTag worn = equipment != null ? ForeignCode.get(() -> items.of(equipment), failed) : null;
		if (worn != null) {
			worn.putInt(SIDE, EQUIPMENT);
			itemViews.add(worn);
		}
		if (Boolean.FALSE.equals(ForeignCode.get(outside::undecided, failed))) {
			itemViews.addAll(views(side -> itemView(outside, side), items, outside.container() != null, failed));
		}
		put(parts, ITEMS, itemViews);
		put(parts, FLUIDS, views(side -> outside.fluids(direction(side)), handler -> {
			CompoundTag view = new CompoundTag();
			view.put(STACKS, tanks(handler, registries));
			return view;
		}, false, failed));
		put(parts, ENERGY, views(side -> outside.energy(direction(side)), handler -> {
			CompoundTag view = new CompoundTag();
			view.putInt(COUNT, handler.getEnergyStored());
			return view;
		}, false, failed));
	}

	private static void put(CompoundTag parts, String key, ListTag views) {
		if (!views.isEmpty()) {
			parts.put(key, views);
		}
	}

	private interface View<T> {
		@Nullable T on(int side);
	}

	private interface Written<T> {
		CompoundTag of(T handler);
	}

	// Without a side a handler shows everything. Only where there is none is each side asked; the same handler is
	// written once.
	private static <T> ListTag views(View<T> handlers, Written<T> written, boolean container, Consumer<Throwable> failed) {
		ListTag views = new ListTag();
		List<T> known = new ArrayList<>();
		for (int side = container ? CONTAINER : NO_SIDE; side <= Direction.values().length; side++) {
			int from = side;
			T handler = ForeignCode.get(() -> handlers.on(from), failed);
			if (handler == null || known.contains(handler)) {
				continue;
			}
			known.add(handler);
			CompoundTag view = ForeignCode.get(() -> written.of(handler), failed);
			if (view != null) {
				view.putInt(SIDE, side);
				views.add(view);
			}
			if (side <= NO_SIDE) {
				break;
			}
		}
		return views;
	}

	@Nullable
	private static Direction direction(int side) {
		return side <= NO_SIDE ? null : Direction.values()[side - 1];
	}

	@Nullable
	private static IItemHandler itemView(Outside outside, int side) {
		if (side == EQUIPMENT) {
			return outside.equipment();
		}
		if (side == CONTAINER) {
			Container container = outside.container();
			return container != null ? new InvWrapper(container) : null;
		}
		IItemHandler handler = outside.items(direction(side));
		return handler != null && handler.getSlots() <= MAX_SLOTS ? handler : null;
	}

	private static ListTag stacks(IItemHandler handler, HolderLookup.Provider registries, @Nullable ResourceLocation in) {
		ListTag stacks = new ListTag();
		for (int slot = 0; slot < handler.getSlots(); slot++) {
			ItemStack stack = handler.getStackInSlot(slot);
			if (stack == null || stack.isEmpty()) {
				continue;
			}
			CompoundTag entry = new CompoundTag();
			entry.putInt(SLOT, slot);
			// a stack's own codec ends at 99, a drawer does not
			entry.putInt(COUNT, stack.getCount());
			Tag one = ForeignCode.get(() -> stack.copyWithCount(1).save(registries), failure -> LogOnce.warn(LOGGER,
					stack.getItem(), "World history: a stack of {} in {} cannot be saved; its slot is left alone", stack.getItem(), in,
					failure));
			if (one != null) {
				entry.put(STACK, one);
			}
			stacks.add(entry);
		}
		return stacks;
	}

	private static ListTag tanks(IFluidHandler handler, HolderLookup.Provider registries) {
		ListTag tanks = new ListTag();
		for (int tank = 0; tank < Math.min(handler.getTanks(), MAX_SLOTS); tank++) {
			FluidStack fluid = handler.getFluidInTank(tank);
			if (fluid != null && !fluid.isEmpty()) {
				CompoundTag entry = new CompoundTag();
				entry.putInt(SLOT, tank);
				entry.put(STACK, fluid.save(registries));
				tanks.add(entry);
			}
		}
		return tanks;
	}

	/**
	 * Everything the parts of a copy hold as items, in stacks of any size.
	 *
	 * @param proofItemsStay whether to leave out the items proof against Stands, those in a box too
	 */
	static List<ItemStack> items(CompoundTag parts, HolderLookup.Provider registries, boolean proofItemsStay) {
		return most(parts, registries, stack -> List.of(proofItemsStay ? StandProofHistory.withoutProof(stack, registries) : stack))
				.stacks();
	}

	/** Whether there was anywhere to look for items, be it empty. */
	public static boolean showsItems(CompoundTag parts) {
		return parts.contains(ITEMS, Tag.TAG_LIST);
	}

	/** @return whether the parts show any item. @param visit see {@link BlockCopies#forEachStack} */
	static boolean forEachStack(CompoundTag parts, ObjIntConsumer<CompoundTag> visit) {
		// two sides may show the same slot
		Map<Tag, Integer> most = new HashMap<>();
		for (Tag view : parts.getList(ITEMS, Tag.TAG_COMPOUND)) {
			Map<Tag, Integer> here = new HashMap<>();
			for (Tag element : ((CompoundTag) view).getList(STACKS, Tag.TAG_COMPOUND)) {
				CompoundTag entry = (CompoundTag) element;
				if (entry.contains(STACK, Tag.TAG_COMPOUND)) {
					here.merge(entry.get(STACK), entry.getInt(COUNT), Integer::sum);
				}
			}
			here.forEach((stack, count) -> most.merge(stack, count, Math::max));
		}
		most.forEach((stack, count) -> visit.accept((CompoundTag) stack, count));
		return !most.isEmpty();
	}

	public static boolean showsStacks(CompoundTag parts) {
		return forEachStack(parts, (stack, count) -> {});
	}

	/** Gets a stack and how many there are of it, and tells how many are left. */
	public interface Taker {
		int left(CompoundTag stack, int count);
	}

	/** Takes out some of what the parts show. Two sides may show the same slot, so each view has a taker of its own. */
	public static void lower(CompoundTag parts, Supplier<Taker> takers) {
		for (Tag view : parts.getList(ITEMS, Tag.TAG_COMPOUND)) {
			Taker taker = takers.get();
			((CompoundTag) view).getList(STACKS, Tag.TAG_COMPOUND).removeIf(element -> {
				CompoundTag entry = (CompoundTag) element;
				int count = entry.getInt(COUNT);
				int left = entry.contains(STACK, Tag.TAG_COMPOUND) ? taker.left(entry.getCompound(STACK), count) : count;
				entry.putInt(COUNT, left);
				return left < count && left == 0;
			});
		}
	}

	/** For a table: what the first parts show and the second do not. */
	static String missing(CompoundTag parts, CompoundTag again, HolderLookup.Provider registries) {
		List<String> missing = new ArrayList<>();
		for (ItemStack stack : beyond(items(parts, registries, false), items(again, registries, false))) {
			missing.add(stack.toString());
		}
		for (String kind : List.of(FLUIDS, ENERGY)) {
			if (!Objects.equals(parts.get(kind), again.get(kind))) {
				missing.add(kind);
			}
		}
		return String.join(", ", missing);
	}

	/** For a look at a type: gives it something of everything it takes. */
	static void fill(BlockEntity block) {
		fill(new OfBlock(block), PROBES);
	}

	/** A horse takes anything for a saddle and forgets all but a saddle. */
	static void fill(Entity being) {
		List<Item> probes = new ArrayList<>(PROBES);
		probes.addFirst(Items.SADDLE);
		fill(new OfBeing(being), probes);
	}

	private static void fill(Outside outside, List<Item> probes) {
		// a chest shows no places from a side while it does not stand in the world
		Consumer<Throwable> failed = failure -> LOGGER.debug("World history: {} did not take all it was given for a look at it: {}",
				outside.id(), failure.toString());
		for (int side = EQUIPMENT; side <= Direction.values().length; side++) {
			int from = side;
			ForeignCode.run(() -> {
				IItemHandler items = itemView(outside, from);
				for (int slot = 0; items != null && slot < Math.min(items.getSlots(), MAX_PROBED_SLOTS); slot++) {
					for (Item probe : probes) {
						if (!items.getStackInSlot(slot).isEmpty() || putIn(items, slot, new ItemStack(probe), 2) > 0) {
							break;
						}
					}
				}
			}, failed);
			if (side < NO_SIDE) {
				continue;
			}
			ForeignCode.run(() -> {
				IFluidHandler fluids = outside.fluids(direction(from));
				if (fluids != null && fluids.fill(new FluidStack(Fluids.WATER, 500), IFluidHandler.FluidAction.EXECUTE) == 0) {
					fluids.fill(new FluidStack(Fluids.LAVA, 500), IFluidHandler.FluidAction.EXECUTE);
				}
			}, failed);
			ForeignCode.run(() -> {
				IEnergyStorage energy = outside.energy(direction(from));
				if (energy != null) {
					energy.receiveEnergy(500, false);
				}
			}, failed);
		}
	}

	/** The items proof against Stands in the parts of a copy that are not among those already known from its own data. */
	public static List<ItemStack> protectedItems(CompoundTag parts, HolderLookup.Provider registries, List<ItemStack> known) {
		return beyond(most(parts, registries, StandProofHistory::looseStacks), known);
	}

	/** Those of the stacks that the parts do not show: {@link Rest#items} never names them. */
	public static List<ItemStack> unseen(CompoundTag parts, List<ItemStack> stacks, HolderLookup.Provider registries) {
		return beyond(stacks, items(parts, registries, false));
	}

	/** What the first stacks hold beyond the second. */
	public static List<ItemStack> beyond(List<ItemStack> stacks, List<ItemStack> known) {
		Counts all = new Counts();
		stacks.forEach(all::add);
		return beyond(all, known);
	}

	private static List<ItemStack> beyond(Counts all, List<ItemStack> known) {
		Counts counted = new Counts();
		known.forEach(counted::add);
		all.without(counted);
		return all.stacks();
	}

	// two sides may show the same slot
	private static Counts most(CompoundTag parts, HolderLookup.Provider registries, Function<ItemStack, List<ItemStack>> of) {
		Counts most = new Counts();
		for (Tag view : parts.getList(ITEMS, Tag.TAG_COMPOUND)) {
			Counts here = new Counts();
			for (Tag entry : ((CompoundTag) view).getList(STACKS, Tag.TAG_COMPOUND)) {
				of.apply(stack((CompoundTag) entry, registries)).forEach(here::add);
			}
			most.raiseTo(here);
		}
		return most;
	}

	private static ItemStack stack(CompoundTag entry, HolderLookup.Provider registries) {
		return entry.contains(STACK) ? ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE),
				entry.get(STACK)).result().map(one -> one.copyWithCount(entry.getInt(COUNT))).orElse(ItemStack.EMPTY)
				: ItemStack.EMPTY;
	}

	/**
	 * Puts stacks into the first places that take them.
	 *
	 * @return what did not fit
	 */
	static List<ItemStack> add(BlockEntity block, List<ItemStack> stacks) {
		return add(new OfBlock(block), stacks);
	}

	static List<ItemStack> add(Entity being, List<ItemStack> stacks) {
		return add(new OfBeing(being), stacks);
	}

	private static List<ItemStack> add(Outside outside, List<ItemStack> stacks) {
		List<ItemStack> left = new ArrayList<>();
		IItemHandler handler = ForeignCode.get(() -> Boolean.TRUE.equals(outside.undecided()) ? null
				: outside.container() != null ? new InvWrapper(outside.container()) : outside.items(null),
				failure -> LogOnce.warn(LOGGER, outside.type(), "World history: {} could not be asked for its places", outside.id(),
						failure));
		for (ItemStack stack : stacks) {
			int[] in = new int[1];
			if (handler != null) {
				ForeignCode.run(() -> {
					for (int slot = 0; slot < handler.getSlots() && in[0] < stack.getCount(); slot++) {
						in[0] += putIn(handler, slot, stack, stack.getCount() - in[0]);
					}
				}, failure -> LogOnce.warn(LOGGER, outside.type(), "World history: {} took a stack back only in part", outside.id(),
						failure));
			}
			if (in[0] < stack.getCount()) {
				left.add(stack.copyWithCount(stack.getCount() - in[0]));
			}
		}
		return left;
	}

	/**
	 * Empties every place in which something proof against Stands lies. For a thing that left the world and may come back as
	 * itself: whoever has that now has it.
	 *
	 * @return false if the thing still names some, which it would bring back a second time
	 */
	static boolean letGoOfProofItems(BlockEntity block, HolderLookup.Provider registries) {
		letGoOfProofItems(new OfBlock(block));
		return !StandProofHistory.hasProtectedContents(BlockCopies.take(block, registries, false), registries);
	}

	/** The same for a being. */
	public static boolean letGoOfProofItems(Entity being) {
		letGoOfProofItems(new OfBeing(being));
		CompoundTag now = EntityCopies.take(being, true);
		return now == null || !StandProofHistory.hasProtectedContents(now, being.registryAccess());
	}

	private static void letGoOfProofItems(Outside outside) {
		for (int side = EQUIPMENT; side <= Direction.values().length; side++) {
			int from = side;
			ForeignCode.run(() -> {
				IItemHandler items = outside.undecided() ? null : itemView(outside, from);
				for (int slot = 0; items != null && slot < items.getSlots(); slot++) {
					ItemStack stack = items.getStackInSlot(slot);
					if (!StandProofHistory.keepsStack(stack)) {
						continue;
					}
					if (items instanceof IItemHandlerModifiable modifiable) {
						modifiable.setStackInSlot(slot, ItemStack.EMPTY);
					}
					else {
						items.extractItem(slot, stack.getCount(), false);
					}
				}
			}, failure -> LogOnce.warn(LOGGER, outside.type(), "World history: {} does not let go of what it held", outside.id(),
					failure));
		}
	}

	// ---- putting back

	/** @param proofItemsStay whether what is protected from Stands stays with whoever has it now, and the parts bring none back */
	static Rest make(BlockEntity block, CompoundTag parts, HolderLookup.Provider registries, boolean proofItemsStay) {
		return make(new OfBlock(block), parts, registries, proofItemsStay);
	}

	static Rest make(Entity being, CompoundTag parts, HolderLookup.Provider registries, boolean proofItemsStay) {
		return make(new OfBeing(being), parts, registries, proofItemsStay);
	}

	private static Rest make(Outside outside, CompoundTag parts, HolderLookup.Provider registries, boolean proofItemsStay) {
		Rest rest = new Rest();
		Consumer<Throwable> failed = failure -> {
			rest.inexact = true;
			LogOnce.warn(LOGGER, outside.type(), "World history: what {} held could not be put back completely", outside.id(),
					failure);
		};
		Counts missing = new Counts();
		for (Tag element : parts.getList(ITEMS, Tag.TAG_COMPOUND)) {
			CompoundTag view = (CompoundTag) element;
			Wanted wanted = wanted(view, registries, proofItemsStay);
			IItemHandler handler = ForeignCode.get(() -> itemView(outside, view.getInt(SIDE)), failed);
			if (handler == null) {
				rest.unseen = true;
				continue;
			}
			List<ItemStack> homeless = proofItemsStay ? stayWhereTheyLie(handler, wanted, registries, failed) : List.of();
			ForeignCode.run(() -> {
				if (!sameItems(handler, wanted)) {
					putItems(handler, wanted);
				}
			}, failed);
			ForeignCode.run(() -> {
				Counts more = wanted.counts();
				Counts surplus = more.without(counts(handler, wanted));
				homeless.forEach(more::add);
				// two sides may show the same slot: what is missing in both is missing once
				missing.raiseTo(more);
				rest.inexact |= !surplus.isEmpty();
			}, failed);
		}
		rest.items.addAll(missing.stacks());
		for (Tag element : parts.getList(FLUIDS, Tag.TAG_COMPOUND)) {
			CompoundTag view = (CompoundTag) element;
			ForeignCode.run(() -> {
				IFluidHandler handler = outside.fluids(direction(view.getInt(SIDE)));
				rest.unseen |= handler == null;
				rest.inexact |= handler != null && !putFluids(handler, view.getList(STACKS, Tag.TAG_COMPOUND), registries);
			}, failed);
		}
		for (Tag element : parts.getList(ENERGY, Tag.TAG_COMPOUND)) {
			CompoundTag view = (CompoundTag) element;
			ForeignCode.run(() -> {
				IEnergyStorage storage = outside.energy(direction(view.getInt(SIDE)));
				rest.unseen |= storage == null;
				rest.inexact |= storage != null && !putEnergy(storage, view.getInt(COUNT), registries);
			}, failed);
		}
		return rest;
	}

	/** What each slot shall hold; a slot in {@link #unknown} held something that could not be saved and is left alone. */
	private record Wanted(SortedMap<Integer, ItemStack> slots, Set<Integer> unknown, boolean proofItemsStay) {
		ItemStack in(int slot) {
			return slots.getOrDefault(slot, ItemStack.EMPTY);
		}

		Counts counts() {
			Counts counts = new Counts();
			slots.values().forEach(counts::add);
			return counts;
		}
	}

	private static Wanted wanted(CompoundTag view, HolderLookup.Provider registries, boolean proofItemsStay) {
		SortedMap<Integer, ItemStack> slots = new TreeMap<>();
		Set<Integer> unknown = new HashSet<>();
		for (Tag element : view.getList(STACKS, Tag.TAG_COMPOUND)) {
			CompoundTag entry = (CompoundTag) element;
			ItemStack stack = stack(entry, registries);
			if (stack.isEmpty()) {
				unknown.add(entry.getInt(SLOT));
			}
			else {
				slots.put(entry.getInt(SLOT), stack);
			}
		}
		return new Wanted(slots, unknown, proofItemsStay);
	}

	/**
	 * Items proof against Stands shall be in the slots where they lie now, see {@link StandProofHistory#turnBack}.
	 *
	 * @return what finds no slot any more
	 */
	private static List<ItemStack> stayWhereTheyLie(IItemHandler handler, Wanted wanted, HolderLookup.Provider registries,
			Consumer<Throwable> failed) {
		List<ItemStack> homeless = new ArrayList<>();
		if (!ForeignCode.run(() -> {
			SortedMap<Integer, ItemStack> now = new TreeMap<>();
			for (int slot = 0; slot < handler.getSlots(); slot++) {
				ItemStack stack = handler.getStackInSlot(slot);
				if (stack != null && !stack.isEmpty() && !wanted.unknown().contains(slot)) {
					now.put(slot, stack);
				}
			}
			StandProofHistory.turnBack(wanted.slots(), now, IntStream.range(0, handler.getSlots())
					.filter(slot -> !wanted.unknown().contains(slot)), registries, homeless);
		}, failed)) {
			// nobody knows which of them are elsewhere by now
			wanted.slots().values().removeIf(StandProofHistory::keepsStack);
		}
		return homeless;
	}

	private static boolean leftAlone(Wanted wanted, int slot, ItemStack now) {
		return wanted.unknown().contains(slot) || staysItself(wanted, now);
	}

	private static boolean staysItself(Wanted wanted, ItemStack stack) {
		return wanted.proofItemsStay() && StandProofItems.isProtected(stack);
	}

	private static boolean sameItems(IItemHandler handler, Wanted wanted) {
		int slots = handler.getSlots();
		for (int slot = 0; slot < slots; slot++) {
			ItemStack now = handler.getStackInSlot(slot);
			if (!leftAlone(wanted, slot, now) && !ItemStack.matches(now, wanted.in(slot))) {
				return false;
			}
		}
		return wanted.slots().keySet().stream().allMatch(slot -> slot < slots);
	}

	private static void putItems(IItemHandler handler, Wanted wanted) {
		// from the last slot down: some storages close the gap an emptied slot leaves
		for (int slot = handler.getSlots() - 1; slot >= 0; slot--) {
			ItemStack now = handler.getStackInSlot(slot);
			ItemStack then = wanted.in(slot);
			if (leftAlone(wanted, slot, now) || ItemStack.matches(now, then)) {
				continue;
			}
			if (handler instanceof IItemHandlerModifiable modifiable) {
				int at = slot;
				ForeignCode.run(() -> modifiable.setStackInSlot(at, then.copy()), failure -> LOGGER.debug(
						"World history: slot {} of {} takes no stack directly", at, handler, failure));
				now = handler.getStackInSlot(slot);
			}
			boolean same = ItemStack.isSameItemSameComponents(now, then);
			int out = same ? now.getCount() - then.getCount() : now.getCount();
			while (out > 0) {
				int taken = handler.extractItem(slot, out, false).getCount();
				if (taken <= 0) {
					break;
				}
				out -= taken;
			}
		}
		for (int slot = 0; slot < handler.getSlots(); slot++) {
			ItemStack then = wanted.in(slot);
			ItemStack now = handler.getStackInSlot(slot);
			if (!then.isEmpty() && !leftAlone(wanted, slot, now)
					// one that stays may have moved on into such a gap
					&& (!staysItself(wanted, then) || missing(handler, wanted).holds(then))) {
				putIn(handler, slot, then,
						ItemStack.isSameItemSameComponents(now, then) ? then.getCount() - now.getCount() : then.getCount());
			}
		}
		// what its own slot would not take may fit in another
		for (ItemStack stack : missing(handler, wanted).stacks()) {
			int left = stack.getCount();
			for (int slot = 0; slot < handler.getSlots() && left > 0; slot++) {
				if (!wanted.unknown().contains(slot)) {
					left -= putIn(handler, slot, stack, left);
				}
			}
		}
	}

	private static int putIn(IItemHandler handler, int slot, ItemStack what, int count) {
		int in = 0;
		while (in < count) {
			ItemStack give = what.copyWithCount(Math.min(count - in, what.getMaxStackSize()));
			int taken = give.getCount() - handler.insertItem(slot, give.copy(), false).getCount();
			if (taken <= 0) {
				break;
			}
			in += taken;
		}
		return in;
	}

	private static Counts missing(IItemHandler handler, Wanted wanted) {
		Counts missing = wanted.counts();
		missing.without(counts(handler, wanted));
		return missing;
	}

	private static Counts counts(IItemHandler handler, Wanted wanted) {
		Counts counts = new Counts();
		for (int slot = 0; slot < handler.getSlots(); slot++) {
			if (!wanted.unknown().contains(slot)) {
				counts.add(handler.getStackInSlot(slot));
			}
		}
		return counts;
	}

	private static boolean putFluids(IFluidHandler handler, ListTag saved, HolderLookup.Provider registries) {
		Map<Integer, FluidStack> wanted = new HashMap<>();
		boolean known = true;
		for (Tag element : saved) {
			CompoundTag entry = (CompoundTag) element;
			FluidStack fluid = FluidStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), entry.get(STACK))
					.result().orElse(FluidStack.EMPTY);
			known &= !fluid.isEmpty();
			wanted.put(entry.getInt(SLOT), fluid);
		}
		if (sameFluids(handler, wanted)) {
			return known;
		}
		if (handler instanceof FluidTank tank) {
			// a tank may refuse a fluid from outside that its machine makes itself
			tank.setFluid(wanted.getOrDefault(0, FluidStack.EMPTY).copy());
			return known && sameFluids(handler, wanted);
		}
		for (int tank = 0; tank < handler.getTanks(); tank++) {
			FluidStack now = handler.getFluidInTank(tank);
			FluidStack then = wanted.getOrDefault(tank, FluidStack.EMPTY);
			int out = FluidStack.isSameFluidSameComponents(now, then) ? now.getAmount() - then.getAmount() : now.getAmount();
			if (!now.isEmpty() && out > 0) {
				handler.drain(now.copyWithAmount(out), IFluidHandler.FluidAction.EXECUTE);
			}
		}
		for (Map.Entry<Integer, FluidStack> entry : wanted.entrySet()) {
			FluidStack now = entry.getKey() < handler.getTanks() ? handler.getFluidInTank(entry.getKey()) : FluidStack.EMPTY;
			FluidStack then = entry.getValue();
			int in = FluidStack.isSameFluidSameComponents(now, then) ? then.getAmount() - now.getAmount() : then.getAmount();
			if (!then.isEmpty() && in > 0) {
				handler.fill(then.copyWithAmount(in), IFluidHandler.FluidAction.EXECUTE);
			}
		}
		return known && sameFluids(handler, wanted);
	}

	private static boolean sameFluids(IFluidHandler handler, Map<Integer, FluidStack> wanted) {
		int tanks = handler.getTanks();
		for (int tank = 0; tank < tanks; tank++) {
			FluidStack now = handler.getFluidInTank(tank);
			FluidStack then = wanted.getOrDefault(tank, FluidStack.EMPTY);
			if (now.isEmpty() ? !then.isEmpty() : !FluidStack.matches(now, then)) {
				return false;
			}
		}
		return wanted.keySet().stream().allMatch(tank -> tank < tanks);
	}

	private static boolean putEnergy(IEnergyStorage storage, int wanted, HolderLookup.Provider registries) {
		for (int step = 0; step < MAX_ENERGY_STEPS && storage.getEnergyStored() != wanted; step++) {
			int more = wanted - storage.getEnergyStored();
			if ((more > 0 ? storage.receiveEnergy(more, false) : storage.extractEnergy(-more, false)) <= 0) {
				break;
			}
		}
		if (storage.getEnergyStored() != wanted && storage instanceof EnergyStorage simple) {
			simple.deserializeNBT(registries, IntTag.valueOf(wanted));
		}
		return storage.getEnergyStored() == wanted;
	}

	/** How much of each item, whatever the stacks. */
	private static final class Counts {
		private final Object2LongOpenCustomHashMap<ItemStack> counts =
				new Object2LongOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);

		void add(ItemStack stack) {
			if (!stack.isEmpty()) {
				counts.addTo(stack.copyWithCount(1), stack.getCount());
			}
		}

		boolean isEmpty() {
			return counts.isEmpty();
		}

		boolean holds(ItemStack stack) {
			return counts.containsKey(stack);
		}

		void raiseTo(Counts other) {
			for (Object2LongMap.Entry<ItemStack> entry : other.counts.object2LongEntrySet()) {
				if (counts.getLong(entry.getKey()) < entry.getLongValue()) {
					counts.put(entry.getKey(), entry.getLongValue());
				}
			}
		}

		/** Takes off what the other holds. @return what the other holds beyond this */
		Counts without(Counts other) {
			Counts beyond = new Counts();
			for (Object2LongMap.Entry<ItemStack> entry : other.counts.object2LongEntrySet()) {
				long left = counts.getLong(entry.getKey()) - entry.getLongValue();
				if (left > 0L) {
					counts.put(entry.getKey(), left);
				}
				else {
					counts.removeLong(entry.getKey());
					if (left < 0L) {
						beyond.counts.put(entry.getKey(), -left);
					}
				}
			}
			return beyond;
		}

		List<ItemStack> stacks() {
			List<ItemStack> stacks = new ArrayList<>();
			for (Object2LongMap.Entry<ItemStack> entry : counts.object2LongEntrySet()) {
				for (long left = entry.getLongValue(); left > 0L; left -= Integer.MAX_VALUE) {
					stacks.add(entry.getKey().copyWithCount((int) Math.min(left, Integer.MAX_VALUE)));
				}
			}
			return stacks;
		}
	}
}
