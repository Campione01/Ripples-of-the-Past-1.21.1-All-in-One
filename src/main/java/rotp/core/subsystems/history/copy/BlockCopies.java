package rotp.core.subsystems.history.copy;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.ObjIntConsumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.DynamicOps;

import rotp.core.api.stand.StandProofItems;
import rotp.core.core.JojoMod;
import rotp.core.mixin.history.AttachmentHolderHistoryAccessor;
import rotp.core.mixin.history.BlockEntityHistoryAccessor;
import rotp.core.subsystems.history.apply.AttachmentRestore;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.SavedStack;
import rotp.core.subsystems.history.image.ShownItems;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.attachment.AttachmentHolder;

/**
 * Block entities to and from the data the world history keeps of them. A copy is what the game would save. Only when a
 * type does not come back whole from that, or cannot be saved, does the copy also hold what can be seen from outside,
 * and its holder keeps the object itself beside it ({@link #living}). Server thread.
 */
public final class BlockCopies {
	private static final Logger LOGGER = LogUtils.getLogger();

	/** In a copy taken in parts: the contents seen from outside. A copy without it is whole. */
	public static final String PARTS = JojoMod.MOD_ID + ":parts";
	/** In the parts: it could not be saved, its own data ends where it failed. */
	static final String PARTIAL = "partial";
	private static final String ATTACHMENTS = AttachmentHolder.ATTACHMENTS_NBT_KEY;
	private static final String PERSISTENT = "NeoForgeData";
	private static final String COMPONENTS = "components";
	private static final String KEEP_PACKED = "keepPacked";

	private BlockCopies() {}

	/**
	 * Where a block entity goes.
	 *
	 * @param alone          nothing around it is asked: its chunk is being loaded
	 * @param proofItemsStay whether items proof against Stands stay with whoever has them now; else they go back with the rest
	 */
	public record Place(BlockPos pos, BlockState state, ServerLevel level, boolean alone, boolean proofItemsStay) {
		HolderLookup.Provider registries() {
			return level.registryAccess();
		}
	}

	/**
	 * An object for a copy, and what is still to be done with it.
	 *
	 * @param settle whether its contents have to be made equal to the copy once all blocks stand
	 * @param over   items of the copy it did not take and nobody sees from outside
	 */
	public record Made(BlockEntity object, boolean settle, List<ItemStack> over) {
		private Made(BlockEntity object, boolean settle) {
			this(object, settle, List.of());
		}
	}

	// ---- taking

	/** What the game would save of the block entity there, with its parts if that is not enough; null if there is none. */
	@Nullable
	public static CompoundTag take(LevelChunk chunk, BlockPos pos) {
		return take(chunk, pos, false);
	}

	/**
	 * @param alone while the chunk is being loaded or unloaded. A handler may look at a neighbour and so load its chunk,
	 *              so no contents are read and no type is proved: a copy that needed either has empty parts
	 */
	@Nullable
	public static CompoundTag take(LevelChunk chunk, BlockPos pos, boolean alone) {
		BlockEntity block = at(chunk, pos);
		return block != null ? take(block, chunk.getLevel().registryAccess(), alone) : null;
	}

