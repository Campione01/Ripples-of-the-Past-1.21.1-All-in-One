package rotp.core.subsystems.history.items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch.Kind;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.copy.OutsideContents;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.image.StackForms;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.items.MoveList.Born;
import rotp.core.subsystems.history.items.MoveList.Change;
import rotp.core.subsystems.history.items.MoveList.Crafted;
import rotp.core.subsystems.history.items.MoveList.Entry;
import rotp.core.subsystems.history.items.MoveList.How;
import rotp.core.subsystems.history.items.MoveList.Move;
import rotp.core.subsystems.history.items.MoveList.Parted;
import rotp.core.subsystems.history.items.MoveList.Poured;
import rotp.core.subsystems.history.items.MoveList.Side;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.history.world.LoadedChunks;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;

/**
 * Follows what those left alone got back to the mark. The same settlement that shortens the saved copies before
 * a square rewind pays out after it commits. No part of the mark or the world changes here.
 */
public final class Origins {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final double POUR_BLOCKS = 8.0;

	/** Contents of a box whose shell went to somebody else. */
	public record Over(GlobalPos at, List<ItemStack> stacks) {}
	private record Source(BlockPos pos, BlockState state, long count, int placement) {}
	private record Gain(Side holder, ItemForm form, long count, long present) {}

	private final WholeWorldSessionImpl session;
	private final ServerLevel level;
	private final LevelImage image;
	private final MoveList moves;
	private final Map<UUID, Entity> live;
	private final Predicate<Side> stays;
	private final List<Entry> entries;
	private final Map<Object, List<Move>> transfers = new HashMap<>();
	private final Map<BlockPos, BlockState> blocksThen = new HashMap<>();
	private final List<Integer> placed = new ArrayList<>();
	private final Map<Item, List<Source>> sources = new HashMap<>();
	private final List<UUID> stacksGone;
	private final Map<Object, Map<ItemForm, Long>> had = new HashMap<>();
	/** A UUID or a GlobalPos, with each half of a chest counted separately. */
	private final Set<Object> staying = new HashSet<>();
	private final Map<Object, Map<ItemForm, Long>> less = new HashMap<>();
	private final Set<BlockPos> mined = new HashSet<>();
	private final List<Over> over = new ArrayList<>();
	private long[] spent;
	private boolean machinesStay;
	private Settlement settlement;

	public Origins(ServerLevel level, WholeWorldSessionImpl session, MoveList moves, Map<UUID, Entity> live,
			Set<GlobalPos> protectedPlaces, Predicate<Side> stays, @Nullable ReturnedItems returned) {
		this.level = level;
		this.session = session;
		this.moves = moves;
		this.live = live;
		this.stays = stays;
		image = session.levels.get(level.dimension());
		protectedPlaces.stream().filter(place -> session.reaches(place.dimension(), ChunkPos.asLong(place.pos())))
				.forEach(staying::add);
		live.forEach((uuid, entity) -> {
			if (entity instanceof ContainerEntity && session.reaches(entity.level().dimension(), entity.chunkPosition())
					&& stays.test(new Side(Kind.BEING, uuid, GlobalPos.of(level.dimension(), entity.blockPosition())))) {
				staying.add(uuid);
			}
		});
		entries = moves.since(session.movesAtMark()).stream().map(entry -> entry instanceof Born born ? born.move() : entry)
				.toList();
		Map<Long, ChunkPage> pages = session.pages().get(level.dimension());
		if (pages != null) {
			pages.forEach((chunk, page) -> page.entries().forEach(record -> blocksThen.put(ChunkPage.unpack(record.getIntKey(),
					new ChunkPos(chunk), level.getMinBuildHeight()), record.getValue())));
		}
		Set<Object> taken = new HashSet<>();
		Map<GlobalPos, Move> lastSet = new HashMap<>();
		entries.forEach(entry -> {
			if (entry instanceof Move move) {
				if (move.from().kind() == Kind.ITEM && move.to().kind() != Kind.PLACE) taken.add(move.from().who());
				if (move.how() == How.SET && move.to().kind() == Kind.PLACE) lastSet.put(move.to().at(), move);
				for (Side side : List.of(move.from(), move.to())) {
					if (side.kind() == Kind.PLACE || side.kind() == Kind.BEING) {
						transfers.computeIfAbsent(side.who(), key -> new ArrayList<>()).add(move);
					}
				}
			}
		});
		stacksGone = session.ledger.destroyed.stream().filter(id -> !taken.contains(id)
				&& EntityType.by(session.ledger.marked.get(id).data().decode()).orElse(null) == EntityType.ITEM).toList();
		leaveWhatWasSetOrDropped(lastSet);
		// A container that stays may itself have got something from a place that would go back.
		int before;
		do {
			before = staying.size();
			less.clear();
			mined.clear();
			spent = new long[entries.size()];
			settlement = new Settlement(entries, session.markGameTime(), this::stays, level.registryAccess(), true);
			if (returned != null) settlement.reclaim(returned);
			settlement.got().forEach(piece -> trace(piece.from(), piece.form(), piece.count(), piece.entry(), piece.at().pos()));
			if (staying.size() == before) accountForContainers(lastSet);
		}
		while (staying.size() > before);
		for (int index = 0; index < spent.length; index++) {
			if (spent[index] > 0L && entries.get(index) instanceof Move move && move.how() == How.BARTER) {
				settlement.takeLent(move.from()::equals, form -> form.stack(1).isPiglinCurrency(), 1L);
			}
		}
	}

