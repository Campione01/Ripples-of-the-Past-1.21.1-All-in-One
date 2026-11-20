package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.objects.Object2IntOpenCustomHashMap;

import rotp.core.api.fate.FateNode;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * A player's use of a block, whose result on the block fate brings about together with his side of it (owner, R773
 * G9): an anvil's wear, the items moved between him and a container, a cake's bites, a composter's level and a respawn
 * anchor's charges. A block whose use has no side of his (a door, a lever) stays the world's, and placing or breaking
 * blocks is terrain: both stay rewound.
 */
final class BlockUses {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** A container larger than this is not watched: a mod's mass storage. */
	static final int MAX_SLOTS = 256;
	// a cake's bite, as CakeBlock.eat gives it
	private static final int BITE_NUTRITION = 2;
	private static final float BITE_SATURATION = 0.1F;

	private BlockUses() {}

	/** The blocks whose own state a use changes, each with the way it goes. */
	enum Family {
		/** Worn a stage at a time, and removed when worn out by use. */
		ANVIL,
		/** Eaten a bite at a time, and gone at the last; a candle cake's first bite makes it a cake. */
		CAKE,
		/** Filled an item at a time; a full one is emptied of its bone meal. */
		COMPOSTER,
		/** Charged a glowstone at a time. */
		ANCHOR;

		/** What a use of the block takes from his hand, one at a click: a candle, an item to compost, glowstone. */
		boolean takes(ItemStack held) {
			return switch (this) {
				case ANVIL -> false;
				case CAKE -> held.is(ItemTags.CANDLES);
				case COMPOSTER -> ComposterBlock.COMPOSTABLES.containsKey(held.getItem());
				case ANCHOR -> held.is(Items.GLOWSTONE);
			};
		}
	}

	@Nullable
	static Family family(BlockState state) {
		if (state.is(BlockTags.ANVIL)) {
			return Family.ANVIL;
		}
		if (state.is(Blocks.CAKE) || state.is(BlockTags.CANDLE_CAKES)) {
			return Family.CAKE;
		}
		if (state.is(Blocks.COMPOSTER)) {
			return Family.COMPOSTER;
		}
		return state.is(Blocks.RESPAWN_ANCHOR) ? Family.ANCHOR : null;
	}

	/** Whether a state is one a use of the family can leave: its own blocks, and nothing where a use removes it. */
	private static boolean belongs(Family family, BlockState state) {
		return family(state) == family || (state.isAir() && (family == Family.ANVIL || family == Family.CAKE));
	}

	/** How far a block of the family has gone: worn, eaten, filled, charged. */
	private static int progress(Family family, BlockState state) {
		return switch (family) {
			case ANVIL -> state.isAir() ? 3 : state.is(Blocks.DAMAGED_ANVIL) ? 2 : state.is(Blocks.CHIPPED_ANVIL) ? 1 : 0;
			case CAKE -> state.isAir() ? CakeBlock.MAX_BITES + 1 : state.is(Blocks.CAKE) ? state.getValue(CakeBlock.BITES) : 0;
			case COMPOSTER -> state.getValue(ComposterBlock.LEVEL);
			case ANCHOR -> state.getValue(RespawnAnchorBlock.CHARGE);
		};
	}

	@Nullable
	private static Property<Integer> progressProperty(Family family) {
		return switch (family) {
			case ANVIL -> null;
			case CAKE -> CakeBlock.BITES;
			case COMPOSTER -> ComposterBlock.LEVEL;
			case ANCHOR -> RespawnAnchorBlock.CHARGE;
		};
	}

	/**
	 * The container of a block, both halves of a double chest as one; null for a block that only takes items into its
	 * state (a composter) and for mass storage.
	 */
	@Nullable
	static Container containerAt(Level level, BlockPos pos, BlockState state) {
		if (state.getBlock() instanceof WorldlyContainerHolder || !state.hasBlockEntity()) {
			return null;
		}
		BlockEntity entity = level.getBlockEntity(pos);
		if (!(entity instanceof Container container)) {
			return null;
		}
		Container whole = container;
		if (state.getBlock() instanceof ChestBlock chest) {
			Container both = ChestBlock.getContainer(chest, state, level, pos, true);
			if (both != null) {
				whole = both;
			}
		}
		return whole.getContainerSize() <= MAX_SLOTS ? whole : null;
	}

	/** A block whose screen turns an item he puts in into another for levels and materials: an anvil, an enchanting table. */
	static boolean station(BlockState state) {
		return state.is(BlockTags.ANVIL) || state.is(Blocks.ENCHANTING_TABLE);
	}