	/** The block entity that stands there; null if there is none. It makes none, but completes one from world generation. */
	@Nullable
	public static BlockEntity at(LevelChunk chunk, BlockPos pos) {
		BlockEntity block = ForeignCode.get(() -> chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK),
				failure -> LogOnce.warn(LOGGER, chunk.getBlockState(pos).getBlock(),
						"World history: the block entity of {} at {} could not be made", chunk.getBlockState(pos), pos, failure));
		return block != null && !block.isRemoved() ? block : null;
	}

	/**
	 * Completes a copy that was taken alone, once its block entity may be asked.
	 *
	 * @return a new tag with the same own data
	 */
	public static CompoundTag complete(CompoundTag copy, BlockEntity block, HolderLookup.Provider registries) {
		CompoundTag complete = copy.copy();
		CompoundTag now = take(block, registries, false);
		if (inParts(now)) {
			complete.put(PARTS, now.getCompound(PARTS));
		}
		else {
			complete.remove(PARTS);
		}
		return complete;
	}

	public static CompoundTag take(BlockEntity block, HolderLookup.Provider registries, boolean alone) {
		CompoundTag saved = ForeignCode.get(() -> block.saveWithFullMetadata(registries), failure -> LogOnce.warn(LOGGER,
				block.getType(), "World history: {} cannot be saved. Its copies keep what it wrote before it failed, what can be "
						+ "seen from outside and the object itself", BlockEntityType.getKey(block.getType()), failure));
		boolean partial = saved == null;
		if (partial) {
			saved = written(block, registries);
		}
		saved.putBoolean(KEEP_PACKED, false);
		if (!partial) {
			ReloadProof.Known known = ReloadProof.of(block.getType(), block.getBlockPos(), block.getBlockState(), saved, registries,
					!alone && block.getLevel() instanceof ServerLevel level ? level : null);
			if (known != null && known.verdict() == ReloadProof.Verdict.WHOLE) {
				return saved;
			}
		}
		CompoundTag parts = new CompoundTag();
		if (partial) {
			parts.putBoolean(PARTIAL, true);
		}
		if (!alone) {
			OutsideContents.read(block, parts, registries);
		}
		saved.put(PARTS, parts);
		return saved;
	}

	public static boolean inParts(@Nullable CompoundTag copy) {
		return copy != null && copy.contains(PARTS, Tag.TAG_COMPOUND);
	}

	/** Whether the block entity could not be saved: its own data ends where that failed. */
	public static boolean isPartial(CompoundTag copy) {
		return copy.getCompound(PARTS).getBoolean(PARTIAL);
	}

	/** False where its own data ends at a failure and nobody could look in from outside. */
	public static boolean knowsContents(CompoundTag copy) {
		return !isPartial(copy) || OutsideContents.showsItems(copy.getCompound(PARTS));
	}

	/** The object that belongs beside a copy just taken there; null for a copy that is whole. */
	@Nullable
	public static BlockEntity living(LevelChunk chunk, BlockPos pos, @Nullable CompoundTag copy) {
		return inParts(copy) ? at(chunk, pos) : null;
	}

	/** What a block entity that cannot be saved wrote before it failed, and what others keep on it. */
	private static CompoundTag written(BlockEntity block, HolderLookup.Provider registries) {
		BlockEntityHistoryAccessor own = (BlockEntityHistoryAccessor) block;
		CompoundTag saved = new CompoundTag();
		// the first attempt has told of the failure
		ForeignCode.run(() -> own.jojo_ripples$historySaveAdditional(saved, registries), failure -> {});
		CompoundTag persistent = own.jojo_ripples$historyPersistentData();
		if (persistent != null && !saved.contains(PERSISTENT)) {
			saved.put(PERSISTENT, persistent.copy());
		}
		CompoundTag attachments = saved.contains(ATTACHMENTS) ? null : AttachmentHistory.sample(block, registries, id -> false);
		if (attachments != null) {
			saved.put(ATTACHMENTS, attachments);
		}
		CompoundTag components = components(block, registries);
		if (!components.isEmpty()) {
			saved.put(COMPONENTS, components);
		}
		ResourceLocation id = BlockEntityType.getKey(block.getType());
		if (id != null) {
			saved.putString("id", id.toString());
		}
		saved.putInt("x", block.getBlockPos().getX());
		saved.putInt("y", block.getBlockPos().getY());
		saved.putInt("z", block.getBlockPos().getZ());
		return saved;
	}

	private static CompoundTag components(BlockEntity block, HolderLookup.Provider registries) {
		DynamicOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
		CompoundTag saved = new CompoundTag();
		for (TypedDataComponent<?> component : block.components()) {
			ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(component.type());
			if (id == null || component.type().isTransient()) {
				continue;
			}
			Tag value = ForeignCode.get(() -> component.encodeValue(ops).getOrThrow(), failure -> LogOnce.warn(LOGGER,
					component.type(), "World history: the component {} cannot be saved and is left out", id, failure));
			if (value != null) {
				saved.put(id.toString(), value);
			}
		}
		return saved;
	}

	// ---- making

	/**
	 * Finds the object that brings a copy back: a new one read from its data, or for a copy in parts the object itself
	 * where that keeps more. Nothing in the world changes.
	 *
	 * @param living  the object the copy was taken from, if it is still at hand
	 * @param present the block entity that stands there now
	 * @return null if the type makes no object any more
	 */
	@Nullable
	public static Made make(Place place, CompoundTag copy, @Nullable BlockEntity living, @Nullable BlockEntity present) {
		BlockEntityType<?> type = type(copy);
		if (!place.state().hasBlockEntity() || type != null && !type.isValid(place.state())) {
			return null;
		}
		if (!inParts(copy)) {
			BlockEntity whole = readWhole(place, copy, type);
			return whole != null ? new Made(whole, false) : inPieces(place, copy, type);
		}
		CompoundTag parts = copy.getCompound(PARTS);
		BlockEntity known = belongs(living, place, type) ? living : belongs(present, place, type) ? present : null;
		if (known != null && known != present && place.proofItemsStay() && !place.alone()
				&& !OutsideContents.letGoOfProofItems(known, place.registries())) {
			known = belongs(present, place, type) ? present : null;
		}
		if (known != null && known != present && copy.equals(take(known, place.registries(), place.alone()))) {
			return new Made(known, false);
		}
		if (!isPartial(copy)) {
			BlockEntity fresh = read(place, copy, type, needsLevel(place, copy, type));
			if (fresh != null && place.alone()) {
				return new Made(fresh, true);
			}
			if (fresh != null && setLevel(place, fresh)) {
				OutsideContents.Rest rest = OutsideContents.make(fresh, parts, place.registries(), place.proofItemsStay());
				if (known == null || rest.items.isEmpty() && !rest.inexact && !losesItems(place, copy, fresh)) {
					return new Made(fresh, !rest.isEmpty());
				}
			}
		}
		return known != null ? new Made(known, true) : inPieces(place, copy, type);
	}

	// A handler may be made when its level is known.
	private static boolean setLevel(Place place, BlockEntity object) {
		return object.hasLevel() || ForeignCode.run(() -> object.setLevel(place.level()), failure -> LogOnce.warn(LOGGER,
				object.getType(), "World history: {} does not take its level", BlockEntityType.getKey(object.getType()), failure));
	}

	private static boolean belongs(@Nullable BlockEntity object, Place place, @Nullable BlockEntityType<?> type) {
		return object != null && object.getLevel() == place.level() && object.getBlockPos().equals(place.pos())
				&& object.getType().isValid(place.state()) && (type == null || object.getType() == type);
	}

	// Items its own data names, that did not come back and that nobody sees from outside.
	private static boolean losesItems(Place place, CompoundTag copy, BlockEntity fresh) {
		CompoundTag again = take(fresh, place.registries(), false);
		if (Objects.equals(again.get(PARTS), copy.get(PARTS)) && !OutsideContents.items(copy.getCompound(PARTS),
				place.registries(), place.proofItemsStay()).isEmpty()) {
			return false;
		}
		List<ItemStack> lost = new ArrayList<>();
		for (Loss.Lost value : Loss.between(copy, again, null)) {
			collectItems(value.value(), place.registries(), lost);
		}
		return !lost.isEmpty();
	}

	@Nullable
	private static BlockEntityType<?> type(CompoundTag copy) {
		ResourceLocation id = ResourceLocation.tryParse(copy.getString("id"));
		return id != null ? BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(id).orElse(null) : null;
	}

	private static boolean needsLevel(Place place, CompoundTag copy, @Nullable BlockEntityType<?> type) {
		if (type == null || place.alone()) {
			return false;
		}
		ReloadProof.Known known = ReloadProof.of(type, place.pos(), place.state(), copy, place.registries(), place.level());
		return known != null && known.needsLevel();
	}

	@Nullable
	private static BlockEntity readWhole(Place place, CompoundTag copy, @Nullable BlockEntityType<?> type) {
		if (needsLevel(place, copy, type)) {
			return read(place, copy, type, true);
		}
		// as a chunk load does it, with what other mods hang on that
		return type != null ? BlockEntity.loadStatic(place.pos(), place.state(), copy.copy(), place.registries()) : null;
	}

	/** A new object that has read the data; null if it cannot. */
	@Nullable
	private static BlockEntity read(Place place, CompoundTag data, @Nullable BlockEntityType<?> type, boolean levelFirst) {
		BlockEntity object = create(place, type);
		if (object == null) {
			return null;
		}
		return ForeignCode.run(() -> {
			if (levelFirst) {
				object.setLevel(place.level());
			}
			object.loadWithComponents(data.copy(), place.registries());
		}, failure -> LOGGER.debug("World history: {} at {} did not read its data", BlockEntityType.getKey(object.getType()),
				place.pos(), failure)) ? object : null;
	}

	@Nullable
	private static BlockEntity create(Place place, @Nullable BlockEntityType<?> type) {
		BlockEntity object = ForeignCode.get(() -> type != null ? type.create(place.pos(), place.state())
				: place.state().getBlock() instanceof EntityBlock block ? block.newBlockEntity(place.pos(), place.state()) : null,
				failure -> LogOnce.warn(LOGGER, place.state().getBlock(), "World history: {} makes no block entity any more",
						BuiltInRegistries.BLOCK.getKey(place.state().getBlock()), failure));
		return object != null && object.getType().isValid(place.state()) ? object : null;
	}

	/** Data that cannot be read as a whole, read name by name: each that fails is left out. */
	@Nullable
	private static Made inPieces(Place place, CompoundTag copy, @Nullable BlockEntityType<?> type) {
		CompoundTag readable = new CompoundTag();
		CompoundTag content = new CompoundTag();
		for (String key : copy.getAllKeys()) {
			(Loss.isContent(key) ? content : readable).put(key, copy.get(key));
		}
		readable.remove(PARTS);
		BlockEntity object = read(place, readable, type, false);
		if (object == null) {
			object = create(place, type);
		}
		if (object == null) {
			return null;
		}
		List<String> lost = new ArrayList<>();
		for (String key : content.getAllKeys()) {
			readable.put(key, content.get(key));
			BlockEntity more = read(place, readable, type, false);
			if (more != null) {
				object = more;
			}
			else {
				readable.remove(key);
				lost.add(key);
			}
		}
		if (!lost.isEmpty()) {
			LogOnce.warn(LOGGER, object.getType(), "World history: {} at {} comes back without {}, which it cannot read again",
					BlockEntityType.getKey(object.getType()), place.pos(), lost);
		}
		List<ItemStack> over = new ArrayList<>();
		if (!inParts(copy) || OutsideContents.items(copy.getCompound(PARTS), place.registries(), place.proofItemsStay()).isEmpty()) {
			lost.forEach(key -> collectItems(content.get(key), place.registries(), over));
		}
		if (!inParts(copy) || place.alone() || !setLevel(place, object)) {
			return new Made(object, inParts(copy), over);
		}
		return new Made(object, !OutsideContents.make(object, copy.getCompound(PARTS), place.registries(),
				place.proofItemsStay()).isEmpty(), over);
	}

	// ---- settling

	/**
	 * Makes an object that stands in the world equal to a copy in parts, as far as that goes without reading its own data:
	 * attachments, components, what others keep on it, and the contents.
	 *
	 * @param proofItemsStay see {@link Place}
	 * @return the items of the copy that did not fit into it
	 */
	public static List<ItemStack> settle(BlockEntity object, CompoundTag copy, HolderLookup.Provider registries,
			boolean proofItemsStay) {
		CompoundTag now = take(object, registries, false);
		if (now.equals(copy)) {
			return List.of();
		}
		ForeignCode.run(() -> settleOwn(object, now, copy, registries), failure -> LogOnce.warn(LOGGER, object.getType(),
				"World history: what other mods keep on {} could not be put back", BlockEntityType.getKey(object.getType()), failure));
		OutsideContents.Rest rest = OutsideContents.make(object, copy.getCompound(PARTS), registries, proofItemsStay);
		if (rest.inexact || rest.unseen) {
			LogOnce.warn(LOGGER, object.getType(), "World history: {} at {} does not hold exactly what it held: it gives out or "
					+ "takes in less than it shows", BlockEntityType.getKey(object.getType()), object.getBlockPos());
		}
		object.setChanged();
		return rest.items;
	}

	/**
	 * Gives an object those of the stacks that it does not hold already.
	 *
	 * @param stacks items proof against Stands that the block held before the object took its place
	 * @return what it does not take
	 */
	public static List<ItemStack> handOn(BlockEntity object, List<ItemStack> stacks, HolderLookup.Provider registries) {
		return stacks.isEmpty() ? List.of() : OutsideContents.add(object, OutsideContents.beyond(stacks,
				StandProofHistory.withoutPlace(take(object, registries, false), registries)));
	}

	/**
	 * Gives an object the ordinary ones of the stacks that its data has no place for: which of its places are free for
	 * them only the object itself can say.
	 *
	 * @return what it does not take, and the items proof against Stands
	 */
	public static List<ItemStack> fitIn(BlockEntity object, List<ItemStack> stacks) {
		List<ItemStack> ordinary = stacks.stream().filter(stack -> !StandProofItems.isProtected(stack)).toList();
		if (ordinary.isEmpty()) {
			return stacks;
		}
		List<ItemStack> left = new ArrayList<>(stacks);
		left.removeAll(ordinary);
		left.addAll(OutsideContents.add(object, ordinary));
		return left;
	}

	private static void settleOwn(BlockEntity object, CompoundTag now, CompoundTag copy, HolderLookup.Provider registries) {
		AttachmentRestore.restore(object, compound(now, ATTACHMENTS), compound(copy, ATTACHMENTS),
				data -> ((AttachmentHolderHistoryAccessor) object).jojo_ripples$historyReadAttachments(registries, data), id -> false);
		if (!Objects.equals(now.get(PERSISTENT), copy.get(PERSISTENT))) {
			CompoundTag persistent = object.getPersistentData();
			List.copyOf(persistent.getAllKeys()).forEach(persistent::remove);
			persistent.merge(copy.getCompound(PERSISTENT));
		}
		if (!Objects.equals(now.get(COMPONENTS), copy.get(COMPONENTS))) {
			object.setComponents(DataComponentMap.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE),
					copy.getCompound(COMPONENTS)).getOrThrow());
		}
	}

	@Nullable
	private static CompoundTag compound(CompoundTag tag, String key) {
		return tag.contains(key, Tag.TAG_COMPOUND) ? tag.getCompound(key) : null;
	}

	// ---- a copy nothing can be made of

	/**
	 * Everything a copy holds as items, for a block that cannot come back.
	 *
	 * @param proofItemsStay see {@link Place}: then none of them is among these, also not in a box
	 */
	public static List<ItemStack> items(CompoundTag copy, HolderLookup.Provider registries, boolean proofItemsStay) {
		List<ItemStack> items = inParts(copy) ? OutsideContents.items(copy.getCompound(PARTS), registries, proofItemsStay) : List.of();
		if (items.isEmpty()) {
			items = new ArrayList<>();
			List<ItemStack> all = new ArrayList<>();
			// by its entries: a type with a count of its own, named like an item, would pass for a stack
			for (String key : ShownItems.heldIn(copy)) {
				if (isOwnContent(key)) {
					collectItems(copy.get(key), registries, all);
				}
			}
			for (ItemStack stack : all) {
				ItemStack goesBack = proofItemsStay ? StandProofHistory.withoutProof(stack, registries) : stack;
				if (!goesBack.isEmpty()) {
					items.add(goesBack);
				}
			}
		}
		return items;
	}

	/**
	 * Names everything a copy holds without reading it; what it only shows ({@link ShownItems}) is not among it.
	 *
	 * @param visit gets a stack's saved data, whose own count may be another, and how many there are of it
	 */
	public static void forEachStack(CompoundTag copy, ObjIntConsumer<CompoundTag> visit) {
		List<String> held = ShownItems.heldIn(copy);
		if (!held.isEmpty() && inParts(copy) && OutsideContents.forEachStack(copy.getCompound(PARTS), visit)) {
			return;
		}
		for (String key : held) {
			if (isOwnContent(key)) {
				eachStack(copy.get(key), visit);
			}
		}
	}

	/** Whether a value right in a copy may say what the block holds. The components are those its item had. */
	static boolean isOwnContent(String topLevelKey) {
		return Loss.isContent(topLevelKey) && !topLevelKey.equals(COMPONENTS);
	}

	/** The state of a block of the game that shows whether something is in it, for data in which that is another. */
	public static BlockState stateFor(BlockState state, CompoundTag data) {
		if (state.getBlock() instanceof JukeboxBlock) {
			return state.setValue(JukeboxBlock.HAS_RECORD, data.contains("RecordItem"));
		}
		if (state.getBlock() instanceof LecternBlock) {
			return state.setValue(LecternBlock.HAS_BOOK, data.contains("Book"));
		}
		if (state.getBlock() instanceof ChiseledBookShelfBlock) {
			BlockState shown = state;
			List<BooleanProperty> slots = ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES;
			for (int slot = 0; slot < slots.size(); slot++) {
				int at = slot;
				shown = shown.setValue(slots.get(slot), data.getList("Items", Tag.TAG_COMPOUND).stream()
						.anyMatch(book -> ((CompoundTag) book).getByte("Slot") == at));
			}
			return shown;
		}
		return state;
	}

	/** {@link #forEachStack} for any saved data. */
	public static void eachStack(Tag tag, ObjIntConsumer<CompoundTag> visit) {
		if (tag instanceof CompoundTag compound) {
			if (SavedStack.is(compound)) {
				visit.accept(compound, SavedStack.count(compound));
			}
			else {
				ShownItems.heldIn(compound).forEach(key -> eachStack(compound.get(key), visit));
			}
		}
		else if (tag instanceof ListTag list) {
			list.forEach(element -> eachStack(element, visit));
		}
	}

	private static void collectItems(Tag tag, HolderLookup.Provider registries, List<ItemStack> into) {
		if (tag instanceof CompoundTag compound) {
			ItemStack stack = SavedStack.is(compound)
					? SavedStack.one(compound, registries).copyWithCount(SavedStack.count(compound)) : ItemStack.EMPTY;
			if (!stack.isEmpty()) {
				into.add(stack);
				return;
			}
			for (String key : ShownItems.heldIn(compound)) {
				collectItems(compound.get(key), registries, into);
			}
		}
		else if (tag instanceof ListTag list) {
			list.forEach(element -> collectItems(element, registries, into));
		}
	}
}
