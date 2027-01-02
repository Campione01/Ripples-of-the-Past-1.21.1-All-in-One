package rotp.core.subsystems.history.items;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch;
import rotp.core.api.history.ItemWatch.Holder;
import rotp.core.api.history.ItemWatch.Kind;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.mixin.history.CompoundContainerHistoryAccessor;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LooseStacks;
import rotp.core.subsystems.history.image.StackForms;
import rotp.core.subsystems.history.items.Difference.Became;
import rotp.core.subsystems.history.items.MoveList.How;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The one watch over the items of a running server, as {@link ItemWatch} describes it: it tells every open watch, and
 * the {@link MoveList} of the whole-world sessions. While nobody needs it nothing is looked at. Server thread.
 */
public final class ItemWatcher {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** So far apart are giver and taker at most: somebody throws an item, or draws it to them. */
	private static final double REACH_BLOCKS = 16.0;
	/** So near to a creature or a thing lies what falls out of it. */
	private static final double SPILL_BLOCKS = 4.0;

	/** Whether anybody needs it. Read by the event handlers before anything else. */
	static volatile boolean watching;

	private final class Watch implements ItemWatch {
		private final Account account;

		private Watch(Account account) {
			this.account = account;
		}

		@Override
		public void follow(Entity item) {
			ItemStack itself = HeldItems.itself(item);
			if (itself != null) {
				things.computeIfAbsent(item.getUUID(), uuid -> new Thing(item, itself.copy()));
			}
		}

		@Override
		public void look() {
			ItemWatcher.this.look();
		}

		@Override
		public void close() {
			watches.remove(this);
			refresh();
		}
	}

	/** An item that lies or flies by itself, or something that somebody set up out of an item. */
	private static final class Thing {
		/** Another object once it went through a portal, or its chunk was at rest. */
		private Entity entity;
		private final List<ItemStack> last = new ArrayList<>();
		@Nullable private ItemStack atPickup;
		private boolean cameJustNow;
		@Nullable private Holder bornOf;
		/** Whether the list of moves names it. What the world let fall is followed for a {@link Watch} only. */
		private boolean listed;

		/** @param last what it was at the last look; empty if it was not there */
		private Thing(Entity entity, ItemStack last) {
			this.entity = entity;
			this.last.add(last);
		}

		private List<ItemStack> now() {
			if (HeldItems.hasEnded(entity)) {
				return List.of();
			}
			ItemStack itself = HeldItems.itself(entity);
			return itself != null ? List.of(itself) : last;
		}

		/** Whether something took from it: a hopper empties a stack before it lets it go, and a fire does not. */
		private boolean wasTakenFrom() {
			ItemStack itself = HeldItems.itself(entity);
			return !HeldItems.hasEnded(entity) || itself != null && itself.isEmpty();
		}
	}

	private static final class OpenMenu {
		private final UUID player;
		private final AbstractContainerMenu menu;
		private final Holder holder;
		private final List<ItemStack> last;
		/** The slots of what was opened, as long as the menu has that many of them. */
		private List<Slot> slots = List.of();
		private int slotsOfMenu;
		/** What was in it as it closed; null while it is open. */
		@Nullable private List<ItemStack> atClose;

		private OpenMenu(ServerPlayer player, AbstractContainerMenu menu, Holder holder) {
			this.player = player.getUUID();
			this.menu = menu;
			this.holder = holder;
			last = new ArrayList<>();
			last.addAll(HeldItems.copies(contents()));
		}

		/** What is in the block or being that was opened. */
		private List<ItemStack> contents() {
			List<ItemStack> contents = ForeignCode.get(() -> {
				if (slotsOfMenu != menu.slots.size()) {
					slots = menu.slots.stream().filter(slot -> LooseStacks.isOfWhatWasOpened(menu, slot)).toList();
					slotsOfMenu = menu.slots.size();
				}
				return slots.stream().map(Slot::getItem).toList();
			}, failure -> LogOnce.warn(LOGGER, menu.getClass(), "World history: the menu {} cannot be read, so what "
					+ "goes into it or out of it is not counted", menu.getClass().getName(), failure));
			return contents != null ? contents : last;
		}

		private List<ItemStack> now() {
			return atClose != null ? atClose : contents();
		}
	}

	/** What each had at the last look, place by place, and what they wore the last time somebody asked. */
	private static final class Bag {
		private final List<ItemStack> last;
		private Map<ItemForm, Long> worn;

		private Bag(ServerPlayer player) {
			last = HeldItems.copies(HeldItems.of(player));
			worn = HeldItems.wornBy(player);
		}
	}

	/**
	 * What a player used since the last look, or what was broken since: something may have gone in or fallen out.
	 *
	 * @param before the block that was there; null for a being
	 */
	private record Reached(Holder holder, Set<UUID> by, List<ItemStack> last, Supplier<List<ItemStack>> now,
			@Nullable BlockState before) {}

	/** A block that a player made out of an item, whose form only the one knows who has one less of it now. */
	private record Placed(UUID by, Holder place, Item item) {}

	/** Somebody who has more of something than at the last look, or less. */
	private record Party(Holder holder, List<Vec3> at, Set<UUID> reachedBy, Difference difference,
			@Nullable ServerPlayer player, @Nullable Thing thing) {
		private Map<ItemForm, Long> change() {
			return difference.change;
		}

		private double distanceTo(Party other) {
			if (reachedInto(other) || other.reachedInto(this)) {
				return 0.0;
			}
			return holder.level() != other.holder.level() ? Double.MAX_VALUE : at.stream()
					.flatMapToDouble(one -> other.at.stream().mapToDouble(one::distanceTo))
					.min().orElse(Double.MAX_VALUE);
		}

		private boolean reachedInto(Party other) {
			return player != null && other.reachedBy.contains(player.getUUID());
		}

		/** How many more there are of each form, or how many fewer. */
		private Map<ItemForm, Long> counts(boolean more) {
			Map<ItemForm, Long> counts = new HashMap<>();
			change().forEach((form, count) -> {
				if (count > 0L == more) {
					counts.put(form, Math.abs(count));
				}
			});
			return counts;
		}
	}

	private record Pair(Party from, Party to, ItemForm form, double distance) {}
	private record Throw(Party from, Party to, ItemForm hand, ItemForm out, int changes, int wear, double distance) {
		/** A toss may wear a tool or close a cylinder. It cannot rename or enchant the item. */
		private static int changesBetween(ItemForm hand, ItemForm out) {
			var a = hand.components();
			var b = out.components();
			if (!Objects.equals(a.get(DataComponents.CUSTOM_NAME), b.get(DataComponents.CUSTOM_NAME))
					|| !Objects.equals(a.get(DataComponents.ITEM_NAME), b.get(DataComponents.ITEM_NAME))
					|| !Objects.equals(a.get(DataComponents.ENCHANTMENTS), b.get(DataComponents.ENCHANTMENTS))
					|| !Objects.equals(a.get(DataComponents.STORED_ENCHANTMENTS), b.get(DataComponents.STORED_ENCHANTMENTS))) {
				return -1;
			}
			int changes = b.size();
			for (var part : a.entrySet()) {
				var other = b.get(part.getKey());
				if (other == null) changes++;
				else if (other.equals(part.getValue())) changes--;
			}
			return changes;
		}
	}