	Settlement settlement() {
		return settlement;
	}

	private boolean stays(Side side) {
		return stays.test(side) || staying.contains(side.who());
	}

	/** No transfer names the hopper's input. Match losses in kept inventories before charging ground sources. */
	private void accountForContainers(Map<GlobalPos, Move> lastSet) {
		Map<ItemForm, Long> supplied = new HashMap<>();
		List<Gain> gains = new ArrayList<>();
		Set<GlobalPos> seen = new HashSet<>();
		for (Object key : staying) {
			if (key instanceof GlobalPos place && seen.add(place)) {
				List<GlobalPos> parts = halves(place);
				seen.addAll(parts);
				stockChange(parts, gains, supplied);
			}
			else if (live.get(key) instanceof ContainerEntity) {
				Entity cart = live.get(key);
				Side holder = new Side(Kind.BEING, key, GlobalPos.of(cart.level().dimension(), cart.blockPosition()));
				Map<ItemForm, Long> expected = then(key);
				applyTransfers(key, expected);
				compareStock(holder, expected, counted(key, EntityCopies.take(cart)), gains, supplied);
			}
		}
		// A mined cell can have become a container since the mark, even if it is already empty again.
		if (!machinesStay && gains.stream().anyMatch(gain -> lastSet.containsKey(gain.holder().who()))) {
			int before = staying.size();
			leaveMachines();
			if (staying.size() != before) return;
		}
		for (Gain gain : gains) {
			long moved = Math.min(supplied.getOrDefault(gain.form(), 0L), gain.count());
			HeldItems.add(supplied, gain.form(), -moved);
			if (moved == gain.count()) continue;
			Side holder = gain.holder();
			long left = fromGround(gain.form(), gain.count() - moved, holder.at().pos());
			// A machine's next batch does not replace what a player owes it. Only an independent write does.
			if (holder.kind() == Kind.PLACE && stays.test(holder)) {
				settlement.refilled(holder, gain.form(), Math.min(left, gain.present()));
			}
		}
	}

	private void stockChange(List<GlobalPos> parts, List<Gain> gains, Map<ItemForm, Long> supplied) {
		Map<ItemForm, Long> expected = new HashMap<>();
		Map<ItemForm, Long> now = new HashMap<>();
		for (GlobalPos half : parts) {
			LevelChunk chunk = LoadedChunks.find(level, ChunkPos.asLong(half.pos()));
			if (chunk == null || !chunk.getBlockState(half.pos()).hasBlockEntity()
					|| !isContainer(BlockCopies.at(chunk, half.pos()))) return;
			contentsAtMark(half).forEach((form, count) -> HeldItems.add(expected, form, count));
			counted(half, BlockCopies.take(chunk, half.pos())).forEach((form, count) -> HeldItems.add(now, form, count));
			applyTransfers(half, expected);
		}
		GlobalPos place = parts.stream().min(Comparator.comparing(GlobalPos::pos)).orElseThrow();
		compareStock(new Side(Kind.PLACE, place, place), expected, now, gains, supplied);
	}

	private void applyTransfers(Object key, Map<ItemForm, Long> expected) {
		for (Move move : transfers.getOrDefault(key, List.of())) {
			if (move.how() != How.SET) {
				HeldItems.add(expected, move.form(), key.equals(move.to().who()) ? move.count() : -move.count());
			}
		}
	}

