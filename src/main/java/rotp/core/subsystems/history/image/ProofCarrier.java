package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.api.stand.StandProofItems;

/**
 * The saved data of a creature, player or block on its way back to the mark: every inventory the game gives it, and the
 * settings of it that decide what becomes of a proof stack in there.
 */
final class ProofCarrier {
	private static final String ITEMS = "Items";
	private static final String ITEM = "item";
	private static final String SLOT = "Slot";
	private static final String SLOTS = "Slots";
	private static final String CHESTED = "ChestedHorse";
	private static final String STRENGTH = "Strength";
	private static final String LOOT_TABLE = "LootTable";
	private static final String PERSISTENT = "PersistenceRequired";
	private static final String BODY_ARMOR = "body_armor_item";
	private static final String BODY_ARMOR_CHANCE = "body_armor_drop_chance";
	/** The number of the off hand in a player's saved inventory. */
	private static final int SAVED_OFF_HAND = 150;

	private final CompoundTag image;
	private CompoundTag current;
	private final HolderLookup.Provider registries;
	private final boolean boxesStay;
	private final ProofPlaces places;
	private final List<ItemStack> over;

	/**
	 * @param image     becomes the result
	 * @param current   is only read
	 * @param boxesStay whether a box with a proof stack in it stays as a whole, and its carrier keeps the room for it
	 * @param over      gets what has no place in the carrier any more
	 */
	ProofCarrier(CompoundTag image, CompoundTag current, HolderLookup.Provider registries, boolean boxesStay,
			List<ItemStack> over) {
		this.image = image;
		this.current = current;
		this.registries = registries;
		this.boxesStay = boxesStay;
		this.places = new ProofPlaces(registries, boxesStay);
		this.over = over;
	}

	void merge() {
		boolean proofChest = (image.contains(CHESTED) || current.contains(CHESTED))
				&& StandProofItems.isProtected(new ItemStack(Items.CHEST));
		boolean losesChest = proofChest && image.getBoolean(CHESTED) && !current.getBoolean(CHESTED);
		if (proofChest) {
			image.putBoolean(CHESTED, current.getBoolean(CHESTED));
		}
		if (boxesStay) {
			keepRoom();
		}
		else if (image.contains(LOOT_TABLE) || image.contains(CHESTED) && !image.getBoolean(CHESTED)) {
			comeOut();
		}
		StandProofHistory.SINGLE.stream().filter(this::isOfTheGame).forEach(this::mergeSingle);
		StandProofHistory.EQUIPMENT.stream().filter(this::isOfTheGame).forEach(this::mergeEquipment);
		List<CompoundTag> homeless = new ArrayList<>();
		StandProofHistory.SLOTTED.stream().filter(this::isOfTheGame)
				.forEach(field -> mergeSlots(image, current, field, homeless));
		letGo(homeless);
		mergeBackpack();
		if (losesChest) {
			letGo(stacksOf(image.getList(ITEMS, Tag.TAG_COMPOUND)));
			image.remove(ITEMS);
		}
		// what it has picked up is for keeps: without this it would vanish with it when nobody is near
		if (current.getBoolean(PERSISTENT) && image.contains(PERSISTENT) && !image.getBoolean(PERSISTENT)
				&& StandProofHistory.hasProtectedContents(image, registries)) {
			image.putBoolean(PERSISTENT, true);
		}
	}

	/** Whether there is such an entry, and no other mod keeps something of its own under the name ({@link OwnFormStacks}). */
	private boolean isOfTheGame(String field) {
		return (image.contains(field) || current.contains(field)) && Stream.of(image, current)
				.allMatch(saved -> !saved.contains(field) || StandProofHistory.knowsPlace(field, saved.get(field)));
	}

	/** The image gets what the game needs to read the places of now. */
	private void keepRoom() {
		if (!StandProofHistory.hasProtectedContents(current, registries)) {
			return;
		}
		if (!current.contains(LOOT_TABLE)) {
			image.remove(LOOT_TABLE);
			image.remove("LootTableSeed");
		}
		if (current.getBoolean(CHESTED)) {
			image.putBoolean(CHESTED, true);
			// a llama's strength is the number of its places
			if (current.contains(STRENGTH)) {
				image.putInt(STRENGTH, Math.max(current.getInt(STRENGTH), image.getInt(STRENGTH)));
			}
		}
	}