	/**
	 * Somebody has just turned the world back: whom that reached used nothing up and made nothing, and what they have
	 * more or less of without another side to it went to the place where they are, or came from it.
	 *
	 * @param leftOut players it leaves as they are; what they had put into its place it may have handed back to them
	 * @param point   the game time it went back to
	 */
	private record Rewound(Predicate<Party> reached, Predicate<Party> leftOut, long point) {
		/** A whole-world rewind, of which the list of moves hears nothing. */
		private static final Rewound EVERYWHERE = new Rewound(party -> true, party -> false, Long.MIN_VALUE);

		private static Rewound of(RewindAppliedEvent event) {
			Predicate<Party> leftOut = party -> party.player() != null && event.isExcluded(party.player());
			return new Rewound(party -> party.holder().level() == event.getLevel()
					&& party.at().stream().anyMatch(event.getRegion()::contains) && !leftOut.test(party), leftOut,
					event.getRewindPoint());
		}
	}

	private final MinecraftServer server;
	private final List<Watch> watches = new ArrayList<>();
	/** For the whole-world sessions. */
	public final MoveList moves = new MoveList();
	private record HopperMove(Holder from, Holder to, ItemForm form, long count) {}
	private final List<HopperMove> hopperMoves = new ArrayList<>();
	private final Map<List<ItemStack>, Map<ItemForm, Long>> alreadyMoved = new IdentityHashMap<>();
	/** Like watching, refreshed only when sessions change. The machine hooks need this before looking at a slot. */
	public static volatile boolean surviving;
	private static volatile boolean notingOrigins;
	private final Map<UUID, Bag> bags = new HashMap<>();
	private final Map<UUID, Thing> things = new HashMap<>();
	private final List<OpenMenu> menus = new ArrayList<>();
	/**
	 * Entities that left a level and did not end: for another one, or with the player they carry. They join as if new.
	 */
	private final Set<UUID> away = new HashSet<>();
	// since the last look; by the being's UUID, or by the place
	private final Map<Object, Reached> reached = new LinkedHashMap<>();
	private final List<Placed> placed = new ArrayList<>();
	private final List<Entity> arrived = new ArrayList<>();
	private final List<Entity> gone = new ArrayList<>();
	/** The creature that let an item fall as it died, by the item's UUID. */
	private final Map<UUID, Holder> droppedBy = new HashMap<>();
	/** Discs made out of somebody's Stand, by their form, with whoever had it. */
	private final Map<ItemForm, Holder> putOut = new HashMap<>();

	public ItemWatcher(MinecraftServer server) {
		this.server = server;
	}

	/** No server runs, or another one. */
	public static void resetFlags() {
		watching = false;
		surviving = false;
		notingOrigins = false;
	}

	// ---- who needs it

	public ItemWatch watch(ItemWatch.Account account) {
		// what went from one to another until now is the business of those who are there already
		look();
		Watch watch = new Watch(account);
		watches.add(watch);
		refresh();
		// for whoever is new to it: what they have now is what they had at the beginning
		look();
		return watch;
	}

	/** Told whenever a whole-world session is opened, marked or closed. */
	public void keepMovesFor(Collection<WholeWorldSessionImpl> sessions) {
		surviving = sessions.stream().anyMatch(mark -> mark.request().survivesRewinds());
		notingOrigins = moves.keepFor(sessions);
		refresh();
	}

	private void refresh() {
		watching = !watches.isEmpty() || moves.isKept();
		if (!watching) {
			forgetAll();
		}
	}

	private void forgetAll() {
		bags.clear();
		things.clear();
		menus.clear();
		away.clear();
		clearReached();
	}

	private void clearReached() {
		hopperMoves.clear();
		alreadyMoved.clear();
		reached.clear();
		placed.clear();
		arrived.clear();
		gone.clear();
		droppedBy.clear();
		putOut.clear();
	}

	/** The level is gone, and with it what lies there. */
	public void forget(ServerLevel level) {
		things.values().removeIf(thing -> thing.entity.level() == level);
		menus.removeIf(menu -> menu.holder.level() == level);
		reached.values().removeIf(one -> one.holder().level() == level);
		placed.removeIf(one -> one.place().level() == level);
		arrived.removeIf(entity -> entity.level() == level);
		gone.removeIf(entity -> entity.level() == level);
		droppedBy.values().removeIf(holder -> holder.level() == level);
		putOut.values().removeIf(holder -> holder.level() == level);
	}

	/**
	 * The work of the safe point is over: what a whole-world rewind has changed is how things are now, and the list,
	 * which heard nothing of it, goes on from here.
	 */
	public void workDone() {
		if (moves.isDeaf()) {
			look(parties -> book(parties, Rewound.EVERYWHERE));
			moves.hearAgain();
		}
	}

	// ---- what the game tells

	@Nullable
	private static Holder storage(Object object, int slot) {
		if (object instanceof CompoundContainerHistoryAccessor pair) {
			int first = pair.jojo_ripples$first().getContainerSize();
			return slot < first ? storage(pair.jojo_ripples$first(), slot) : storage(pair.jojo_ripples$second(), slot - first);
		}
		if (object instanceof Entity entity && entity.level() instanceof ServerLevel) return holderOf(entity);
		return object instanceof BlockEntity block && block.getLevel() instanceof ServerLevel level
				? place(level, block.getBlockPos()) : null;
	}

	public static void hopper(Object source, int sourceSlot, Object destination, int slot, ItemStack stack, int count) {
		if (!surviving) return;
		// A block handler without a block entity has a null owner. Use the cell NeoForge selected.
		Holder giver = storage(LithiumHopperMove.source(source, destination), sourceSlot);
		Holder taker = storage(destination, slot);
		Holder from = source == null && taker != null && destination instanceof Hopper hopper
				? place(taker.level(), BlockPos.containing(hopper.getLevelX(), hopper.getLevelY() + 1, hopper.getLevelZ())) : giver;
		Holder to = destination == null && giver != null && source instanceof HopperBlockEntity hopper
				? place(giver.level(), hopper.getBlockPos().relative(hopper.getBlockState().getValue(HopperBlock.FACING))) : taker;
		if (from == null || to == null) return;
		HistoryRuntime runtime = HistoryRuntime.of(to.level().getServer());
		if (runtime == null || !runtime.items.followsRewinds()) return;
		ItemWatcher watcher = runtime.items;
		ItemForm.forEach(stack.copyWithCount(count), to.level().registryAccess(), (form, amount) -> {
			watcher.hopperMoves.add(new HopperMove(from, to, form, amount));
			if (giver != null) watcher.observed(giver, form, -amount);
			if (taker != null) watcher.observed(taker, form, amount);
		});
	}

	/** A rewind with its own book of transfers has committed. Its matched changes must not be counted a second time. */
	public boolean followsRewinds() {
		return surviving && !moves.isDeaf();
	}

	public void reversed(Holder from, Holder to, ItemForm form, ItemForm back, long count) {
		if (!followsRewinds()) return;
		if (!from.equals(to)) moves.moved(from, to, form, count, How.REWIND);
		if (!form.equals(back)) moves.changed(moves.sideOf(to), form, back, count);
		observed(from, form, -count);
		observed(to, back, count);
	}