	private static void compareStock(Side holder, Map<ItemForm, Long> expected, Map<ItemForm, Long> now,
			List<Gain> gains, Map<ItemForm, Long> supplied) {
		now.forEach((form, count) -> HeldItems.add(expected, form, -count));
		expected.forEach((form, balance) -> {
			if (balance > 0L) HeldItems.add(supplied, form, balance);
			else gains.add(new Gain(holder, form, -balance, now.getOrDefault(form, 0L)));
		});
	}

	private void leaveWhatWasSetOrDropped(Map<GlobalPos, Move> lastSet) {
		for (int index = 0; index < entries.size(); index++) {
			Entry entry = entries.get(index);
			if (entry instanceof Poured poured && stays.test(poured.who()) && poured.who().at().dimension() == level.dimension()) {
				leavePoured(poured.who().at().pos(), poured.emptied(), poured.filled());
			}
			else if (entry instanceof Move move && move.to().kind() != Kind.PLACE && move.how() != How.THROWN
					&& (move.from().kind() == Kind.PLAYER || move.from().kind() == Kind.WORN
					|| live.get(move.from().who()) instanceof LivingEntity) && stays.test(move.from())) {
				Entity drop = live.get(move.to().who());
				if (drop instanceof ItemEntity || drop != null && drop.getType().is(StandProofHistory.LOOSE_ITEMS)) {
					staying.add(drop.getUUID());
				}
			}
			else if (entry instanceof Move move && move.how() == How.SET && move.to().kind() == Kind.PLACE
					&& move.form().item() instanceof BlockItem item && !stays.test(move.to())) {
				BlockPos pos = move.to().at().pos();
				BlockState before = blocksThen.get(pos);
				BlockState here = stateNow(pos);
				if (before != null && (lastSet.get(move.to().at()) != move || here != null && here.getBlock().asItem() != item)) {
					placed.add(index);
				}
				else if (before != null && before.canBeReplaced() && stays.test(move.from())) {
					leave(pos, here != null ? here : item.getBlock().defaultBlockState());
				}
			}
		}
	}

	private void leavePoured(BlockPos at, Fluid emptied, Fluid filled) {
		blocksThen.entrySet().stream().filter(cell -> cell.getKey().closerThan(at, POUR_BLOCKS)
				&& !staying.contains(GlobalPos.of(level.dimension(), cell.getKey()))
				&& (isSource(cell.getValue(), filled) && !isSource(stateNow(cell.getKey()), filled)
						|| isSource(stateNow(cell.getKey()), emptied) && cell.getValue().canBeReplaced()))
				.min(Comparator.comparingDouble(cell -> at.distSqr(cell.getKey()))).ifPresent(cell -> leave(cell.getKey(), null));
	}

	private static boolean isSource(@Nullable BlockState state, Fluid fluid) {
		return state != null && state.getFluidState().isSourceOfType(fluid);
	}

	/** Each transfer can explain only its own count, and only a later pickup. */
	private void trace(Side holder, ItemForm form, long count, int before, BlockPos at) {
		long left = count;
		for (int index = before - 1; index >= 0 && left > 0L; index--) {
			Entry entry = entries.get(index);
			if (entry instanceof Move move && move.to().equals(holder) && !stays(move.from())
					&& (move.form().equals(form) || holder.kind() == Kind.ITEM && move.form().item() == form.item()
							|| move.how() == How.TURNED && form.standsFor(move.form()))) {
				long part = Math.min(left, move.count() - spent[index]);
				if (part > 0L) {
					spent[index] += part;
					left -= part;
					if (move.how() == How.DROP) {
						staying.addAll(session.ledger.idsOf((UUID) move.from().who()));
					}
					else if (move.how() != How.BARTER) {
						trace(move.from(), move.form(), part, index, at);
					}
				}
			}
			else if (entry instanceof Crafted craft && craft.who().equals(holder) && craft.result().equals(form)) {
				// Split gifts from one result still cost just one set of ingredients.
				if (spent[index] == 0L) {
					for (var used : craft.used().entrySet()) {
						long own = settlement.afterLoans(holder, used.getKey(), used.getValue(), index);
						if (own > 0L) trace(holder, used.getKey(), own, index, at);
					}
				}
				long part = Math.min(left, craft.count() - spent[index]);
				spent[index] += part;
				left -= part;
			}
			else if (entry instanceof Change change && change.who().equals(holder) && change.to().equals(form)) {
				long part = Math.min(left, change.count() - spent[index]);
				spent[index] += part;
				left -= part;
				trace(holder, change.from(), part, index, at);
			}
		}
		if (left > 0L) {
			left -= lessen(holder.who(), form, left, holder.kind() == Kind.ITEM);
		}
		if (left > 0L) {
			leaveMaker(holder, form, left, at);
		}
	}

