package rotp.core.subsystems.fate;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenCustomHashMap;

import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;

/**
 * What a ledger learns about a player by looking at him at the tick's end instead of hearing of each cause: the items
 * he used up, the wear of what he holds and wears, the levels he spent, and the changes of other mods' data on him.
 * Each look compares with the one before. Nothing is recorded for what he gained: that came from the world, which was
 * rewound and still holds it.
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

	private record Worn(Item item, int damage) {}

	void look(FateRuntime runtime, ServerPlayer player, int tick) {
		if (player.isCreative() || player.isSpectator() || player.isDeadOrDying()) {
			// his items are not what he used up; a dead player's are on the ground
			forget();
			return;
		}
		Inventory inventory = player.getInventory();
		if (slotsChanged(inventory) || counts == null) {
			boolean first = counts == null;
			Object2IntOpenCustomHashMap<ItemStack> now = count(inventory);
			if (!first) {
				itemsUsed(runtime, player, counts, now);
			}
			counts = now;
		}
		wear(runtime, player);
		if (level >= 0 && player.experienceLevel < level) {
			CompoundTag payload = new CompoundTag();
			payload.putInt("Levels", level - player.experienceLevel);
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
	}

	// ---- items

	/** Whether two stacks are the same item with the same data, wear aside. */
	static boolean sameIgnoringWear(ItemStack stack, ItemStack other) {
		return !stack.isEmpty() && stack.is(other.getItem())
				&& ItemStack.isSameItemSameComponents(unworn(stack), unworn(other));
	}

	private static ItemStack unworn(ItemStack stack) {
		if (!stack.has(DataComponents.DAMAGE)) {
			return stack;
		}
		ItemStack copy = stack.copy();
		copy.remove(DataComponents.DAMAGE);
		return copy;
	}

	private boolean slotsChanged(Inventory inventory) {
		int size = inventory.getContainerSize();
		if (slotStacks.length != size) {
			slotStacks = new ItemStack[size];
			slotCounts = new int[size];
		}
		boolean changed = false;
		for (int index = 0; index < size; index++) {
			ItemStack stack = inventory.getItem(index);
			int count = stack.getCount();
			if (slotStacks[index] != stack || slotCounts[index] != count) {
				slotStacks[index] = stack;
				slotCounts[index] = count;
				changed = true;
			}
		}
		return changed;
	}

	private static Object2IntOpenCustomHashMap<ItemStack> count(Inventory inventory) {
		Object2IntOpenCustomHashMap<ItemStack> counts = new Object2IntOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);
		for (int index = 0; index < inventory.getContainerSize(); index++) {
			ItemStack stack = inventory.getItem(index);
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
			payload.putString("How", dropped ? "dropped" : "consumed");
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
		CompoundTag now = player.serializeAttachments(player.registryAccess());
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
			if (!FateRuntime.patchesModData(id) && !hasHandler(id)) {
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