	/** Only discount the move from comparisons already open at the time of the transfer. */
	private void observed(Holder holder, ItemForm form, long count) {
		Bag bag = bags.get(holder.being());
		if (bag != null) discount(bag.last, form, count);
		Thing thing = things.get(holder.being());
		if (thing != null) {
			thing.listed = true;
			discount(thing.last, form, count);
		}
		Reached one = reached.get(holder.being() != null ? holder.being() : holder);
		if (one != null) discount(one.last(), form, count);
		for (OpenMenu open : menus) {
			if (open.atClose == null && moves.sideOf(open.holder).equals(moves.sideOf(holder))) {
				discount(open.last, form, count);
			}
		}
	}

	private void discount(List<ItemStack> last, ItemForm form, long count) {
		HeldItems.add(alreadyMoved.computeIfAbsent(last, ignored -> new HashMap<>()), form, -count);
	}

	void joined(Entity entity, boolean fromDisk) {
		UUID uuid = entity.getUUID();
		boolean isNew = !away.remove(uuid) && !fromDisk;
		Thing known = things.get(uuid);
		if (known != null) {
			known.entity = entity;
		}
		else if (isNew && HeldItems.itself(entity) != null) {
			Thing thing = new Thing(entity, ItemStack.EMPTY);
			thing.cameJustNow = true;
			if (moves.notesOrigins() && entity instanceof ItemEntity item) {
				thing.bornOf = bornOf(item);
			}
			things.put(uuid, thing);
		}
		else if (isNew) {
			arrived.add(entity);
		}
	}

	/** During an explosion the block entity is still there when its contents fall out. */
	@Nullable
	private static Holder bornOf(ItemEntity item) {
		if (item.getOwner() instanceof LivingEntity thrower && !(thrower instanceof Player) && !(thrower instanceof StandEntity)) {
			return holderOf(thrower);
		}
		ServerLevel level = (ServerLevel) item.level();
		for (ItemFrame frame : level.getEntitiesOfClass(ItemFrame.class, new AABB(item.blockPosition()))) {
			return holderOf(frame);
		}
		for (BlockPos pos : BlockPos.withinManhattan(item.blockPosition(), 1, 1, 1)) {
			BlockEntity block = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
			if (block != null && (pos.equals(item.blockPosition()) || block instanceof VaultBlockEntity
					|| block instanceof TrialSpawnerBlockEntity || block instanceof BrushableBlockEntity
					|| ejectsInto(block.getBlockState(), pos, item.blockPosition()))) {
				return place(level, pos);
			}
		}
		return null;
	}

	private static boolean ejectsInto(BlockState state, BlockPos pos, BlockPos landing) {
		return state.getBlock() instanceof DispenserBlock && pos.relative(state.getValue(DispenserBlock.FACING)).equals(landing)
				|| state.getBlock() instanceof CrafterBlock && pos.relative(state.getValue(BlockStateProperties.ORIENTATION).front()).equals(landing);
	}

	/** It left its level and did not end, and not with its chunk. */
	void wentAway(Entity entity) {
		away.add(entity.getUUID());
	}

	/** It goes for good. */
	void ended(Entity entity) {
		gone.add(entity);
		// what lies around a creature that blew up fell out of the blocks
		if (HeldItems.itself(entity) == null && (entity instanceof ArmorStand || !(entity instanceof LivingEntity))) {
			reach(holderOf(entity), null, List::of, null);
		}
	}

	void dropped(LivingEntity creature, Collection<ItemEntity> items) {
		Holder holder = holderOf(creature);
		items.forEach(item -> droppedBy.put(item.getUUID(), holder));
	}

	/** Somebody's Stand was just put onto a disc: whoever has that at the next look has it from them. */
	public void putOnDisc(LivingEntity user, ItemStack disc) {
		if (moves.isKept()) {
			HeldItems.counted(disc, server.registryAccess()).keySet().forEach(form -> putOut.put(form, holderOf(user)));
		}
	}

	/** A projectile can take wear and be picked up between two looks. */
	void pickedUp(Entity item, ItemStack before) {
		things.computeIfAbsent(item.getUUID(), uuid -> new Thing(item, before)).atPickup = before;
	}

	/** Only the outer stack changes form under this UUID. Its contents and any difference in count still move. */
	private void followForm(Thing thing, ItemStack was, ItemStack now, Difference difference) {
		if (was.isEmpty() || now.isEmpty() || !ItemStack.isSameItem(was, now)
				|| ItemStack.isSameItemSameComponents(was, now)) return;
		ItemForm from = outerForm(was);
		ItemForm to = outerForm(now);
		if (from == null || to == null || from.equals(to)) return;
		moves.changed(moves.sideOf(holderOf(thing.entity)), from, to, was.getCount());
		HeldItems.add(difference.change, from, was.getCount());
		HeldItems.add(difference.change, to, -was.getCount());
	}

	@Nullable
	private ItemForm outerForm(ItemStack stack) {
		List<ItemForm> forms = new ArrayList<>();
		ItemForm.forEach(stack, server.registryAccess(), (form, count) -> forms.add(form));
		return forms.isEmpty() ? null : forms.getFirst();
	}

	/** A creature hands over an item it stored as a flag, so only the player's gain is visible. */
	public static void handed(LivingEntity giver, ServerPlayer player, ItemStack stack) {
		ItemWatcher watcher = origins(player.getServer());
		if (watcher == null) return;
		Holder from = holderOf(giver);
		Holder to = holderOf(player);
		ItemForm.forEach(stack, player.registryAccess(), (form, count) -> {
			watcher.moves.born(from, to, form, count, How.TRANSFER);
			watcher.observed(to, form, count);
		});
	}

	/** A take outside the player's usual pickup event. Pass the original stack for a hand that emptied it
	 * or for a direct transfer with no take packet. */
	public static void took(LivingEntity taker, Entity loose, int amount, @Nullable ItemStack original) {
		if (!notingOrigins || !(loose.level() instanceof ServerLevel level)) return;
		// The player's event and Stand.touch already supplied the stack before LivingEntity.take.
		if (original == null && loose instanceof ItemEntity && (taker instanceof ServerPlayer || taker instanceof StandEntity)) return;
		ItemWatcher watcher = origins(level.getServer());
		if (watcher == null) return;
		ItemStack stack = original != null ? original : HeldItems.itself(loose);
		if (stack == null) return;
		if (taker instanceof StandEntity || taker instanceof ServerPlayer && !(loose instanceof ItemEntity)) {
			// The user's bag includes both hands of the Stand. The next comparison sees the gain.
			watcher.pickedUp(loose, stack.copy());
			return;
		}
		// A fox takes one and reports what is left after moving it to its mouth.
		ItemStack taken = taker instanceof Fox && amount == 0 ? taker.getMainHandItem() : stack.copyWithCount(amount);
		Holder from = holderOf(loose);
		Holder to = holderOf(taker);
		ItemForm.forEach(taken, level.registryAccess(), (form, count) -> {
			watcher.moves.born(from, to, form, count, How.TRANSFER);
			watcher.observed(from, form, -count);
			if (!(taker instanceof ServerPlayer)) watcher.observed(to, form, count);
		});
	}