	private long lessen(Object who, ItemForm form, long count, boolean loose) {
		long left = count;
		for (Object holder : who instanceof GlobalPos place ? halves(place) : List.of(who)) {
			Map<ItemForm, Long> then = had.computeIfAbsent(holder, this::then);
			Map<ItemForm, Long> gone = less.computeIfAbsent(holder, key -> new HashMap<>());
			// Only a loose thing has its own UUID even when a whole stack changes form.
			Stream<ItemForm> worn = holder instanceof GlobalPos || form.item() instanceof StandDiscItem
					? Stream.empty() : then.keySet().stream().filter(one -> loose ? form.item() == one.item() : form.standsFor(one));
			for (ItemForm one : Stream.concat(Stream.of(form), worn).distinct().toList()) {
				long part = Math.min(left, then.getOrDefault(one, 0L) - gone.getOrDefault(one, 0L));
				HeldItems.add(gone, one, part);
				left -= part;
			}
		}
		return count - left;
	}

	private boolean gone(Object id) {
		return !live.containsKey(id) && !session.ledger.created.contains(id)
				&& (!session.ledger.marked.containsKey(id) || session.ledger.destroyed.contains(id));
	}

	private long fromGround(ItemForm form, long count, BlockPos at) {
		long left = count - settlement.takeSwept(this::gone, form, count);
		for (UUID thing : stacksGone) {
			if (left == 0L) break;
			left -= lessen(thing, form, left, false);
		}
		return left > 0L ? leaveMined(form.item(), left, at) : 0L;
	}

	private void leaveMaker(Side origin, ItemForm form, long count, BlockPos at) {
		switch (origin.kind()) {
			case PLACE -> {
				if (fromGround(form, count, origin.at().pos()) > 0L) {
					leave(origin.at().pos(), null);
					leaveMachines();
				}
			}
			case BEING -> {
				Entity here = live.get(origin.who());
				EntityImage marked = session.ledger.marked.get(origin.who());
				EntityType<?> type = here != null ? here.getType()
						: marked != null ? EntityType.by(marked.data().decode()).orElse(null) : null;
				if (type == null || type == EntityType.TNT) {
					fromGround(form, count, at);
				}
				else if (type == EntityType.ARMOR_STAND || !DefaultAttributes.hasSupplier(type)) {
					staying.add(origin.who());
					if (here instanceof ContainerEntity) leaveMachines();
				}
			}
			case ITEM, PLAYER, WORN -> {
				long left = fromGround(form, count, at);
				// Mining and replacing a block in its own cell leaves no changed cell to match.
				if (left > 0L) settlement.takePlaced(entries, form.item(), left);
			}
			case ELSEWHERE -> {}
		}
	}

	/** The moves do not name the hoppers between a machine and its input. Keep changed inventories together. */
	private void leaveMachines() {
		if (machinesStay) return;
		machinesStay = true;
		for (long key : image.unloadedChanged) {
			long[] stored = image.storedContainers.get(key);
			if (stored != null) {
				for (long packed : stored) leave(BlockPos.of(packed), null);
			}
		}
		image.chunks.long2ObjectEntrySet().forEach(entry -> {
			ChunkImage chunk = entry.getValue();
			LevelChunk loaded = LoadedChunks.find(level, entry.getLongKey());
			if (loaded == null) {
				if (image.unloadedChanged.contains(entry.getLongKey())) {
					// Capability-only inventories must not be queried during unload. Their mark has the slot views.
					chunk.blockEntities.forEach((packed, then) -> {
						if (OutsideContents.showsItems(then.decode().getCompound(BlockCopies.PARTS))) {
							leave(BlockPos.of(packed), null);
						}
					});
				}
				return;
			}
			chunk.blockEntities.forEach((packed, then) -> {
				BlockPos pos = BlockPos.of(packed);
				GlobalPos place = GlobalPos.of(level.dimension(), pos);
				if (isStanding(pos) && isContainer(BlockCopies.at(loaded, pos)) && (transfers.containsKey(place)
						|| holdsOthers(place, then.decode(), BlockCopies.take(loaded, pos)))) {
					leave(pos, null);
				}
			});
		});
		live.forEach((uuid, cart) -> {
			EntityImage marked = session.ledger.marked.get(uuid);
			if (cart instanceof ContainerEntity && session.reaches(cart.level().dimension(), cart.chunkPosition())
					&& (transfers.containsKey(uuid) || holdsOthers(uuid,
							marked != null ? marked.data().decode() : new CompoundTag(), EntityCopies.take(cart)))) {
				staying.add(uuid);
			}
		});
	}

