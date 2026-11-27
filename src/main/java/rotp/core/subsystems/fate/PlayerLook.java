package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenCustomHashMap;

import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;
import rotp.core.subsystems.history.image.AttachmentHistory;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a ledger learns about a player by looking at him at the tick's end instead of hearing of each cause: the items
 * he used up, the wear of what he holds and wears, the levels he spent, the changes of other mods' data on him, and
 * his uses of blocks. Each look compares with the one before. Nothing is recorded for what he gained from the world,
 * which was rewound and still holds it; an item moved between him and a container is a move of his block use, both
 * sides together.
 */
final class PlayerLook {
	/** How often a player's data attachments are looked at, in ticks. */
	static final int MOD_DATA_TICKS = 5;
	/** A path that changed in more than half of this many looks changes all the time. */
	static final int CONTINUOUS_LOOKS = 20;
	/** A mod data node larger than this is not taken. */
	static final int MAX_MOD_DATA_BYTES = 4096;

	private static final EquipmentSlot[] ROLES = EquipmentSlot.values();

	/** Slot by slot, the stack object and its count at the last look: the game tells nobody when a stack shrinks. */
	private ItemStack[] slotStacks = new ItemStack[0];
	private int[] slotCounts = new int[0];
	@Nullable private Object2IntOpenCustomHashMap<ItemStack> counts;
	private final Map<EquipmentSlot, Worn> worn = new EnumMap<>(EquipmentSlot.class);
	private int level = -1;
	@Nullable private CompoundTag attachments;
	private boolean attachmentsSeen;
	/** Per attachment and path: one bit per look, set when the path changed in it. */
	private final Map<String, Long> pathChanges = new HashMap<>();

	/** Set by the game's own events in this tick, read and cleared by the look at its end. */
	@Nullable Item usedUp;
	final Set<Item> tossed = new LinkedHashSet<>();
	/** Slots whose item broke: the emptied slot that follows is not an item taken off. */
	final Map<EquipmentSlot, Integer> broke = new EnumMap<>(EquipmentSlot.class);
	/** Blocks he used in this tick, each as it stood before his use. */
	private final List<BlockUses.Place> touched = new ArrayList<>(1);
	/** The screen he opened at a place, and that place as it stood at the last look: watched while the screen is open. */
	@Nullable private AbstractContainerMenu watchedMenu;
	@Nullable private BlockUses.Place watched;
	@Nullable private AbstractContainerMenu lastMenu;
	@Nullable private AbstractContainerMenu openedContainerMenu;
	@Nullable private BlockUses.Place openedContainer;
	/** The uses of a station's screen in this tick, each with the screen it was made in. */
	private final List<Craft> crafts = new ArrayList<>(1);
	@Nullable private AbstractContainerMenu stationMenu;
	@Nullable private BlockUses.Place stationPlace;
	private ItemStack stationInput = ItemStack.EMPTY;
	private ItemStack stationResult = ItemStack.EMPTY;
	@Nullable private Enchanting enchanting;

	private record Worn(Item item, int damage) {}

	private record Craft(BlockUses.Place place, CompoundTag craft, int levels) {}

	// an enchant heard of, waiting for its lapis to be taken: that count is its levels too
	private record Enchanting(AbstractContainerMenu menu, ItemStack input, ItemStack result, ItemStack lapis, int lapisBefore) {}

	void menuOpened(AbstractContainerMenu menu) {
		if (touched.isEmpty()) {
			return;
		}
		BlockUses.Place place = touched.getLast();
		if (place.hasContainer()) {
			openedContainerMenu = menu;
			openedContainer = place;
		}
		if (!(menu instanceof AnvilMenu || menu instanceof EnchantmentMenu) || !place.station()) {
			return;
		}
		stationMenu = menu;
		stationPlace = place;
		ItemStack item = menu.getSlot(0).getItem();
		stationInput = menu instanceof EnchantmentMenu && item.isEnchantable() ? item.copy() : ItemStack.EMPTY;
		stationResult = menu instanceof AnvilMenu ? menu.getSlot(AnvilMenu.RESULT_SLOT).getItem().copy() : ItemStack.EMPTY;
		menu.addSlotListener(new ContainerListener() {
			@Override
			public void slotChanged(AbstractContainerMenu changed, int slot, ItemStack stack) {
				if (changed != stationMenu) {
					return;
				}
				if (changed instanceof AnvilMenu && slot == AnvilMenu.RESULT_SLOT) {
					stationResult = stack.copy();
				}
				else if (changed instanceof EnchantmentMenu && slot == 0 && stack.isEnchantable()) {
					stationInput = stack.copy();
				}
			}

			@Override
			public void dataChanged(AbstractContainerMenu changed, int index, int value) {}
		});
	}