	/** The old body is about to go, and what the new one has came with it. Without this it would come out of nothing. */
	public void turned(Entity from, Entity into) {
		if (!moves.notesOrigins()) return;
		Holder before = holderOf(from);
		Holder after = holderOf(into);
		HeldItems.of(into).forEach(stack -> ItemForm.forEach(stack, server.registryAccess(), (form, count) -> {
			moves.born(before, after, form, count, How.TURNED);
			observed(before, form, -count);
		}));
	}

	/** One result per take, even when a quick move repeats the recipe. The grid still holds the ingredients. */
	void crafted(ServerPlayer player, Container grid, ItemStack result) {
		Map<ItemForm, Long> used = new HashMap<>();
		for (int slot = 0; slot < grid.getContainerSize(); slot++) {
			ItemForm.forEach(grid.getItem(slot).copyWithCount(1), server.registryAccess(),
					(form, count) -> HeldItems.add(used, form, count));
		}
		Map<ItemForm, Long> made = new LinkedHashMap<>();
		ItemForm.forEach(result, server.registryAccess(), made::put);
		if (!made.isEmpty()) {
			moves.crafted(holderOf(player), made.keySet().iterator().next(), result.getCount(), used);
		}
	}

	@Nullable
	private static Entity userOf(@Nullable Entity by) {
		if (by instanceof ServerPlayerLivingWrapper wrapper && wrapper.getEntity() instanceof StandEntity stand) {
			return stand.getUser();
		}
		return by instanceof StandEntity stand ? stand.getUser() : by;
	}

	@Nullable
	private static UUID userId(ServerPlayer player) {
		Entity user = userOf(player);
		return user != null ? user.getUUID() : null;
	}

	void used(ServerPlayer player, Entity being) {
		reach(holderOf(being), userId(player), () -> HeldItems.of(being), null);
	}

	void used(ServerPlayer player, ServerLevel level, BlockPos pos) {
		Holder place = place(level, pos);
		reach(place, userId(player), () -> HeldItems.of(level, place.pos()), level.getBlockState(pos));
	}

	private void reach(Holder holder, @Nullable UUID by, Supplier<List<ItemStack>> contents,
			@Nullable BlockState before) {
		Reached known = reached.computeIfAbsent(holder.being() != null ? holder.being() : holder,
				key -> new Reached(holder, new HashSet<>(), new ArrayList<>(contents.get()), contents, before));
		if (by != null) {
			known.by().add(by);
		}
	}

	/** @param by the player, or their Stand */
	void placed(@Nullable Entity by, ServerLevel level, BlockPos pos) {
		Entity user = userOf(by);
		if (user instanceof ServerPlayer player) {
			Holder place = place(level, pos);
			BlockState state = level.getBlockState(pos);
			placed.add(new Placed(player.getUUID(), place, state.getBlock().asItem()));
			// what is in it came with it
			reached.putIfAbsent(place, new Reached(place, new HashSet<>(Set.of(player.getUUID())), new ArrayList<>(),
					() -> HeldItems.of(level, place.pos()), state));
		}
	}

	void opened(ServerPlayer player, AbstractContainerMenu menu) {
		// the hands of their Stand have a menu of their own beside the one that is open
		if (menu == player.containerMenu) {
			opened(player, menu,
					new Holder(Kind.ELSEWHERE, player.getUUID(), player.serverLevel(), player.blockPosition()));
		}
	}

	/** @param unknown who has what is in the menu if nothing tells */
	private void opened(ServerPlayer player, AbstractContainerMenu menu, Holder unknown) {
		if (menu != player.inventoryMenu) {
			menus.add(new OpenMenu(player, menu, whatOpened(player, menu, unknown)));
		}
	}

	void closed(AbstractContainerMenu menu) {
		for (OpenMenu open : menus) {
			if (open.menu == menu && open.atClose == null) {
				open.atClose = HeldItems.copies(open.contents());
			}
		}
	}

	private Holder whatOpened(ServerPlayer player, AbstractContainerMenu menu, Holder unknown) {
		for (Slot slot : menu.slots) {
			if (slot.container instanceof BlockEntity block && block.getLevel() instanceof ServerLevel level) {
				return place(level, block.getBlockPos());
			}
			if (slot.container instanceof Entity entity) {
				return holderOf(entity);
			}
		}
		Holder last = null;
		for (Reached one : reached.values()) {
			// a click on the ground comes before the use of what is in the hand
			if (one.by().contains(player.getUUID())
					&& (one.holder().being() != null || player.level().getBlockEntity(one.holder().pos()) != null)) {
				last = one.holder();
			}
		}
		return last != null ? last : player.getVehicle() != null ? holderOf(player.getVehicle()) : unknown;
	}

	/** The player logs out, and takes along what they have. */
	void left(ServerPlayer player) {
		look();
		forget(player.getUUID());
	}

	/** What the player has now is not what they had, and nobody gave or took it. */
	public void forget(UUID player) {
		bags.remove(player);
		menus.removeIf(open -> open.player.equals(player));
	}

	@Nullable
	private static ItemWatcher origins(MinecraftServer server) {
		HistoryRuntime runtime = watching ? HistoryRuntime.of(server) : null;
		return runtime != null && runtime.items.moves.notesOrigins() ? runtime.items : null;
	}

	/** The maker's record holds the material until the return, even when the material was a loose stack. */
	public static void givenLife(LivingEntity maker, @Nullable Entity holder, @Nullable BlockPos pos, ItemStack material) {
		ItemWatcher watcher = origins(maker.getServer());
		if (watcher == null || holder == maker || holder == null && pos == null) return;
		Holder to = holderOf(maker);
		Holder from = holder != null ? holderOf(holder) : place(to.level(), pos);
		ItemForm.forEach(material, maker.registryAccess(), (form, count) -> {
			watcher.moves.born(from, to, form, count, How.TRANSFER);
			watcher.observed(from, form, -count);
		});
	}

	/** A loose projectile already saves its own item. A boat saves only the cargo. */
	public static void lifeformEntity(Entity before, Entity after, ItemStack own, CompoundTag saved) {
		ItemWatcher watcher = origins(before.getServer());
		if (watcher == null) return;
		Holder from = holderOf(before);
		Holder to = holderOf(after);
		Map<ItemForm, Long> inventory = new HashMap<>();
		EntityCopies.forEachStackAnywhere(saved, (stack, size) -> StackForms.forEach(stack, size, before.registryAccess(),
				(form, count) -> HeldItems.add(inventory, form, count)));
		if (!saved.contains("HasBeenShot") || inventory.isEmpty()) {
			ItemForm.forEach(own, before.registryAccess(), (form, count) -> HeldItems.add(inventory, form, count));
		}
		inventory.forEach((form, count) -> {
			watcher.moves.born(from, to, form, count, How.TRANSFER);
			if (!(before instanceof LivingEntity)) watcher.observed(from, form, -count);
		});
	}