	private boolean isContainer(@Nullable BlockEntity block) {
		return block != null && (block instanceof Container || block instanceof CampfireBlockEntity
				|| level.getCapability(Capabilities.ItemHandler.BLOCK, block.getBlockPos(), block.getBlockState(), block, null) != null);
	}

	/** The changed cells and individual placements that could have yielded this item, shared across all pickups. */
	private List<Source> sourcesOf(Item item) {
		Map<BlockState, Long> drops = new HashMap<>();
		List<Source> possible = new ArrayList<>();
		blocksThen.forEach((pos, state) -> {
			if (state.isAir() || state == stateNow(pos)) return;
			long count = drops.computeIfAbsent(state, key -> dropsOf(key, pos, item));
			if (count > 0L) possible.add(new Source(pos, state, count, -1));
		});
		for (int index : placed) {
			Move move = (Move) entries.get(index);
			BlockPos pos = move.to().at().pos();
			BlockState state = ((BlockItem) move.form().item()).getBlock().defaultBlockState();
			long count = drops.computeIfAbsent(state, key -> dropsOf(key, pos, item));
			if (count > 0L) possible.add(new Source(pos, state, count, index));
		}
		return possible;
	}

	private long leaveMined(Item item, long left, BlockPos at) {
		List<Source> possible = sources.computeIfAbsent(item, this::sourcesOf);
		while (left > 0L) {
			Source source = possible.stream().filter(one -> one.placement() < 0 ? !mined.contains(one.pos())
					: spent[one.placement()] == 0L).min(Comparator.comparingDouble(one -> at.distSqr(one.pos()))).orElse(null);
			if (source == null) return left;
			left -= source.count();
			int index = source.placement();
			if (index >= 0) {
				spent[index] = 1L;
				Move move = (Move) entries.get(index);
				if (stays(move.from())) settlement.takePlaced(move, index);
				else if (settlement.afterLoans(move.to(), move.form(), 1L, index) > 0L) {
					trace(move.from(), move.form(), 1L, index, source.pos());
				}
			}
			else {
				mined.add(source.pos());
				BlockPos other = Halves.otherPart(source.pos(), source.state());
				if (other != null) mined.add(other);
				leave(source.pos(), source.state());
			}
		}
		return 0L;
	}

	private long dropsOf(BlockState state, BlockPos pos, Item item) {
		if (state.getBlock().asItem() == item) return 1L;
		List<ItemStack> drops = ForeignCode.get(() -> Block.getDrops(state, level, pos, null), failure -> LogOnce.warn(LOGGER,
				state.getBlock(), "World history: it cannot be told what {} drops", state.getBlock(), failure));
		return drops != null ? drops.stream().filter(stack -> stack.is(item)).mapToLong(ItemStack::getCount).sum() : 0L;
	}

	private void leave(BlockPos pos, @Nullable BlockState state) {
		staying.addAll(halves(GlobalPos.of(level.dimension(), pos)));
		BlockPos other = state != null ? Halves.otherPart(pos, state) : null;
		if (other != null) {
			staying.add(GlobalPos.of(level.dimension(), other));
		}
	}

	private List<GlobalPos> halves(GlobalPos place) {
		GlobalPos other = moves.otherHalf(place);
		return other != null ? List.of(place, other) : List.of(place);
	}

	private Map<ItemForm, Long> then(Object who) {
		if (who instanceof GlobalPos place) {
			BlockPos pos = place.pos();
			BlockState before = blocksThen.get(pos);
			// A jukebox or a lectern shows what it holds. A barrel's lid says nothing about it.
			boolean isAnother = before != null && isStanding(pos) && closed(before) != closed(stateNow(pos));
			return isAnother ? Map.of() : contentsAtMark(place);
		}
		EntityImage marked = session.players.getOrDefault(who, session.ledger.marked.get(who));
		return counted(who, marked != null ? marked.data().decode() : null);
	}