	/** He took what an anvil made: the event tells it before the anvil's screen takes its inputs. */
	void anvilTaken(ServerPlayer player, ItemStack output, ItemStack left, ItemStack right) {
		if (!(player.containerMenu instanceof AnvilMenu anvil) || anvil != stationMenu || stationPlace == null || left.isEmpty()) {
			return;
		}
		// Quick move may empty the result stack before onTake.
		ItemStack made = !output.isEmpty() ? output.copy() : stationResult.copy();
		if (made.isEmpty()) {
			return;
		}
		int levels = anvil.getCost();
		// as AnvilMenu.onTake takes the right input: its repair count, or all of it when the use was no repair
		int material = right.isEmpty() ? 0
				: anvil.repairItemCountCost > 0 ? Math.min(anvil.repairItemCountCost, right.getCount()) : right.getCount();
		CompoundTag craft = BlockUses.craft(left.copy(), right, material, made, levels, player.registryAccess());
		BlockState before = stationPlace.stateNow(player.server);
		if (before != null && BlockUses.family(before) == BlockUses.Family.ANVIL) {
			craft.put("AnvilFrom", NbtUtils.writeBlockState(before));
		}
		crafts.add(new Craft(stationPlace, craft, levels));
	}

	/** The menu has replaced the enchantable input by the time the enchant event fires. */
	void enchanted(ServerPlayer player, ItemStack result) {
		AbstractContainerMenu menu = player.containerMenu;
		if (!(menu instanceof EnchantmentMenu) || menu != stationMenu || stationPlace == null || stationInput.isEmpty()) {
			return;
		}
		ItemStack lapis = menu.getSlot(1).getItem();
		enchanting = new Enchanting(menu, stationInput, result.copy(), lapis.copyWithCount(1), lapis.getCount());
		stationInput = ItemStack.EMPTY;
	}

	/** The game counts an enchant after it took the lapis, which is as many as the levels the enchant took. */
	void enchantCounted(ServerPlayer player) {
		Enchanting done = enchanting;
		enchanting = null;
		if (done == null || player.containerMenu != done.menu() || stationPlace == null || done.lapisBefore() <= 0) {
			return;
		}
		ItemStack left = done.menu().getSlot(1).getItem();
		int used = done.lapisBefore() - (ItemStack.isSameItemSameComponents(left, done.lapis()) ? left.getCount() : 0);
		if (used > 0) {
			crafts.add(new Craft(stationPlace, BlockUses.craft(done.input(), done.lapis(), used, done.result(), used,
					player.registryAccess()), used));
		}
	}

	/** He used a block whose use fate keeps; the hand's item is what a use that takes its cost takes. */
	void touch(BlockUses.Place place, ItemStack held) {
		for (BlockUses.Place known : touched) {
			if (known.same(place)) {
				known.hold(held);
				known.jukeboxEjection |= place.jukeboxEjection;
				return;
			}
		}
		place.hold(held);
		touched.add(place);
	}

	void blockGameEvent(ServerLevel level, BlockPos pos, boolean eat) {
		for (BlockUses.Place place : touched) {
			if (place.dimension.equals(level.dimension()) && place.pos.equals(pos)) {
				place.blockGameEvent(level.getBlockState(pos), eat);
				return;
			}
		}
	}