	/** Only the block itself is placed. Without room even that goes through the shell as a drop. */
	public static void lifeformBlock(ServerLevel level, BlockPos pos, BlockState block, @Nullable CompoundTag contents,
			UUID maker, boolean returned, @Nullable Entity dropping) {
		ItemWatcher watcher = origins(level.getServer());
		if (watcher == null) return;
		Holder place = place(level, pos);
		Entity user = level.getEntity(maker);
		Holder owner = user != null ? holderOf(user) : new Holder(Kind.PLAYER, maker, level, pos);
		Holder from = returned ? owner : place;
		Holder to = dropping != null ? holderOf(dropping) : returned ? place : owner;
		ItemForm.forEach(new ItemStack(block.getBlock()), level.registryAccess(),
				(form, count) -> watcher.moves.born(from, to, form, count, dropping == null ? How.SET : How.TRANSFER));
		if (contents != null) {
			Map<ItemForm, Long> inventory = new HashMap<>();
			BlockCopies.forEachStack(contents, (stack, size) -> StackForms.forEach(stack, size, level.registryAccess(),
					(form, count) -> HeldItems.add(inventory, form, count)));
			inventory.forEach((form, count) -> {
				watcher.moves.born(from, to, form, count, How.TRANSFER);
				if (dropping == null) watcher.observed(place, form, returned ? count : -count);
			});
		}
	}

	/** A copy out of memory keeps its material under its own id until it next joins. */
	public static void awaitingReturn(Entity maker, UUID copy, ItemStack source) {
		ItemWatcher watcher = origins(maker.getServer());
		if (watcher == null) return;
		Holder from = holderOf(maker);
		Holder to = new Holder(Kind.BEING, copy, from.level(), from.pos());
		ItemForm.forEach(source, maker.registryAccess(), (form, count) ->
				watcher.moves.born(from, to, form, count, How.TRANSFER));
	}

	/** During reversal the shell holds what the maker's record held until then. */
	public static void returning(Entity shell, @Nullable LivingEntity maker, ItemStack source, @Nullable CompoundTag saved) {
		ItemWatcher watcher = origins(shell.getServer());
		if (watcher == null) return;
		Holder to = holderOf(shell);
		Holder from;
		if (saved != null) {
			UUID id = EntityImages.uuidOf(saved);
			if (EntityType.by(saved).orElse(null) != EntityType.ITEM) {
				if (maker != null) lifeformEntity(maker, shell, source, saved);
				return;
			}
			if (maker == null && id == null) return;
			// The same loose stack comes back under its own id. Its picture shows only one item.
			from = maker != null ? holderOf(maker) : new Holder(Kind.ITEM, id, to.level(), to.pos());
			source = ItemStack.parseOptional(shell.registryAccess(), saved.getCompound("Item"));
		}
		else {
			if (maker == null || source.isEmpty()) return;
			from = holderOf(maker);
		}
		ItemForm.forEach(source, shell.registryAccess(), (form, count) ->
				watcher.moves.born(from, to, form, count, How.TRANSFER));
	}

	/** Start with the returned stack already there, even if somebody picks it up in this tick. */
	public static void returned(ItemEntity item, @Nullable Entity from) {
		ItemWatcher watcher = origins(item.getServer());
		if (watcher == null) return;
		if (from == null) {
			watcher.things.put(item.getUUID(), new Thing(item, item.getItem().copy()));
		}
		else {
			watcher.laid(watcher.moves.sideOf(holderOf(from)), item);
		}
	}

	/** What a rewind gave back and nobody had room for: the list goes on following it. */
	public void laid(MoveList.Side owner, ItemEntity item) {
		if (moves.isKept() && !item.isRemoved()) {
			Thing thing = new Thing(item, item.getItem().copy());
			thing.listed = true;
			things.put(item.getUUID(), thing);
			moves.laid(owner, holderOf(item), item.getItem(), server.registryAccess());
		}
	}

	// ---- once a tick, and before anything is settled

	public void look() {
		look(parties -> book(parties, false));
	}

	void turnedBack(RewindAppliedEvent event) {
		// a whole-world rewind tells it level by level once all of them are back
		look(parties -> book(parties, moves.isDeaf() ? Rewound.EVERYWHERE : Rewound.of(event)));
	}

	/** All that has changed since the last look somebody undid out of a record of their own. */
	void undone() {
		look(this::bookUndone);
	}

	/** A write has changed what these places hold, by packed position, see {@link ItemWatch.Account#written}. */
	public void written(ServerLevel level, LongSet places, long point) {
		if (watches.isEmpty()) {
			return;
		}
		look();
		ForeignCode.run(() -> {
			for (long pos : places) {
				Holder place = place(level, BlockPos.of(pos));
				tell(account -> account.written(place, point));
			}
		}, failure -> LogOnce.error(LOGGER, failure.getClass(), "World history: an account of items could not be told "
				+ "what a write has changed", failure));
	}

	private void look(Consumer<List<Party>> booking) {
		if (watching && !ForeignCode.run(() -> compare(booking), failure -> LogOnce.error(LOGGER, failure.getClass(),
				"World history: it cannot be told who has what now, so what went from one to another since the last look "
						+ "is not counted", failure))) {
			forgetAll();
		}
	}

	private void compare(Consumer<List<Party>> booking) {
		List<Party> parties = new ArrayList<>();
		for (ServerPlayer player : players()) {
			Bag bag = bags.get(player.getUUID());
			if (bag == null) {
				bags.put(player.getUUID(), new Bag(player));
				opened(player, player.containerMenu, place(player.serverLevel(), player.blockPosition()));
				continue;
			}
			Difference difference = difference(bag.last, HeldItems.of(player));
			if (difference != null) {
				parties.add(new Party(holderOf(player), placesOf(player), Set.of(), difference, player, null));
			}
		}
		for (Reached one : reached.values()) {
			addPlace(parties, one.holder(), one.by(), difference(one.last(), one.now().get()));
		}
		for (OpenMenu menu : menus) {
			addPlace(parties, menu.holder, Set.of(menu.player), difference(menu.last, menu.now()));
		}
		for (Thing thing : things.values()) {
			ItemStack was = thing.last.getFirst();
			List<ItemStack> now = thing.now();
			Difference difference = difference(thing.last, now);
			ItemStack atPickup = thing.atPickup;
			thing.atPickup = null;
			if (difference != null) {
				if (moves.notesOrigins() && (atPickup != null || !now.isEmpty())) {
					followForm(thing, was, atPickup != null ? atPickup : now.getFirst(), difference);
				}
				parties.add(new Party(holderOf(thing.entity), List.of(thing.entity.position()), Set.of(), difference,
						null, thing));
			}
		}
		bookPutOut(parties);
		if (!parties.isEmpty()) {
			booking.accept(parties);
		}
		for (HopperMove move : hopperMoves) {
			tell(account -> account.moved(move.from(), move.to(), move.form(), move.count()));
			moves.moved(move.from(), move.to(), move.form(), move.count(), How.HOPPER);
		}

		things.values().removeIf(thing -> HeldItems.hasEnded(thing.entity) || !thing.listed && watches.isEmpty());
		things.values().forEach(thing -> thing.cameJustNow = false);
		for (Entity entity : gone) {
			// one with its UUID is the same, put back by a rewind
			if (((ServerLevel) entity.level()).getEntity(entity.getUUID()) == null) {
				tell(account -> account.ended(entity.getUUID()));
			}
		}
		if (!menus.isEmpty()) {
			Set<AbstractContainerMenu> open = Collections.newSetFromMap(new IdentityHashMap<>());
			players().forEach(player -> open.add(player.containerMenu));
			menus.removeIf(menu -> menu.atClose != null || !open.contains(menu.menu));
		}
		clearReached();
	}