	/**
	 * At the mark the carrier had no contents the game would read: its loot was not rolled yet, or a donkey had no chest.
	 * What is proof in there now comes out.
	 */
	private void comeOut() {
		current = current.copy();
		List<CompoundTag> inside = new ArrayList<>(stacksOf(current.getList(ITEMS, Tag.TAG_COMPOUND)));
		inside.add(current.getCompound(ITEM));
		inside.forEach(stack -> letGo(places.proofIn(stack)));
		current.remove(ITEMS);
		current.remove(ITEM);
	}

	private static List<CompoundTag> stacksOf(ListTag list) {
		return list.stream().map(CompoundTag.class::cast).toList();
	}

	private void letGo(List<CompoundTag> homeless) {
		homeless.stream().map(places::parse).filter(stack -> !stack.isEmpty()).forEach(over::add);
	}

	private void mergeSingle(String field) {
		SortedMap<Integer, CompoundTag> stacks = one(image.getCompound(field));
		SortedMap<Integer, CompoundTag> now = one(current.getCompound(field).copy());
		List<CompoundTag> homeless = new ArrayList<>();
		if (!places.merge(stacks, now, IntStream.of(0), homeless)) {
			return;
		}
		letGo(homeless);
		if (stacks.isEmpty()) {
			image.remove(field);
			return;
		}
		image.put(field, stacks.get(0));
		if (field.equals(BODY_ARMOR) && places.holdsProof(stacks.get(0)) && current.contains(BODY_ARMOR_CHANCE)) {
			image.putFloat(BODY_ARMOR_CHANCE, current.getFloat(BODY_ARMOR_CHANCE));
		}
	}

	private static SortedMap<Integer, CompoundTag> one(CompoundTag stack) {
		SortedMap<Integer, CompoundTag> one = new TreeMap<>();
		if (!stack.isEmpty()) {
			one.put(0, stack);
		}
		return one;
	}

	/** What a creature holds and wears. Each stack takes along how surely the creature drops it. */
	private void mergeEquipment(String field) {
		ListTag prior = image.getList(field, Tag.TAG_COMPOUND);
		ListTag live = current.getList(field, Tag.TAG_COMPOUND).copy();
		String chancesField = field.replace("Items", "DropChances");
		ListTag chances = image.getList(chancesField, Tag.TAG_FLOAT);
		Map<CompoundTag, Tag> chanceOf = new IdentityHashMap<>();
		collectChances(prior, chances, chanceOf);
		collectChances(live, current.getList(chancesField, Tag.TAG_FLOAT), chanceOf);
		List<CompoundTag> homeless = new ArrayList<>();
		ListTag merged = mergeList(image, field, prior, live, homeless);
		if (merged == null) {
			return;
		}
		letGo(homeless);
		image.put(field, merged);
		for (int index = 0; index < Math.min(chances.size(), merged.size()); index++) {
			Tag chance = chanceOf.get(merged.getCompound(index));
			if (chance != null) {
				chances.set(index, chance);
			}
		}
	}

	private void collectChances(ListTag stacks, ListTag chances, Map<CompoundTag, Tag> into) {
		for (int index = 0; index < Math.min(chances.size(), stacks.size()); index++) {
			CompoundTag stack = stacks.getCompound(index);
			if (!stack.isEmpty()) {
				into.put(stack, chances.get(index));
				for (CompoundTag inside : places.proofIn(stack)) {
					into.put(inside, chances.get(index));
				}
			}
		}
	}

	private void mergeBackpack() {
		CompoundTag attachments = image.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
		CompoundTag then = attachments.getCompound(StandProofHistory.BACKPACK).copy();
		CompoundTag now = current.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound(StandProofHistory.BACKPACK);
		then.putInt(SLOTS, Math.max(then.getInt(SLOTS), now.getInt(SLOTS)));
		List<CompoundTag> homeless = new ArrayList<>();
		if (mergeSlots(then, now, ITEMS, homeless)) {
			letGo(homeless);
			attachments.put(StandProofHistory.BACKPACK, then);
			image.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
		}
	}

	private boolean mergeSlots(CompoundTag then, CompoundTag now, String field, List<CompoundTag> homeless) {
		ListTag merged = mergeList(then, field, then.getList(field, Tag.TAG_COMPOUND),
				now.getList(field, Tag.TAG_COMPOUND).copy(), homeless);
		if (merged == null) {
			return false;
		}
		then.put(field, merged);
		return true;
	}