	void look(FateRuntime runtime, ServerPlayer player, int tick) {
		if (player.isCreative() || player.isSpectator() || player.isDeadOrDying()) {
			// his items are not what he used up; a dead player's are on the ground
			forget();
			return;
		}
		boolean changed = slotsChanged(player) || counts == null;
		Object2IntOpenCustomHashMap<ItemStack> now = changed ? count(player) : counts;
		Object2IntOpenCustomHashMap<ItemStack> before = counts;
		int craftLevels = 0;
		if (!touched.isEmpty() || watched != null || !crafts.isEmpty()) {
			// what moved between him and a container, or what a use took from his hand, is not an item he used up
			Object2IntOpenCustomHashMap<ItemStack> matched = before != null && changed
					? new Object2IntOpenCustomHashMap<>(before, ItemStackLinkedSet.TYPE_AND_TAG) : null;
			craftLevels = places(runtime, player, matched, now);
			if (matched != null) {
				before = matched;
			}
		}
		crafts.clear();
		enchanting = null;
		lastMenu = player.containerMenu;
		if (lastMenu != openedContainerMenu) {
			openedContainerMenu = null;
			openedContainer = null;
		}
		if (lastMenu != stationMenu) {
			stationMenu = null;
			stationPlace = null;
		}
		if (changed) {
			if (before != null) {
				itemsUsed(runtime, player, before, now);
			}
			counts = now;
		}
		wear(runtime, player);
		// the levels a station's use took are that use's own cost
		if (level >= 0 && player.experienceLevel < level - craftLevels) {
			CompoundTag payload = new CompoundTag();
			payload.putInt("Levels", level - craftLevels - player.experienceLevel);
			runtime.record(player, new FateNode(FateKinds.EXPERIENCE_SPENT, player.getUUID(), 0, payload, FateCause.NONE, null), false);
		}
		level = player.experienceLevel;
		if (tick % MOD_DATA_TICKS == 0) {
			modData(runtime, player);
		}
		usedUp = null;
		tossed.clear();
		broke.values().removeIf(until -> until < tick);
	}

	private void forget() {
		counts = null;
		worn.clear();
		level = -1;
		usedUp = null;
		tossed.clear();
		touched.clear();
		watched = null;
		watchedMenu = null;
		openedContainerMenu = null;
		openedContainer = null;
		crafts.clear();
		enchanting = null;
		stationMenu = null;
		stationPlace = null;
		stationInput = ItemStack.EMPTY;
		stationResult = ItemStack.EMPTY;
	}