	private static void addPlace(List<Party> parties, Holder holder, Set<UUID> reachedBy,
			@Nullable Difference difference) {
		if (difference != null) {
			parties.add(new Party(holder, List.of(Vec3.atCenterOf(holder.pos())), reachedBy, difference, null, null));
		}
	}

	/** Only the list of moves hears whose Stand is on a new disc: for an account there was no such item before. */
	private void bookPutOut(List<Party> parties) {
		putOut.forEach((form, user) -> {
			Party taker = parties.stream().filter(party -> party.change().getOrDefault(form, 0L) > 0L).findFirst()
					.orElse(null);
			// where nobody looks it goes with the world
			Holder to = taker != null ? taker.holder()
					: new Holder(Kind.ITEM, UUID.randomUUID(), user.level(), user.pos());
			if (moves.moved(user, to, form, 1L) && taker != null && taker.thing() != null) {
				taker.thing().listed = true;
			}
		});
	}

	private void book(List<Party> parties, Rewound rewound) {
		Map<Boolean, List<Party>> turnedBack = parties.stream()
				.collect(Collectors.partitioningBy(rewound.reached()));
		bookTurnedBack(turnedBack.get(true), rewound.point());
		List<Party> others = turnedBack.get(false);
		bookOtherSides(others, false);
		others.stream().filter(rewound.leftOut()).forEach(party -> bookHandedBack(party, rewound.point()));
		bookRest(others, false);
	}

	private void bookHandedBack(Party party, long point) {
		if (!party.player().hasInfiniteMaterials()) {
			bookFound(party, place(party.holder().level(), party.holder().pos()));
		}
		party.counts(true).forEach((form, count) -> {
			moves.turnedBack(party.holder(), form, count, point);
			party.change().remove(form);
		});
	}

	/** The list of moves has to know what is in whose hands again, and since when, and not by whose loss. */
	private void bookTurnedBack(List<Party> parties, long point) {
		for (Party party : parties) {
			if (party.player() != null) {
				Map<ItemForm, Long> change = new HashMap<>(party.change());
				for (Became one : party.difference().became) {
					if (change.getOrDefault(one.from(), 0L) < 0L && change.getOrDefault(one.to(), 0L) > 0L) {
						HeldItems.add(change, one.from(), 1L);
						HeldItems.add(change, one.to(), -1L);
						moves.made(party.holder(), Map.of(one.from(), 1L), Map.of(one.to(), 1L));
					}
				}
				change.forEach((form, more) -> moves.turnedBack(party.holder(), form, more, point));
				party.difference().boxes.forEach(box -> moves.parted(party.holder(), box.stack()));
			}
		}
		boolean deaf = moves.isDeaf();
		moves.goDeaf();
		try {
			book(parties, true);
		}
		finally {
			if (!deaf) {
				moves.hearAgain();
			}
		}
	}

	private void bookUndone(List<Party> parties) {
		bookPairs(parties, true);
		parties.stream().filter(party -> party.player() != null || party.thing() != null).forEach(party -> {
			for (Became one : party.difference().became) {
				if (bookChanged(party, one.from(), one.to(), 1L, true)) {
					unmade(party, Map.of(one.from(), 1L), Map.of(one.to(), 1L));
				}
			}
			unmade(party, party.counts(false), party.counts(true));
		});
	}

	private void book(List<Party> parties, boolean turnedBack) {
		bookOtherSides(parties, turnedBack);
		bookRest(parties, turnedBack);
	}

	/** What went from one to another. */
	private void bookOtherSides(List<Party> parties, boolean turnedBack) {
		bookDropped(parties);
		bookSetUp(parties);
		// what a player wears is theirs, also if it is shown by a menu that nobody knows where it keeps things
		List<Party> known = new ArrayList<>(parties);
		known.removeIf(party -> party.holder().kind() == Kind.ELSEWHERE);
		bookPairs(known, false);
		// what is most of all that happens in a bag needs no look at what is worn
		known.stream().filter(party -> party.player() != null).forEach(party -> party.difference().became.stream()
				.filter(Became::isWear).forEach(one -> bookChanged(party, one.from(), one.to(), 1L, turnedBack)));
		known.addAll(wardrobes(known));
		bookPairs(known, false);
		parties.stream().filter(party -> party.holder().kind() == Kind.ELSEWHERE).forEach(known::add);
		bookPairs(known, false);
		if (moves.notesOrigins()) bookThrows(known);
	}

	private void bookRest(List<Party> parties, boolean turnedBack) {
		parties.forEach(party -> bookRest(party, turnedBack));
		parties.stream().filter(party -> party.player() != null)
				.forEach(party -> party.difference().boxes.forEach(box -> moves.parted(party.holder(), box.stack())));
	}

	/** What a creature let fall as it died. */
	private void bookDropped(List<Party> parties) {
		for (Party party : parties) {
			Holder creature = droppedBy.get(party.holder().being());
			if (creature != null) {
				book(party, creature, null);
				party.change().clear();
			}
		}
	}

	/** What a player has one less of stands there as a block now, or as a boat, a frame, a stand. */
	private void bookSetUp(List<Party> parties) {
		List<Party> players = parties.stream().filter(party -> party.player() != null).toList();
		if (players.isEmpty()) {
			return;
		}
		for (Placed one : placed) {
			players.stream().filter(party -> party.player().getUUID().equals(one.by())).findFirst()
					.ifPresent(party -> setUp(party, one.item(), one.place()));
		}
		for (Entity entity : arrived) {
			ItemStack item = ForeignCode.get(entity::getPickResult, failure -> LogOnce.warn(LOGGER, entity.getType(),
					"World history: {} does not say what item it is made of, so that is not counted", entity.getType(),
					failure));
			if (item == null || item.isEmpty()) {
				continue;
			}
			Party there = new Party(holderOf(entity), List.of(entity.position()), Set.of(), new Difference(), null,
					null);
			List<Party> nearestFirst = players.stream().filter(party -> party.distanceTo(there) <= REACH_BLOCKS)
					.sorted(Comparator.comparingDouble(there::distanceTo)).toList();
			for (Party party : nearestFirst) {
				ItemForm form = setUp(party, item.getItem(), there.holder());
				if (form != null) {
					Thing thing = new Thing(entity, form.stack(1));
					thing.listed = true;
					things.put(entity.getUUID(), thing);
					break;
				}
			}
		}
	}

	/** @return what the player gave for it; null if they have no less of such an item */
	@Nullable
	private ItemForm setUp(Party player, Item item, Holder what) {
		for (Map.Entry<ItemForm, Long> less : player.change().entrySet()) {
			ItemForm form = less.getKey();
			if (less.getValue() < 0L && form.item() == item) {
				tell(account -> account.moved(player.holder(), what, form, 1L));
				moves.moved(player.holder(), what, form, 1L, How.SET);
				HeldItems.add(player.change(), form, 1L);
				return form;
			}
		}
		return null;
	}

	/** Keep a known thrower's projectile out of another player's pairs, even when its new wear matches exactly. */
	private static boolean theirThrow(Party from, Party to) {
		if (from.player() == null || to.thing() == null || !to.thing().cameJustNow) return true;
		Entity owner = switch (to.thing().entity) {
			case Projectile shot -> shot.getOwner();
			case ItemEntity drop -> drop.getOwner();
			default -> null;
		};
		return !(owner instanceof ServerPlayer player) || player == from.player();
	}