	private Map<ItemForm, Long> contentsAtMark(GlobalPos place) {
		ChunkImage chunk = image.chunks.get(ChunkPos.asLong(place.pos()));
		TagBytes contents = chunk == null ? null : chunk.blockEntities.get(place.pos().asLong());
		return counted(place, contents != null ? contents.decode() : null);
	}

	private Map<ItemForm, Long> counted(Object who, @Nullable CompoundTag saved) {
		Map<ItemForm, Long> counts = new HashMap<>();
		if (saved != null) {
			stacksOf(who).accept(saved, (stack, count) -> StackForms.forEach(stack, count, level.registryAccess(),
					(form, number) -> HeldItems.add(counts, form, number)));
		}
		return counts;
	}

	private boolean holdsOthers(Object who, CompoundTag then, @Nullable CompoundTag now) {
		return now != null && (then.contains(RandomizableContainer.LOOT_TABLE_TAG) != now.contains(RandomizableContainer.LOOT_TABLE_TAG)
				|| !counted(who, then).equals(counted(who, now)));
	}

	private boolean isStanding(BlockPos pos) {
		BlockState before = blocksThen.get(pos);
		BlockState here = stateNow(pos);
		return here != null && (before == null || here.is(before.getBlock()));
	}

	private static BlockState closed(BlockState state) {
		return state.getBlock() instanceof BarrelBlock ? state.setValue(BarrelBlock.OPEN, false) : state;
	}

	@Nullable
	private BlockState stateNow(BlockPos pos) {
		LevelChunk chunk = LoadedChunks.find(level, ChunkPos.asLong(pos));
		return chunk != null ? chunk.getBlockState(pos) : null;
	}

	public UUID[] beings() {
		return staying.stream().filter(UUID.class::isInstance).toArray(UUID[]::new);
	}

	public List<GlobalPos> places() {
		return staying.stream().filter(GlobalPos.class::isInstance).map(GlobalPos.class::cast).toList();
	}

	public List<Over> over() {
		return over;
	}

	/** A deposit goes into its container. A loan to a player and a displaced block go back to the giver. */
	@Nullable
	public Side container(Parted parted) {
		Side owner = parted.owner();
		if (owner.kind() == Kind.PLACE || live.get(owner.who()) instanceof ContainerEntity) {
			return session.reaches(owner.at().dimension(), ChunkPos.asLong(owner.at().pos()))
					|| entries.get(parted.entry()) instanceof Move move && (move.how() == How.REWIND
							|| move.how() == How.HOPPER) ? owner : null;
		}
		if (entries.get(parted.entry()) instanceof Move move && move.how() == How.TRANSFER) {
			Side to = move.to();
			if (to.kind() == Kind.PLACE && isStanding(to.at().pos()) || live.get(to.who()) instanceof ContainerEntity) {
				return to;
			}
		}
		return null;
	}

	public ChunkImage without(ChunkImage marked) {
		ChunkImage comes = marked;
		for (long packed : marked.blockEntities.keySet().toLongArray()) {
			GlobalPos place = GlobalPos.of(level.dimension(), BlockPos.of(packed));
			if (!less.getOrDefault(place, Map.of()).isEmpty()) {
				comes = comes == marked ? marked.copy() : comes;
				comes.blockEntities.put(packed, TagBytes.of(without(place, marked.blockEntities.get(packed).decode(), place)));
			}
		}
		return comes;
	}

	@Nullable
	public EntityImage without(EntityImage marked) {
		CompoundTag saved = marked.data().decode();
		UUID uuid = EntityImages.uuidOf(saved);
		if (less.getOrDefault(uuid, Map.of()).isEmpty()) return marked;
		CompoundTag left = without(uuid, saved, GlobalPos.of(marked.dimension(), BlockPos.containing(EntityCopies.positionOf(saved))));
		return StandProofHistory.hasLostItself(left) ? null
				: new EntityImage(TagBytes.of(left), marked.dimension(), marked.vehicle(), marked.chunk());
	}

	private CompoundTag without(Object who, CompoundTag saved, GlobalPos at) {
		List<ItemStack> stacks = new ArrayList<>();
		CompoundTag left = StackForms.without(saved, stacksOf(who), less.get(who), level.registryAccess(), stacks);
		if (!stacks.isEmpty()) over.add(new Over(at, stacks));
		return left;
	}

	private BiConsumer<CompoundTag, ObjIntConsumer<CompoundTag>> stacksOf(Object who) {
		return who instanceof GlobalPos || session.players.containsKey(who) ? BlockCopies::forEachStack
				: EntityCopies::forEachStackAnywhere;
	}
}