	/**
	 * A node came due on him: he is as it left him, and what it changed (items, wear, levels, mod data, a container he
	 * has open) is not his own change for the next look.
	 */
	void rebase(ServerPlayer player, @Nullable CompoundTag attachmentsBefore) {
		if (counts != null) {
			slotsChanged(player);
			counts = count(player);
		}
		for (EquipmentSlot slot : ROLES) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isEmpty() || !stack.isDamageableItem()) {
				worn.remove(slot);
			}
			else {
				worn.put(slot, new Worn(stack.getItem(), stack.getDamageValue()));
			}
		}
		if (level >= 0) {
			level = player.experienceLevel;
		}
		if (attachmentsSeen) {
			rebaseAttachments(attachmentsBefore, attachmentSnapshot(player));
		}
		if (watched != null) {
			watched.again(player.server);
		}
	}

	@Nullable
	CompoundTag attachmentSnapshot(ServerPlayer player) {
		return attachmentsSeen ? player.serializeAttachments(player.registryAccess()) : null;
	}

	private void rebaseAttachments(@Nullable CompoundTag before, @Nullable CompoundTag after) {
		if (Objects.equals(before, after)) {
			return;
		}
		Set<String> ids = new LinkedHashSet<>();
		if (before != null) {
			ids.addAll(before.getAllKeys());
		}
		if (after != null) {
			ids.addAll(after.getAllKeys());
		}
		if (attachments == null) {
			attachments = new CompoundTag();
		}
		for (String id : ids) {
			Tag old = before != null ? before.get(id) : null;
			Tag current = after != null ? after.get(id) : null;
			if (Objects.equals(old, current)) {
				continue;
			}
			Set<String> removed = new LinkedHashSet<>();
			CompoundTag delta = new CompoundTag();
			ModDataDiff.write(ModDataDiff.changed(old, current, removed), removed, delta);
			Tag patched = ModDataDiff.patch(attachments.get(id), delta.getCompound("Set"),
					delta.getList("Removed", Tag.TAG_STRING));
			if (patched == null) {
				attachments.remove(id);
			}
			else {
				attachments.put(id, patched);
			}
		}
	}

	// ---- blocks he used

	@Nullable
	Runnable beforeContainerClick(FateRuntime runtime, ServerPlayer player, AbstractContainerMenu menu) {
		if (menu == stationMenu && menu instanceof AnvilMenu) {
			stationResult = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem().copy();
		}
		BlockUses.Place place = menu == openedContainerMenu ? openedContainer : menu == watchedMenu ? watched : null;
		BlockUses.Place snapshot = place != null ? place.beforeContainerClick(player.serverLevel()) : null;
		if (snapshot == null) {
			return null;
		}
		var before = count(player);
		return () -> recordContainerClick(runtime, player, snapshot, before);
	}

	private void recordContainerClick(FateRuntime runtime, ServerPlayer player, BlockUses.Place snapshot,
			Object2IntOpenCustomHashMap<ItemStack> before) {
		var matched = new Object2IntOpenCustomHashMap<>(before, ItemStackLinkedSet.TYPE_AND_TAG);
		CompoundTag payload = BlockUses.compare(player, snapshot, matched, count(player), false, List.of());
		if (payload == null || !payload.contains("Moves")) {
			return;
		}
		runtime.recordAt(player, new FateNode(FateKinds.BLOCK_USE, player.getUUID(), 0, payload, FateCause.NONE, null),
				snapshot.dimension, snapshot.pos);
		if (counts != null) {
			// The same transfer must not appear again as an inventory loss when the menu closes this tick.
			for (Object2IntMap.Entry<ItemStack> entry : matched.object2IntEntrySet()) {
				ItemStack item = entry.getKey();
				int change = entry.getIntValue() - before.getInt(item);
				if (change != 0) {
					counts.addTo(item, change);
				}
			}
		}
	}

	// Each place he clicked in this tick, and the one whose screen was open, against how it stood. A screen opened in a
	// tick with a click belongs to that place, which stays watched while the screen is open; a station's use made in a
	// screen belongs to that screen's place.
	// Returns the levels of the stations' uses it recorded.
	private int places(FateRuntime runtime, ServerPlayer player, @Nullable Object2IntOpenCustomHashMap<ItemStack> before,
			Object2IntOpenCustomHashMap<ItemStack> now) {
		AbstractContainerMenu menu = player.containerMenu;
		boolean open = menu != player.inventoryMenu;
		BlockUses.Place keep = null;
		if (open && menu == watchedMenu) {
			keep = watched;
		}
		else if (open && menu == openedContainerMenu) {
			keep = openedContainer;
		}
		else if (open && menu != lastMenu && !touched.isEmpty()) {
			keep = touched.get(touched.size() - 1);
		}
		List<BlockUses.Place> places = new ArrayList<>(touched);
		if (watched != null && places.stream().noneMatch(watched::same)) {
			places.add(watched);
		}
		int craftLevels = 0;
		for (BlockUses.Place place : places) {
			List<CompoundTag> made = new ArrayList<>(0);
			int levels = 0;
			for (Craft craft : crafts) {
				if (craft.place().same(place)) {
					made.add(craft.craft());
					levels += craft.levels();
				}
			}
			CompoundTag payload = BlockUses.compare(player, place, before, now, touched.contains(place), made);
			if (payload != null) {
				runtime.recordAt(player, new FateNode(FateKinds.BLOCK_USE, player.getUUID(), 0, payload, FateCause.NONE, null),
						place.dimension, place.pos);
				craftLevels += levels;
			}
		}
		touched.clear();
		if (keep != null) {
			keep.again(player.server);
		}
		watched = keep;
		watchedMenu = keep != null ? menu : null;
		return craftLevels;
	}

	// ---- items

	/** Whether two stacks are the same item with the same data, wear aside. */
	static boolean sameIgnoringWear(ItemStack stack, ItemStack other) {
		return !stack.isEmpty() && stack.is(other.getItem())
				&& ItemStack.isSameItemSameComponents(unworn(stack), unworn(other));
	}

	static ItemStack unworn(ItemStack stack) {
		if (!stack.has(DataComponents.DAMAGE)) {
			return stack;
		}
		ItemStack copy = stack.copy();
		copy.remove(DataComponents.DAMAGE);
		return copy;
	}

	// His items: the inventory, the stack on his cursor and his 2x2 crafting grid. A stack he carries or leaves in the
	// grid across a tick's end is still his, not used up.
	static int heldSize(ServerPlayer player) {
		return player.getInventory().getContainerSize() + 1 + player.inventoryMenu.getCraftSlots().getContainerSize();
	}

	static ItemStack heldAt(ServerPlayer player, int index) {
		Inventory inventory = player.getInventory();
		int size = inventory.getContainerSize();
		if (index < size) {
			return inventory.getItem(index);
		}
		return index == size ? player.containerMenu.getCarried()
				: player.inventoryMenu.getCraftSlots().getItem(index - size - 1);
	}

	static void setHeldAt(ServerPlayer player, int index, ItemStack stack) {
		Inventory inventory = player.getInventory();
		int size = inventory.getContainerSize();
		if (index < size) {
			inventory.setItem(index, stack);
		}
		else if (index == size) {
			player.containerMenu.setCarried(stack);
		}
		else {
			player.inventoryMenu.getCraftSlots().setItem(index - size - 1, stack);
		}
	}

	private boolean slotsChanged(ServerPlayer player) {
		int size = heldSize(player);
		if (slotStacks.length != size) {
			slotStacks = new ItemStack[size];
			slotCounts = new int[size];
		}
		boolean changed = false;
		for (int index = 0; index < size; index++) {
			ItemStack stack = heldAt(player, index);
			int count = stack.getCount();
			if (slotStacks[index] != stack || slotCounts[index] != count) {
				slotStacks[index] = stack;
				slotCounts[index] = count;
				changed = true;
			}
		}
		return changed;
	}

	private static Object2IntOpenCustomHashMap<ItemStack> count(ServerPlayer player) {
		Object2IntOpenCustomHashMap<ItemStack> counts = new Object2IntOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);
		for (int index = 0, size = heldSize(player); index < size; index++) {
			ItemStack stack = heldAt(player, index);
			if (!stack.isEmpty()) {
				counts.addTo(unworn(stack).copyWithCount(1), stack.getCount());
			}
		}
		return counts;
	}

	private void itemsUsed(FateRuntime runtime, ServerPlayer player, Object2IntOpenCustomHashMap<ItemStack> before,
			Object2IntOpenCustomHashMap<ItemStack> now) {
		// with a container open his items go into it and come out of it: that is the world's side, which was rewound
		if (player.containerMenu != player.inventoryMenu) {
			return;
		}
		boolean gained = false;
		for (Object2IntMap.Entry<ItemStack> entry : now.object2IntEntrySet()) {
			if (entry.getIntValue() > before.getInt(entry.getKey())) {
				gained = true;
				break;
			}
		}
		for (Object2IntMap.Entry<ItemStack> entry : before.object2IntEntrySet()) {
			ItemStack item = entry.getKey();
			int lost = entry.getIntValue() - now.getInt(item);
			if (lost <= 0) {
				continue;
			}
			boolean dropped = tossed.contains(item.getItem());
			boolean consumed = usedUp == item.getItem();
			// something else came in at the same moment: a trade in his own grid, unless the game said he used it up
			if (gained && !dropped && !consumed) {
				continue;
			}
			CompoundTag payload = new CompoundTag();
			payload.put("Item", item.save(player.registryAccess()));
			payload.putInt("Count", lost);
			// eaten or drunk only when the game finished his use of it; a carrot planted or an apple given is not
			payload.putString("How", dropped ? "dropped" : consumed ? "consumed" : "used");
			runtime.record(player, new FateNode(FateKinds.ITEMS_USED, player.getUUID(), 0, payload, FateCause.NONE, null), false);
		}
	}

	// the wear of what he holds and wears, as long as the same kind of item stays in that place
	private void wear(FateRuntime runtime, ServerPlayer player) {
		for (EquipmentSlot slot : ROLES) {
			ItemStack stack = player.getItemBySlot(slot);
			Worn before = worn.get(slot);
			if (stack.isEmpty() || !stack.isDamageableItem()) {
				if (before != null) {
					worn.remove(slot);
				}
				continue;
			}
			int damage = stack.getDamageValue();
			if (before != null && before.item() == stack.getItem() && damage > before.damage()) {
				CompoundTag payload = new CompoundTag();
				payload.putString("Role", slot.getName());
				payload.putString("Item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
				payload.putInt("Damage", damage - before.damage());
				runtime.record(player, new FateNode(FateKinds.DURABILITY, player.getUUID(), 0, payload, FateCause.NONE, null), false);
			}
			if (before == null || before.item() != stack.getItem() || before.damage() != damage) {
				worn.put(slot, new Worn(stack.getItem(), damage));
			}
		}
	}

	// ---- other mods' data on him

	private void modData(FateRuntime runtime, ServerPlayer player) {
		CompoundTag now = AttachmentHistory.sample(player, player.registryAccess(), FateRuntime::excludesPlayerModData);
		CompoundTag before = attachments;
		attachments = now;
		if (!attachmentsSeen) {
			attachmentsSeen = true;
			return;
		}
		Set<String> ids = new LinkedHashSet<>();
		if (before != null) {
			ids.addAll(before.getAllKeys());
		}
		if (now != null) {
			ids.addAll(now.getAllKeys());
		}
		Set<String> changedPaths = new LinkedHashSet<>();
		for (String id : ids) {
			if (FateRuntime.excludesPlayerModData(id) || (!FateRuntime.patchesModData(id) && !hasHandler(id))) {
				continue;
			}
			Tag old = before != null ? before.get(id) : null;
			Tag current = now != null ? now.get(id) : null;
			Set<String> removed = new LinkedHashSet<>();
			Map<String, Tag> set = old == null && current == null ? Map.of() : ModDataDiff.changed(old, current, removed);
			if (set.isEmpty() && removed.isEmpty()) {
				continue;
			}
			Map<String, Tag> kept = new LinkedHashMap<>();
			Set<String> keptRemoved = new LinkedHashSet<>();
			set.forEach((path, value) -> {
				if (!continuous(runtime, player, id, path, changedPaths)) {
					kept.put(path, value);
				}
			});
			for (String path : removed) {
				if (!continuous(runtime, player, id, path, changedPaths)) {
					keptRemoved.add(path);
				}
			}
			if (kept.isEmpty() && keptRemoved.isEmpty()) {
				continue;
			}
			CompoundTag payload = new CompoundTag();
			payload.putString("Attachment", id);
			ModDataDiff.write(kept, keptRemoved, payload);
			if (payload.sizeInBytes() <= MAX_MOD_DATA_BYTES) {
				runtime.record(player, new FateNode(FateKinds.MOD_DATA, player.getUUID(), 0, payload, FateCause.NONE, null), false);
			}
		}
		// every path known so far gets its bit for this look
		pathChanges.replaceAll((key, bits) -> (bits << 1) | (changedPaths.contains(key) ? 1L : 0L));
	}

	private static boolean hasHandler(String id) {
		var key = net.minecraft.resources.ResourceLocation.tryParse(id);
		return key != null && FateRuntime.ATTACHMENT_HANDLERS.containsKey(key);
	}

	// a value that changes in more than half of the last looks is his own process running, not something that befell him
	private boolean continuous(FateRuntime runtime, ServerPlayer player, String attachment, String path, Set<String> changedPaths) {
		String key = attachment + '|' + ModDataDiff.encode(path);
		changedPaths.add(key);
		long bits = pathChanges.getOrDefault(key, 0L);
		pathChanges.putIfAbsent(key, 0L);
		int recent = Long.bitCount(bits & ((1L << (CONTINUOUS_LOOKS - 1)) - 1L)) + 1;
		if (recent * 2 > CONTINUOUS_LOOKS) {
			for (LedgerRecordingImpl open : runtime.recordings) {
				open.continuous(player.getUUID(), attachment, path);
			}
			return true;
		}
		return false;
	}
}