	/** Match only the remainder after every exact pair, including the wardrobe and open menus. */
	private void bookThrows(List<Party> parties) {
		List<Party> players = parties.stream().filter(one -> one.player() != null
				&& one.change().values().stream().anyMatch(count -> count < 0)).toList();
		if (players.isEmpty()) return;
		List<Throw> pairs = new ArrayList<>();
		for (Party to : parties) {
			if (to.thing() == null || !to.thing().cameJustNow || to.change().isEmpty()) continue;
			// A disc swap can drop a different disc in the same tick. Only a named thrower can account for a change of form.
			if (!(to.thing().entity instanceof TraceableEntity thrown)
					|| !(userOf(thrown.getOwner()) instanceof ServerPlayer thrower)) continue;
			ItemStack stack = HeldItems.itself(to.thing().entity);
			if (stack == null || stack.isEmpty()) continue;
			for (Party from : players) {
				if (from.player() != thrower) continue;
				double distance = from.distanceTo(to);
				if (distance > REACH_BLOCKS) continue;
				to.change().forEach((out, gain) -> {
					if (gain <= 0 || out.item() != stack.getItem()) return;
					from.change().forEach((hand, loss) -> {
						if (loss >= 0 || hand.item() != out.item() || hand.equals(out)) return;
						int changes = Throw.changesBetween(hand, out);
						if (changes < 0) return;
						int wear = Math.abs(hand.stack(1).getDamageValue() - stack.getDamageValue());
						pairs.add(new Throw(from, to, hand, out, changes, wear, distance));
					});
				});
			}
		}
		pairs.sort(Comparator.comparingInt(Throw::changes).thenComparingInt(Throw::wear).thenComparingDouble(Throw::distance));
		for (Throw pair : pairs) {
			long count = Math.min(-pair.from().change().getOrDefault(pair.hand(), 0L),
					pair.to().change().getOrDefault(pair.out(), 0L));
			if (count <= 0) continue;
			// Move first. Settlement remembers the hand form, then follows the changed form under the loose UUID.
			Holder to = pair.to().holder();
			moves.moved(pair.from().holder(), to, pair.hand(), count, How.THROWN);
			moves.changed(moves.sideOf(to), pair.hand(), pair.out(), count);
			pair.to().thing().listed = true;
			HeldItems.add(pair.from().change(), pair.hand(), count);
			HeldItems.add(pair.to().change(), pair.out(), -count);
		}
	}

	/** @param undone out of a record, for which it does not matter how far apart the two are by now */
	private void bookPairs(List<Party> parties, boolean undone) {
		List<Pair> pairs = new ArrayList<>();
		for (Party from : parties) {
			from.change().forEach((form, count) -> {
				if (count < 0L) {
					parties.stream().filter(to -> to.change().getOrDefault(form, 0L) > 0L)
							.filter(to -> undone || !moves.notesOrigins() || theirThrow(from, to))
							.map(to -> new Pair(from, to, form, from.distanceTo(to)))
							.filter(pair -> undone || pair.distance() <= REACH_BLOCKS).forEach(pairs::add);
				}
			});
		}
		pairs.sort(Comparator.comparingDouble(Pair::distance));
		for (Pair pair : pairs) {
			ItemForm form = pair.form();
			long count = Math.min(-pair.from().change().getOrDefault(form, 0L),
					pair.to().change().getOrDefault(form, 0L));
			if (count > 0L) {
				Holder from = pair.from().holder();
				Holder to = pair.to().holder();
				boolean listed = undone ? takenBack(from, to, form, count) : moved(from, to, form, count);
				if (listed && pair.to().thing() != null) {
					pair.to().thing().listed = true;
				}
				HeldItems.add(pair.from().change(), form, count);
				HeldItems.add(pair.to().change(), form, -count);
			}
		}
	}

	/**
	 * What players put on or took off since, in a slot that another mod gives them or in those for clothes. To ask
	 * takes long, so only those are asked who have something left to explain, or near whom something fell that may have
	 * come out of such a slot.
	 */
	private List<Party> wardrobes(List<Party> parties) {
		List<Party> open = parties.stream().filter(party -> !party.change().isEmpty()
				&& (party.player() != null || party.thing() != null && party.thing().cameJustNow)).toList();
		if (open.isEmpty()) {
			return List.of();
		}
		List<Party> wardrobes = new ArrayList<>();
		for (ServerPlayer player : players()) {
			Holder worn = new Holder(Kind.WORN, player.getUUID(), player.serverLevel(), player.blockPosition());
			Party wardrobe = new Party(worn, placesOf(player), Set.of(player.getUUID()), new Difference(), null, null);
			boolean mayDrop = !watches.isEmpty() || player.isDeadOrDying()
					|| player.containerMenu != player.inventoryMenu;
			if (open.stream().anyMatch(party -> party.player() == player
					|| party.player() == null && mayDrop && party.distanceTo(wardrobe) <= SPILL_BLOCKS)) {
				Bag bag = bags.get(player.getUUID());
				Map<ItemForm, Long> then = bag.worn;
				bag.worn = HeldItems.wornBy(player);
				bag.worn.forEach((form, count) -> HeldItems.add(wardrobe.change(), form, count));
				then.forEach((form, count) -> HeldItems.add(wardrobe.change(), form, -count));
				wardrobes.add(wardrobe);
			}
		}
		return wardrobes;
	}

	/** What has no other side. */
	private void bookRest(Party party, boolean turnedBack) {
		Holder holder = party.holder();
		Holder place = place(holder.level(), holder.pos());
		if (party.thing() != null) {
			Holder source = party.thing().cameJustNow && party.thing().bornOf == null ? sourceOf(party) : null;
			if (source != null) {
				book(party, source, null);
			}
			else if (turnedBack || party.thing().wasTakenFrom()) {
				book(party, null, place);
				if (moves.notesOrigins()) {
					noteOrigin(party, place);
				}
			}
			return;
		}
		if (party.player() == null) {
			return;
		}
		bookChanged(party, turnedBack);
		if (turnedBack || party.player().isDeadOrDying()) {
			// what falls out of the bag of the dead may lie in a grave
			book(party, null, place);
			bookFound(party, place);
			return;
		}
		Holder open = openedBy(party.player());
		if (open != null) {
			// nobody eats or crafts with a chest open
			book(party, open, open);
			return;
		}
		if (!bookMade(party) && !party.player().hasInfiniteMaterials()) {
			bookFound(party, place);
			Holder on = usedOn(party.player());
			if (on != null) {
				party.counts(false).forEach((form, count) -> moves.moved(holder, on, form, count));
			}
		}
	}

	private void noteOrigin(Party party, Holder place) {
		Holder from = party.thing().bornOf;
		if (party.thing().cameJustNow && from != null) {
			boolean barter = party.thing().entity instanceof ItemEntity item && item.getOwner() instanceof Piglin;
			party.counts(true).forEach((form, count) -> moves.born(from, party.holder(), form, count, barter ? How.BARTER : How.TRANSFER));
		}
		// A dropped ingot goes into a piglin's hand. Other rewinds still see just the move to this place.
		party.counts(false).forEach((form, count) -> {
			if (form.stack(1).isPiglinCurrency()) {
				place.level().getEntitiesOfClass(Piglin.class, new AABB(place.pos()).inflate(SPILL_BLOCKS),
						piglin -> piglin.getOffhandItem().is(form.item())).stream().findFirst()
						.ifPresent(piglin -> moves.born(place, holderOf(piglin), form, 1L, How.TRANSFER));
			}
		});
	}