	/** Whether a use of this block is watched: one of the families, a station, or a container. */
	static boolean watched(Level level, BlockPos pos, BlockState state) {
		return family(state) != null || station(state) || containerAt(level, pos, state) != null;
	}

	/**
	 * One use of a station (G10): the item he put in, what it cost, and what it became.
	 *
	 * @param materialCount how many of the material the use took
	 */
	static CompoundTag craft(ItemStack input, ItemStack material, int materialCount, ItemStack result, int levels,
			HolderLookup.Provider registries) {
		CompoundTag craft = new CompoundTag();
		craft.put("Input", input.save(registries));
		if (!material.isEmpty() && materialCount > 0) {
			craft.put("Material", material.copyWithCount(1).save(registries));
			craft.putInt("MaterialCount", materialCount);
		}
		craft.put("Result", result.save(registries));
		craft.putInt("Levels", levels);
		return craft;
	}

	// ---- recording

	/** A block a player used, as it stood before the use (a click), or at the last look (its screen still open). */
	static final class Place {
		final ResourceKey<Level> dimension;
		final BlockPos pos;
		private BlockState state;
		@Nullable private ItemStack[] slots;
		/** What he held in the hands he used it with: a use that takes its cost takes it from these. */
		private final List<ItemStack> held = new ArrayList<>(2);

		private Place(ResourceKey<Level> dimension, BlockPos pos) {
			this.dimension = dimension;
			this.pos = pos.immutable();
		}

		static Place of(ServerLevel level, BlockPos pos) {
			Place place = new Place(level.dimension(), pos);
			place.take(level);
			return place;
		}

		boolean same(Place other) {
			return dimension.equals(other.dimension) && pos.equals(other.pos);
		}

		void hold(ItemStack stack) {
			if (!stack.isEmpty()) {
				held.add(stack.copyWithCount(1));
			}
		}

		/** How it stands now, for the next look; what he held went with the click. */
		void again(MinecraftServer server) {
			held.clear();
			ServerLevel level = server.getLevel(dimension);
			if (level != null && level.isLoaded(pos)) {
				take(level);
			}
		}

		private void take(ServerLevel level) {
			state = level.getBlockState(pos);
			Container container = containerAt(level, pos, state);
			if (container == null) {
				slots = null;
				return;
			}
			slots = new ItemStack[container.getContainerSize()];
			for (int index = 0; index < slots.length; index++) {
				slots[index] = container.getItem(index).copy();
			}
		}
	}

	/**
	 * What a use at a place came to since it was taken, as the payload of a node, or null for nothing.
	 *
	 * @param before his items at the last look, or null at a first look: what is matched as moved or taken by the use
	 *               is taken out of it, so that the look at his items does not count it again
	 * @param click  whether the place was clicked in this tick: only a click takes a cost from his hand
	 * @param crafts the uses of its screen in this tick, if it is a station ({@link #craft})
	 */
	@Nullable
	static CompoundTag compare(ServerPlayer player, Place place, @Nullable Object2IntOpenCustomHashMap<ItemStack> before,
			Object2IntOpenCustomHashMap<ItemStack> now, boolean click, List<CompoundTag> crafts) {
		ServerLevel level = player.server.getLevel(place.dimension);
		if (level == null || !level.isLoaded(place.pos)) {
			return null;
		}
		HolderLookup.Provider registries = player.registryAccess();
		BlockState state = level.getBlockState(place.pos);
		CompoundTag payload = new CompoundTag();
		Family family = family(place.state);
		if (family != null && !state.equals(place.state) && belongs(family, state)) {
			payload.put("From", NbtUtils.writeBlockState(place.state));
			payload.put("To", NbtUtils.writeBlockState(state));
		}
		if (place.slots != null && before != null) {
			Container container = containerAt(level, place.pos, state);
			if (container != null && container.getContainerSize() == place.slots.length) {
				ListTag moves = new ListTag();
				for (int slot = 0; slot < place.slots.length; slot++) {
					ItemStack was = place.slots[slot];
					ItemStack is = container.getItem(slot);
					if (ItemStack.matches(was, is)) {
						continue;
					}
					if (!was.isEmpty() && !is.isEmpty() && ItemStack.isSameItemSameComponents(was, is)) {
						matched(moves, slot, is, is.getCount() - was.getCount(), before, now, registries);
						continue;
					}
					if (!was.isEmpty()) {
						matched(moves, slot, was, -was.getCount(), before, now, registries);
					}
					if (!is.isEmpty()) {
						matched(moves, slot, is, is.getCount(), before, now, registries);
					}
				}
				if (!moves.isEmpty()) {
					payload.put("Moves", moves);
				}
			}
		}
		if (click && family != null && before != null) {
			ListTag took = new ListTag();
			// each click takes one of what the block takes, from the hand it was made with
			for (ItemStack held : place.held) {
				if (!family.takes(held)) {
					continue;
				}
				ItemStack key = PlayerLook.unworn(held).copyWithCount(1);
				int lost = Math.min(1, before.getInt(key) - now.getInt(key));
				if (lost > 0) {
					before.addTo(key, -lost);
					CompoundTag entry = new CompoundTag();
					entry.put("Item", key.save(registries));
					entry.putInt("Count", lost);
					took.add(entry);
				}
			}
			if (!took.isEmpty()) {
				payload.put("Took", took);
			}
		}
		if (!crafts.isEmpty()) {
			ListTag list = new ListTag();
			list.addAll(crafts);
			payload.put("Crafts", list);
		}
		if (payload.isEmpty()) {
			return null;
		}
		payload.putString("Dimension", place.dimension.location().toString());
		payload.putInt("X", place.pos.getX());
		payload.putInt("Y", place.pos.getY());
		payload.putInt("Z", place.pos.getZ());
		payload.putString("Block", BuiltInRegistries.BLOCK.getKey(place.state.getBlock()).toString());
		return payload;
	}

