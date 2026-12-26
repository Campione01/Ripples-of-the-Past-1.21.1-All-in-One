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
			Predicate<Side> stays) {
		this.level = level;
		this.session = session;
		this.moves = moves;
		this.live = live;
		this.stays = stays;
		image = session.levels.get(level.dimension());
		entries = moves.since(session.movesAtMark()).stream().map(entry -> entry instanceof Born born ? born.move() : entry)
				.toList();
		Map<Long, ChunkPage> pages = session.pages().get(level.dimension());
		if (pages != null) {
			pages.forEach((chunk, page) -> page.entries().forEach(record -> blocksThen.put(ChunkPage.unpack(record.getIntKey(),
					new ChunkPos(chunk), level.getMinBuildHeight()), record.getValue())));
		}
		Set<Object> taken = new HashSet<>();
		entries.forEach(entry -> {
			if (entry instanceof Move move) {
				if (move.from().kind() == Kind.ITEM) taken.add(move.from().who());
				for (Side side : List.of(move.from(), move.to())) {
					if (side.kind() == Kind.PLACE || side.kind() == Kind.BEING) {
						transfers.computeIfAbsent(side.who(), key -> new ArrayList<>()).add(move);
					}
				}
			}
		});
		stacksGone = session.ledger.destroyed.stream().filter(id -> !taken.contains(id)
				&& EntityType.by(session.ledger.marked.get(id).data().decode()).orElse(null) == EntityType.ITEM).toList();
		leaveWhatWasSetOrDropped();
		// A container that stays may itself have got something from a place that would go back.
		int before;
		do {
			before = staying.size();
			less.clear();
			mined.clear();
			spent = new long[entries.size()];
			settlement = new Settlement(entries, session.markGameTime(), this::stays, level.registryAccess(), true);
			settlement.got().forEach(piece -> trace(piece.from(), piece.form(), piece.count(), piece.entry(), piece.at().pos()));
		}
		while (staying.size() > before);
		accountForRefills();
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

	/** A refill from another kept inventory is a transfer. Only a surplus beyond those transfers repays a withdrawal. */
	private void accountForRefills() {
		Map<ItemForm, Long> supplied = new HashMap<>();
		Set<GlobalPos> seen = new HashSet<>();
		if (machinesStay) {
			for (Object key : staying) {
				if (key instanceof GlobalPos place && seen.add(place)) {
					seen.addAll(halves(place));
					stockChange(place).forEach((form, change) -> {
						if (change < 0L) HeldItems.add(supplied, form, -change);
					});
				}
			}
			seen.clear();
		}
		for (Entry entry : entries) {
			if (entry instanceof Move move && move.from().kind() == Kind.PLACE && stays(move.from()) && !stays(move.to())
					&& session.reaches(move.from().at().dimension(), ChunkPos.asLong(move.from().at().pos())) && seen.add(move.from().at())) {
				stockChange(move.from().at()).forEach((form, change) -> {
					if (change > 0L) {
						long moved = Math.min(supplied.getOrDefault(form, 0L), change);
						HeldItems.add(supplied, form, -moved);
						settlement.refilled(move.from(), form, change - moved);
					}
				});
			}
		}
	}

	/** Actual contents less what the mark and the recorded transfers explain. Both chest halves share the transfers. */
	private Map<ItemForm, Long> stockChange(GlobalPos place) {
		Map<ItemForm, Long> expected = new HashMap<>();
		Map<ItemForm, Long> now = new HashMap<>();
		for (GlobalPos half : halves(place)) {
			LevelChunk chunk = LoadedChunks.find(level, ChunkPos.asLong(half.pos()));
			if (chunk == null) return Map.of();
			contentsAtMark(half).forEach((form, count) -> HeldItems.add(expected, form, count));
			counted(half, BlockCopies.take(chunk, half.pos())).forEach((form, count) -> HeldItems.add(now, form, count));
			for (Move move : transfers.getOrDefault(half, List.of())) {
				if (move.how() != How.SET) {
					HeldItems.add(expected, move.form(), half.equals(move.to().who()) ? move.count() : -move.count());
				}
			}
		}
		// A write may have supplied a withdrawal after the mark. A negative expectation alone proves no refill.
		expected.forEach((form, count) -> HeldItems.add(now, form, -Math.max(0L, count)));
		return now;
	}

	private void leaveWhatWasSetOrDropped() {
		for (int index = 0; index < entries.size(); index++) {
			Entry entry = entries.get(index);
			if (entry instanceof Poured poured && stays.test(poured.who()) && poured.who().at().dimension() == level.dimension()) {
				leavePoured(poured.who().at().pos(), poured.emptied(), poured.filled());
			}
			else if (entry instanceof Move move && move.to().kind() != Kind.PLACE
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
				if (before != null && here != null && here.getBlock().asItem() != item) {
					placed.add(index);
				}
				else if (before != null && before.canBeReplaced() && stays.test(move.from())) {
					leave(pos, here != null ? here : item.getBlock().defaultBlockState());
					if (here != null && here.hasBlockEntity() && isContainer(level.getBlockEntity(pos))
							&& stockChange(move.to().at()).values().stream().anyMatch(count -> count > 0L)) {
						leaveMachines();
					}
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
			if (entry instanceof Move move && move.to().equals(holder) && move.form().equals(form) && !stays(move.from())) {
				long part = Math.min(left, move.count() - spent[index]);
				if (part > 0L) {
					spent[index] += part;
					left -= part;
					if (move.how() == How.DROP) {
						staying.add(move.from().who());
					}
					else if (move.how() != How.BARTER) {
						trace(move.from(), form, part, index, at);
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
			left -= lessen(holder.who(), form, left);
		}
		if (left > 0L) {
			leaveMaker(holder, form, left, at);
		}
	}

	private long lessen(Object who, ItemForm form, long count) {
		long left = count;
		for (Object holder : who instanceof GlobalPos place ? halves(place) : List.of(who)) {
			Map<ItemForm, Long> then = had.computeIfAbsent(holder, this::then);
			Map<ItemForm, Long> gone = less.computeIfAbsent(holder, key -> new HashMap<>());
			// Something that does not stack may have been worn or renamed.
			Stream<ItemForm> worn = holder instanceof GlobalPos || form.item() instanceof StandDiscItem
					? Stream.empty() : then.keySet().stream().filter(form::standsFor);
			for (ItemForm one : Stream.concat(Stream.of(form), worn).distinct().toList()) {
				long part = Math.min(left, then.getOrDefault(one, 0L) - gone.getOrDefault(one, 0L));
				HeldItems.add(gone, one, part);
				left -= part;
			}
		}
		return count - left;
	}

	private void leaveMaker(Side origin, ItemForm form, long count, BlockPos at) {
		// A hopper may have gathered a loose stack, or it merged with the one that was picked up.
		if (origin.kind() != Kind.BEING && origin.kind() != Kind.ELSEWHERE) {
			for (UUID thing : stacksGone) {
				count -= lessen(thing, form, count);
				if (count == 0L) return;
			}
		}
		switch (origin.kind()) {
			case PLACE -> {
				leave(origin.at().pos(), null);
				leaveMachines();
			}
			case BEING -> {
				Entity here = live.get(origin.who());
				EntityImage marked = session.ledger.marked.get(origin.who());
				EntityType<?> type = here != null ? here.getType()
						: marked != null ? EntityType.by(marked.data().decode()).orElse(null) : null;
				if (type != null && (type == EntityType.ARMOR_STAND || !DefaultAttributes.hasSupplier(type))) {
					staying.add(origin.who());
					if (here instanceof ContainerEntity) leaveMachines();
				}
			}
			case ITEM, PLAYER, WORN -> {
				long left = count - settlement.takeLent(side -> side.kind() == Kind.ITEM && !live.containsKey(side.who()), form::equals, count);
				if (left > 0L) {
					leaveMined(form.item(), left, at);
				}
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

	private void leaveMined(Item item, long left, BlockPos at) {
		List<Source> possible = sources.computeIfAbsent(item, this::sourcesOf);
		while (left > 0L) {
			Source source = possible.stream().filter(one -> one.placement() < 0 ? !mined.contains(one.pos())
					: spent[one.placement()] == 0L).min(Comparator.comparingDouble(one -> at.distSqr(one.pos()))).orElse(null);
			if (source == null) {
				// Mining an old block and putting it back leaves no changed cell to match.
				settlement.takePlaced(entries, item, left);
				break;
			}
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
			return session.reaches(owner.at().dimension(), ChunkPos.asLong(owner.at().pos())) ? owner : null;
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
		return who instanceof GlobalPos || session.players.containsKey(who) ? BlockCopies::forEachStack : EntityCopies::forEachStack;
	}
}