	/** @return whether a player has less of something and more of something else, which they made out of it */
	private boolean bookMade(Party party) {
		Map<ItemForm, Long> used = party.counts(false);
		Map<ItemForm, Long> made = party.counts(true);
		if (used.isEmpty() || made.isEmpty()) {
			return false;
		}
		made(party.player(), used, made);
		return true;
	}

	/**
	 * @param from who gave what became more; null if nobody did
	 * @param to   who got what became less; null likewise
	 */
	private void book(Party party, @Nullable Holder from, @Nullable Holder to) {
		party.change().forEach((form, count) -> {
			if (count > 0L && from != null) {
				boolean listed = moved(from, party.holder(), form, count);
				if (listed && party.thing() != null) {
					party.thing().listed = true;
				}
			}
			else if (count < 0L && to != null) {
				moved(party.holder(), to, form, -count);
			}
		});
	}

	/**
	 * What a player has out of nothing, as far as can be told: mined, or given by a mod. A watch hears where that was.
	 * In the list of moves it is theirs: if it counted as taken from there, they would lose it with the next chest they
	 * put it into.
	 */
	private void bookFound(Party party, Holder place) {
		party.change().forEach((form, count) -> {
			if (count > 0L) {
				tell(account -> account.moved(place, party.holder(), form, count));
			}
		});
	}

	/** What let an item fall: a creature that was shorn, a cart that was broken. */
	@Nullable
	private Holder sourceOf(Party item) {
		Vec3 at = item.at().getFirst();
		return reached.values().stream().map(Reached::holder)
				.filter(one -> one.being() != null && one.level() == item.holder().level()
						&& Vec3.atCenterOf(one.pos()).distanceTo(at) <= SPILL_BLOCKS)
				.min(Comparator.comparingDouble(one -> Vec3.atCenterOf(one.pos()).distanceTo(at))).orElse(null);
	}

	/** What the player has open and can put something into; null for nothing. */
	@Nullable
	private Holder openedBy(ServerPlayer player) {
		for (OpenMenu open : menus) {
			if (open.player.equals(player.getUUID()) && !open.last.isEmpty()) {
				return open.holder;
			}
		}
		return null;
	}

	/**
	 * What a player used something up on: the pot with the flower in it, the pig with the saddle, the field with the
	 * bone meal. Null if they only ate or threw it.
	 */
	@Nullable
	private Holder usedOn(ServerPlayer player) {
		UUID uuid = userId(player);
		for (Placed one : placed) {
			if (one.by().equals(uuid)) {
				return one.place();
			}
		}
		for (Reached one : reached.values()) {
			if (one.by().contains(uuid) && (one.before() == null || one.before().hasBlockEntity()
					|| one.before() != one.holder().level().getBlockState(one.holder().pos()))) {
				return one.holder();
			}
		}
		return null;
	}

	/**
	 * What is worn by use or changed in the hands of a player is still the same thing. An account hears what it became:
	 * later nothing tells it from another of its kind.
	 */
	private void bookChanged(Party party, boolean turnedBack) {
		party.difference().became.forEach(one -> bookChanged(party, one.from(), one.to(), 1L, turnedBack));
		// out of the grid of an anvil, a thing goes to another place as it changes
		for (ItemForm less : List.copyOf(party.change().keySet())) {
			for (ItemForm more : List.copyOf(party.change().keySet())) {
				if (less.standsFor(more)) {
					bookChanged(party, less, more, Long.MAX_VALUE, turnedBack);
				}
			}
		}
	}

	/** @return whether they have less of the one and more of the other */
	private boolean bookChanged(Party party, ItemForm less, ItemForm more, long most, boolean turnedBack) {
		Map<ItemForm, Long> change = party.change();
		long count = Math.min(most, Math.min(-change.getOrDefault(less, 0L), change.getOrDefault(more, 0L)));
		if (count > 0L) {
			HeldItems.add(change, less, count);
			HeldItems.add(change, more, -count);
			if (!turnedBack) {
				made(party.player(), Map.of(less, count), Map.of(more, count));
			}
		}
		return count > 0L;
	}

	private void tell(Consumer<ItemWatch.Account> what) {
		watches.forEach(watch -> what.accept(watch.account));
	}

	/** @return whether the list of moves has it now */
	private boolean moved(Holder from, Holder to, ItemForm form, long count) {
		tell(account -> account.moved(from, to, form, count));
		return moves.moved(from, to, form, count, from == droppedBy.get(to.being()) ? How.DROP : How.TRANSFER);
	}

	/** @return whether the list of moves has it now */
	private boolean takenBack(Holder from, Holder to, ItemForm form, long count) {
		tell(account -> account.takenBack(from, to, form, count));
		return moves.moved(from, to, form, count);
	}

	private void unmade(Party party, Map<ItemForm, Long> gone, Map<ItemForm, Long> back) {
		boolean isChange = !gone.isEmpty() && !back.isEmpty();
		// what came to a creative player out of nothing was not told of either, nor who let an item fall just now
		if (isChange || party.player() != null && (!back.isEmpty() || !gone.isEmpty()
				&& !party.player().hasInfiniteMaterials())) {
			tell(account -> account.unmade(party.holder().being(), gone, back));
		}
		if (isChange && party.player() != null) {
			moves.made(party.holder(), gone, back);
		}
	}

	private void made(ServerPlayer player, Map<ItemForm, Long> used, Map<ItemForm, Long> made) {
		tell(account -> account.made(player.getUUID(), used, made));
		moves.made(holderOf(player), used, made);
	}

	// ---- who has what

	@Nullable
	private Difference difference(List<ItemStack> last, List<ItemStack> now) {
		Difference difference = Difference.since(last, now, server.registryAccess());
		Map<ItemForm, Long> booked = alreadyMoved.remove(last);
		if (booked == null) return difference;
		Difference rest = difference == null ? new Difference() : difference;
		booked.forEach((form, count) -> HeldItems.add(rest.change, form, count));
		return rest.change.isEmpty() ? null : rest;
	}

	/** The bodies in the levels: the player list does not hold every one of them. */
	private List<ServerPlayer> players() {
		List<ServerPlayer> players = new ArrayList<>();
		server.getAllLevels().forEach(level -> players.addAll(level.players()));
		return players;
	}

	private static List<Vec3> placesOf(ServerPlayer player) {
		StandPower power = StandPower.get(player);
		StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
		return stand != null && !stand.isRemoved()
				? List.of(player.position(), stand.position()) : List.of(player.position());
	}

	private static Holder holderOf(Entity entity) {
		Kind kind = entity instanceof ServerPlayer ? Kind.PLAYER
				: HeldItems.itself(entity) != null ? Kind.ITEM : Kind.BEING;
		return new Holder(kind, entity.getUUID(), (ServerLevel) entity.level(), entity.blockPosition());
	}

	static Holder place(ServerLevel level, BlockPos pos) {
		return new Holder(Kind.PLACE, null, level, pos.immutable());
	}
}