	// a slot's change of an item, as far as his own opposite change of that item accounts for it: the rest is the
	// container's own doing (a furnace smelting, a hopper) or another's
	private static void matched(ListTag moves, int slot, ItemStack item, int change,
			Object2IntOpenCustomHashMap<ItemStack> before, Object2IntOpenCustomHashMap<ItemStack> now,
			HolderLookup.Provider registries) {
		ItemStack key = PlayerLook.unworn(item).copyWithCount(1);
		int his = now.getInt(key) - before.getInt(key);
		int count = change > 0 ? Math.min(change, -his) : -Math.min(-change, his);
		if (change > 0 ? count <= 0 : count >= 0) {
			return;
		}
		// his count before is moved by what the container accounts for: less for what went in, more for what came out
		before.addTo(key, -count);
		CompoundTag move = new CompoundTag();
		move.putInt("Slot", slot);
		move.put("Item", item.copyWithCount(1).save(registries));
		move.putInt("Count", count);
		moves.add(move);
	}

	/** Two uses of one place within the coalescing window: the first state before, the last after, moves summed. */
	static CompoundTag merge(CompoundTag earlier, CompoundTag later) {
		CompoundTag merged = later.copy();
		if (earlier.contains("From")) {
			merged.put("From", earlier.getCompound("From").copy());
			if (!later.contains("To")) {
				merged.put("To", earlier.getCompound("To").copy());
			}
		}
		putSummed(merged, "Moves", earlier, later, true);
		putSummed(merged, "Took", earlier, later, false);
		// each use of a station is its own: they come again one after the other
		ListTag crafts = earlier.getList("Crafts", Tag.TAG_COMPOUND).copy();
		crafts.addAll(later.getList("Crafts", Tag.TAG_COMPOUND).copy());
		merged.remove("Crafts");
		if (!crafts.isEmpty()) {
			merged.put("Crafts", crafts);
		}
		return merged;
	}

	private static void putSummed(CompoundTag merged, String key, CompoundTag earlier, CompoundTag later, boolean bySlot) {
		Map<String, CompoundTag> sums = new LinkedHashMap<>();
		for (CompoundTag payload : List.of(earlier, later)) {
			ListTag list = payload.getList(key, Tag.TAG_COMPOUND);
			for (int index = 0; index < list.size(); index++) {
				CompoundTag entry = list.getCompound(index);
				String id = (bySlot ? entry.getInt("Slot") + "|" : "") + entry.getCompound("Item");
				CompoundTag sum = sums.computeIfAbsent(id, ignored -> {
					CompoundTag fresh = entry.copy();
					fresh.putInt("Count", 0);
					return fresh;
				});
				sum.putInt("Count", sum.getInt("Count") + entry.getInt("Count"));
			}
		}
		ListTag summed = new ListTag();
		for (CompoundTag sum : sums.values()) {
			if (sum.getInt("Count") != 0) {
				summed.add(sum);
			}
		}
		merged.remove(key);
		if (!summed.isEmpty()) {
			merged.put(key, summed);
		}
	}