	/** Null if the list stays as it was at the mark. */
	@Nullable
	private ListTag mergeList(CompoundTag carrier, String field, ListTag prior, ListTag live, List<CompoundTag> homeless) {
		List<CompoundTag> all = Stream.concat(stacksOf(prior).stream(), stacksOf(live).stream()).toList();
		boolean numbered = all.stream().allMatch(stack -> stack.contains(SLOT, Tag.TAG_ANY_NUMERIC));
		SortedMap<Integer, CompoundTag> stacks = byPlace(prior, numbered);
		SortedMap<Integer, CompoundTag> now = byPlace(live, numbered);
		int seen = numbered ? all.stream().mapToInt(stack -> slotOf(stack) + 1).max().orElse(0)
				: Math.max(prior.size(), live.size());
		if (!places.merge(stacks, now, placesOf(carrier, field, numbered, seen), homeless)) {
			return null;
		}
		ListTag merged = new ListTag();
		if (numbered) {
			boolean bytes = all.stream().allMatch(stack -> stack.contains(SLOT, Tag.TAG_BYTE));
			stacks.forEach((slot, stack) -> {
				stack.put(SLOT, bytes ? ByteTag.valueOf(slot.byteValue()) : IntTag.valueOf(slot));
				merged.add(stack);
			});
		}
		else if (StandProofHistory.EQUIPMENT.contains(field) || all.stream().anyMatch(CompoundTag::isEmpty)) {
			// empty places count in such a list
			for (int index = 0; index < Math.max(seen, stacks.isEmpty() ? 0 : stacks.lastKey() + 1); index++) {
				merged.add(stacks.getOrDefault(index, new CompoundTag()));
			}
		}
		else {
			merged.addAll(stacks.values());
		}
		return merged;
	}

	private static SortedMap<Integer, CompoundTag> byPlace(ListTag list, boolean numbered) {
		SortedMap<Integer, CompoundTag> stacks = new TreeMap<>();
		for (int index = 0; index < list.size(); index++) {
			CompoundTag stack = list.getCompound(index);
			if (!stack.isEmpty()) {
				stacks.put(numbered ? slotOf(stack) : index, stack);
			}
		}
		return stacks;
	}

	private static int slotOf(CompoundTag stack) {
		return stack.contains(SLOT, Tag.TAG_BYTE) ? stack.getByte(SLOT) & 0xFF : stack.getInt(SLOT);
	}

	/** The places there are for certain: a stack in any other would be gone. */
	private IntStream placesOf(CompoundTag carrier, String field, boolean numbered, int seen) {
		String id = carrier.getString("id");
		return switch (field) {
			case "Inventory" -> numbered && (id.isEmpty() || id.equals("minecraft:player"))
					? IntStream.concat(IntStream.range(0, Inventory.INVENTORY_SIZE), IntStream.of(SAVED_OFF_HAND))
					: IntStream.range(0, Math.max(seen, switch (id) {
						case "minecraft:villager", "minecraft:wandering_trader", "minecraft:piglin" -> 8;
						case "minecraft:pillager" -> 5;
						case "minecraft:allay" -> 1;
						default -> 0;
					}));
			case "EnderItems" -> IntStream.range(0, 27);
			// a helmet is no shoe
			case "ArmorItems" -> IntStream.empty();
			case ITEMS -> {
				int alike = switch (id) {
					case "minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "minecraft:shulker_box",
							"minecraft:chest_minecart", "minecraft:chest_boat" -> 27;
					case "minecraft:donkey", "minecraft:mule" -> 15;
					case "minecraft:llama", "minecraft:trader_llama" -> 3 * carrier.getInt(STRENGTH);
					case "minecraft:dispenser", "minecraft:dropper", "minecraft:crafter" -> 9;
					case "minecraft:hopper", "minecraft:hopper_minecart" -> 5;
					default -> carrier.getInt(SLOTS);
				};
				// ore is no fuel: what any other thing has its places for only itself can say. But who leaves boxes whole
				// lays nothing down
				yield IntStream.range(0, alike > 0 || boxesStay ? Math.max(seen, alike) : 0);
			}
			default -> IntStream.range(0, seen);
		};
	}
}