	/** Whether coalesced uses came to nothing: what went in came out again. */
	static boolean empty(CompoundTag payload) {
		return !payload.contains("To") && !payload.contains("Moves") && !payload.contains("Took") && !payload.contains("Crafts");
	}

	// ---- coming due

	/**
	 * Brings his use about again at its place.
	 *
	 * @return whether the place took it: false when it is not loaded or holds another kind of block now
	 */
	static boolean apply(ServerPlayer player, FateNode node) {
		CompoundTag payload = node.payload();
		ResourceLocation dimensionId = ResourceLocation.tryParse(payload.getString("Dimension"));
		ServerLevel level = dimensionId != null
				? player.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimensionId)) : null;
		BlockPos pos = new BlockPos(payload.getInt("X"), payload.getInt("Y"), payload.getInt("Z"));
		if (level == null || !level.isLoaded(pos)) {
			skip(player, payload, "its level or its chunk is not loaded");
			return false;
		}
		ResourceLocation blockId = ResourceLocation.tryParse(payload.getString("Block"));
		Optional<Block> recorded = blockId != null ? BuiltInRegistries.BLOCK.getOptional(blockId) : Optional.empty();
		BlockState now = level.getBlockState(pos);
		if (recorded.isEmpty() || !sameKind(recorded.get(), now)) {
			skip(player, payload, "the place holds " + BuiltInRegistries.BLOCK.getKey(now.getBlock()) + " now");
			return false;
		}
		if (payload.contains("Crafts")) {
			// a station's use comes again only with the item he put in; without it nothing of the use happens, the
			// anvil's wear neither
			ListTag crafts = payload.getList("Crafts", Tag.TAG_COMPOUND);
			int done = 0;
			for (int index = 0; index < crafts.size(); index++) {
				CompoundTag craft = crafts.getCompound(index);
				if (craftAgain(player, craft)) {
					done++;
				}
				else {
					skip(player, payload, "he no longer has the " + craft.getCompound("Input").getString("id")
							+ " he put in" + (crafts.size() > 1 ? " (use " + (index + 1) + " of " + crafts.size() + ")" : ""));
				}
			}
			if (done == 0) {
				return false;
			}
			if (!payload.contains("To")) {
				if (now.is(Blocks.ENCHANTING_TABLE)) {
					level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
				}
				else {
					level.levelEvent(1030, pos, 0);
				}
			}
		}
		if (payload.contains("To")) {
			HolderLookup.RegistryLookup<Block> blocks = BuiltInRegistries.BLOCK.asLookup();
			state(player, level, pos, now, NbtUtils.readBlockState(blocks, payload.getCompound("From")),
					NbtUtils.readBlockState(blocks, payload.getCompound("To")));
		}
		if (payload.contains("Moves")) {
			moveAgain(player, level, pos, payload);
		}
		if (payload.contains("Took")) {
			takeAgain(player, payload.getList("Took", Tag.TAG_COMPOUND));
		}
		return true;
	}

	private static void skip(ServerPlayer player, CompoundTag payload, String why) {
		LOGGER.info("Fate ledger: {}'s use of {} at {} {} {} in {} is skipped: {}", player.getGameProfile().getName(),
				payload.getString("Block"), payload.getInt("X"), payload.getInt("Y"), payload.getInt("Z"),
				payload.getString("Dimension"), why);
	}

	// the same block, or one of the same family: any anvil for an anvil, a cake or a candle cake for a cake
	private static boolean sameKind(Block recorded, BlockState now) {
		Family family = family(recorded.defaultBlockState());
		return family != null ? family(now) == family : now.is(recorded);
	}

	// forward only: an anvil is never repaired, a cake never grows back, a level or a charge never drops
	private static void state(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState now, BlockState from,
			BlockState to) {
		Family family = family(from);
		if (family == null || !belongs(family, to)) {
			return;
		}
		int was = progress(family, from);
		int goal = progress(family, to);
		if (goal <= was) {
			// not a step forward (a full composter emptied, a candle put on a cake): only where it stands as it did
			if (!now.equals(from)) {
				return;
			}
			if (family == Family.COMPOSTER && goal == 0) {
				ComposterBlock.extractProduce(player, now, level, pos);
			}
			else {
				level.setBlock(pos, to, Block.UPDATE_ALL);
			}
			return;
		}
		int here = progress(family, now);
		if (here >= goal) {
			return;
		}
		if (to.isAir()) {
			level.removeBlock(pos, false);
		}
		else {
			level.setBlock(pos, keepingTheRest(to, now, progressProperty(family)), Block.UPDATE_ALL);
		}
		switch (family) {
			case ANVIL -> level.levelEvent(to.isAir() ? 1029 : 1030, pos, 0);
			case CAKE -> {
				if (family(now) == Family.CAKE && !now.is(Blocks.CAKE)) {
					// a candle cake's first bite: its candle comes off, as CandleCakeBlock does it
					Block.dropResources(now, level, pos);
				}
				// only the bites of his own use, and not one the cake had lost already
				for (int bite = Math.min(goal - here, goal - was); bite > 0; bite--) {
					player.getFoodData().eat(BITE_NUTRITION, BITE_SATURATION);
				}
			}
			case COMPOSTER -> level.levelEvent(1500, pos, 1);
			case ANCHOR -> level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1.0F, 1.0F);
		}
	}

	// the recorded result, with every other property as the place has it now (an anvil's facing)
	private static BlockState keepingTheRest(BlockState result, BlockState now, @Nullable Property<Integer> progress) {
		BlockState kept = result;
		for (Property<?> property : now.getProperties()) {
			if (property != progress && kept.hasProperty(property)) {
				kept = copy(kept, now, property);
			}
		}
		return kept;
	}

	private static <T extends Comparable<T>> BlockState copy(BlockState into, BlockState from, Property<T> property) {
		return into.setValue(property, from.getValue(property));
	}

	// moved, never made: out of the container as far as it still holds them, into it as far as he still has them and it
	// has room
	private static void moveAgain(ServerPlayer player, ServerLevel level, BlockPos pos, CompoundTag payload) {
		Container container = containerAt(level, pos, level.getBlockState(pos));
		if (container == null) {
			skip(player, payload, "it holds no container now");
			return;
		}
		Inventory inventory = player.getInventory();
		ListTag moves = payload.getList("Moves", Tag.TAG_COMPOUND);
		for (int index = 0; index < moves.size(); index++) {
			CompoundTag move = moves.getCompound(index);
			ItemStack item = ItemStack.parseOptional(player.registryAccess(), move.getCompound("Item"));
			int count = move.getInt("Count");
			int slot = move.getInt("Slot");
			if (item.isEmpty() || count == 0) {
				continue;
			}
			if (count < 0) {
				outOf(container, slot, item, -count, inventory);
			}
			else {
				into(container, slot, item, count, inventory);
			}
		}
		container.setChanged();
		inventory.setChanged();
	}

	private static void outOf(Container container, int slot, ItemStack item, int wanted, Inventory inventory) {
		int left = wanted;
		// the recorded slot first, then the others
		for (int pass = 0; pass < 2 && left > 0; pass++) {
			for (int index = 0; index < container.getContainerSize() && left > 0; index++) {
				if ((index == slot) != (pass == 0)) {
					continue;
				}
				ItemStack stack = container.getItem(index);
				if (!PlayerLook.sameIgnoringWear(stack, item)) {
					continue;
				}
				ItemStack part = container.removeItem(index, Math.min(left, stack.getCount()));
				left -= part.getCount();
				// what does not fit falls at his feet
				inventory.placeItemBackInInventory(part);
			}
		}
	}

	private static void into(Container container, int slot, ItemStack item, int wanted, Inventory inventory) {
		int left = wanted;
		for (int index = 0; index < inventory.getContainerSize() && left > 0; index++) {
			ItemStack his = inventory.getItem(index);
			if (!PlayerLook.sameIgnoringWear(his, item)) {
				continue;
			}
			int put = insert(container, slot, his, Math.min(left, his.getCount()));
			if (put <= 0) {
				// no room for it: the rest stays with him
				return;
			}
			his.shrink(put);
			left -= put;
		}
	}

	// into the recorded slot first, then onto stacks of the same item, then into empty slots; returns how many went in
	private static int insert(Container container, int slot, ItemStack stack, int amount) {
		int left = amount;
		for (int pass = 0; pass < 3 && left > 0; pass++) {
			for (int index = 0; index < container.getContainerSize() && left > 0; index++) {
				if ((index == slot) != (pass == 0)) {
					continue;
				}
				ItemStack there = container.getItem(index);
				if ((pass == 1 && there.isEmpty()) || (pass == 2 && !there.isEmpty())
						|| !container.canPlaceItem(index, stack)) {
					continue;
				}
				int room;
				if (there.isEmpty()) {
					room = container.getMaxStackSize(stack);
				}
				else if (ItemStack.isSameItemSameComponents(there, stack)) {
					room = container.getMaxStackSize(there) - there.getCount();
				}
				else {
					continue;
				}
				int put = Math.min(left, room);
				if (put <= 0) {
					continue;
				}
				container.setItem(index, there.isEmpty() ? stack.copyWithCount(put) : there.copyWithCount(there.getCount() + put));
				left -= put;
			}
		}
		return amount - left;
	}

	// as far as he has it, the same item first, then any of its kind; never eaten
	private static void takeAgain(ServerPlayer player, ListTag took) {
		Inventory inventory = player.getInventory();
		for (int entry = 0; entry < took.size(); entry++) {
			ItemStack recorded = ItemStack.parseOptional(player.registryAccess(), took.getCompound(entry).getCompound("Item"));
			int left = took.getCompound(entry).getInt("Count");
			for (int pass = 0; pass < 2 && left > 0 && !recorded.isEmpty(); pass++) {
				for (int index = 0; index < inventory.getContainerSize() && left > 0; index++) {
					ItemStack stack = inventory.getItem(index);
					boolean matches = pass == 0 ? PlayerLook.sameIgnoringWear(stack, recorded) : stack.is(recorded.getItem());
					if (stack.isEmpty() || !matches) {
						continue;
					}
					int take = Math.min(left, stack.getCount());
					stack.shrink(take);
					left -= take;
				}
			}
		}
		inventory.setChanged();
	}

	/**
	 * A station's use again (G10): the item he put in becomes what it became then, and the levels and the material are
	 * taken as far as he has them. It is the one node that leaves him an item he did not have: not given, made out of
	 * his own item by the same use, so it comes only while he still has that item.
	 *
	 * @return whether he had the item he put in
	 */
	private static boolean craftAgain(ServerPlayer player, CompoundTag craft) {
		HolderLookup.Provider registries = player.registryAccess();
		ItemStack input = ItemStack.parseOptional(registries, craft.getCompound("Input"));
		ItemStack result = ItemStack.parseOptional(registries, craft.getCompound("Result"));
		Inventory inventory = player.getInventory();
		if (input.isEmpty() || result.isEmpty()) {
			return false;
		}
		int have = 0;
		int first = -1;
		for (int index = 0; index < inventory.getContainerSize(); index++) {
			ItemStack stack = inventory.getItem(index);
			if (PlayerLook.sameIgnoringWear(stack, input)) {
				have += stack.getCount();
				first = first < 0 ? index : first;
			}
		}
		if (have < input.getCount()) {
			return false;
		}
		ItemStack his = inventory.getItem(first);
		if (result.is(his.getItem()) && result.isDamageableItem() && his.isDamageableItem()) {
			// his item's own wear, moved by what the use did to the wear then (a repair lowers it, an enchant leaves it)
			int change = result.getDamageValue() - input.getDamageValue();
			result.setDamageValue(Math.max(0, Math.min(result.getMaxDamage() - 1, his.getDamageValue() + change)));
		}
		int left = input.getCount();
		for (int index = first; index < inventory.getContainerSize() && left > 0; index++) {
			ItemStack stack = inventory.getItem(index);
			if (PlayerLook.sameIgnoringWear(stack, input)) {
				int take = Math.min(left, stack.getCount());
				stack.shrink(take);
				left -= take;
			}
		}
		if (inventory.getItem(first).isEmpty()) {
			inventory.setItem(first, result);
		}
		else {
			inventory.placeItemBackInInventory(result);
		}
		// the material of the same data only: the result itself may be of its kind (two swords made one)
		if (craft.contains("Material")) {
			ItemStack material = ItemStack.parseOptional(registries, craft.getCompound("Material"));
			int wanted = craft.getInt("MaterialCount");
			for (int index = 0; index < inventory.getContainerSize() && wanted > 0 && !material.isEmpty(); index++) {
				ItemStack stack = inventory.getItem(index);
				if (PlayerLook.sameIgnoringWear(stack, material)) {
					int take = Math.min(wanted, stack.getCount());
					stack.shrink(take);
					wanted -= take;
				}
			}
		}
		int levels = Math.min(craft.getInt("Levels"), player.experienceLevel);
		if (levels > 0) {
			player.giveExperienceLevels(-levels);
		}
		inventory.setChanged();
		return true;
	}
}
