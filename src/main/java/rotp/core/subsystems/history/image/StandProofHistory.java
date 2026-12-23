package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.api.stand.StandProofItems;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.OutsideContents;

public final class StandProofHistory {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** In this order: what finds no room in the Ender chest any more goes to the bag. */
	static final List<String> SLOTTED = List.of("EnderItems", "Inventory", "Items");
	static final List<String> EQUIPMENT = List.of("HandItems", "ArmorItems");
	static final List<String> SINGLE = List.of("Item", "RecordItem", "item", "body_armor_item", "SaddleItem", "Book",
			"ArmorItem", "DecorItem");
	/** Where an entity that is an item keeps it. */
	private static final List<String> LOOSE_ITEM = List.of("Item", "item");
	static final String BACKPACK = "jojo_ripples:creature_backpack";
	/**
	 * Entity types of other mods that are nothing but an item out of everybody's hands, as an item entity is, with its stack
	 * saved under "Item". Projectiles need no entry.
	 */
	private static final TagKey<EntityType<?>> LOOSE_ITEMS = TagKey.create(Registries.ENTITY_TYPE,
			JojoMod.resLoc("history_loose_items"));

	private StandProofHistory() {}

	public static boolean keepsStack(ItemStack stack) {
		if (StandProofItems.isProtected(stack)) {
			return true;
		}
		var container = stack.get(DataComponents.CONTAINER);
		var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		return container != null && container.nonEmptyStream().anyMatch(StandProofHistory::keepsStack)
				|| bundle != null && bundle.itemCopyStream().anyMatch(StandProofHistory::keepsStack);
	}

	/**
	 * Whether the entity is an item proof against Stands itself, lying or flying: no rewind touches it. Whatever only
	 * carries one goes back like anything else.
	 */
	public static boolean isItself(@Nullable Entity entity) {
		if (entity instanceof ItemEntity item) {
			return StandProofItems.isProtected(item.getItem());
		}
		CompoundTag saved = entity != null && (entity instanceof Projectile || entity.getType().is(LOOSE_ITEMS))
				? EntityCopies.take(entity, true) : null;
		return saved != null && wasItself(saved, entity.registryAccess());
	}

	/** {@link #isItself} for the saved data of an entity. */
	public static boolean wasItself(CompoundTag saved, HolderLookup.Provider registries) {
		return isLooseItem(saved) && LOOSE_ITEM.stream().anyMatch(field -> saved.contains(field, Tag.TAG_COMPOUND)
				&& StandProofItems.isProtected(ItemStack.parseOptional(registries, saved.getCompound(field))));
	}

	private static boolean isLooseItem(CompoundTag saved) {
		// every projectile saves whether it has left its shooter
		return saved.contains("HasBeenShot") || EntityType.byString(saved.getString("id"))
				.filter(type -> type == EntityType.ITEM || type.is(LOOSE_ITEMS)).isPresent();
	}

	/** Whether an entity that was nothing but an item, lying or flying, has that no more in this data. */
	public static boolean hasLostItself(CompoundTag saved) {
		return isLooseItem(saved) && LOOSE_ITEM.stream().noneMatch(field -> saved.contains(field, Tag.TAG_COMPOUND));
	}

	/**
	 * The items proof against Stands in the saved data of a carrier, each for itself and none in its box: what stays when
	 * the carrier goes.
	 */
	public static List<ItemStack> looseStacks(CompoundTag saved, HolderLookup.Provider registries) {
		List<ItemStack> items = new ArrayList<>();
		protectedStacks(saved, registries).forEach(stack -> items.addAll(looseStacks(stack)));
		return items;
	}

	/** The same of one stack: itself if it is such an item, else those in the box or bundle that it is. */
	public static List<ItemStack> looseStacks(ItemStack stack) {
		List<ItemStack> items = new ArrayList<>();
		if (StandProofItems.isProtected(stack)) {
			items.add(stack.copy());
		}
		else if (keepsStack(stack)) {
			var container = stack.get(DataComponents.CONTAINER);
			var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
			List<ItemStack> inside = Stream.concat(container != null ? container.nonEmptyStream() : Stream.empty(),
					bundle != null ? bundle.itemCopyStream() : Stream.empty()).toList();
			// boxes in one stack all hold the same
			for (int box = 0; box < stack.getCount(); box++) {
				inside.forEach(inner -> items.addAll(looseStacks(inner)));
			}
		}
		return items;
	}

	/** The stack without the items proof against Stands: empty if it is one, a box or bundle without those in it. */
	public static ItemStack withoutProof(ItemStack stack, HolderLookup.Provider registries) {
		if (!keepsStack(stack)) {
			return stack;
		}
		ProofPlaces places = new ProofPlaces(registries, false);
		return StandProofItems.isProtected(stack) ? ItemStack.EMPTY
				: places.parse(places.emptied(places.save(stack))).copyWithCount(stack.getCount());
	}

	public static boolean keepDrop(Entity entity) {
		return entity instanceof ItemEntity item && keepsStack(item.getItem());
	}

	public static boolean hasProtectedContents(Entity entity) {
		if (entity instanceof ItemEntity) {
			return keepDrop(entity);
		}
		CompoundTag saved = EntityImages.save(entity);
		return saved != null && hasProtectedContents(saved, entity.registryAccess());
	}

	public static boolean hasProtectedContents(CompoundTag saved, HolderLookup.Provider registries) {
		return !protectedStacks(saved, registries).isEmpty();
	}

	public static boolean wasProtectedDrop(CompoundTag saved, HolderLookup.Provider registries) {
		return saved.getString("id").equals("minecraft:item")
				&& keepsStack(ItemStack.parseOptional(registries, saved.getCompound("Item")));
	}

	/** The stacks in the places this class knows, boxes too, without the items proof against Stands. */
	public static List<ItemStack> unprotectedStacks(CompoundTag saved, HolderLookup.Provider registries) {
		List<ItemStack> items = new ArrayList<>();
		visitStacks(saved, tag -> {
			ItemStack stack = withoutProof(ItemStack.parseOptional(registries, tag), registries);
			if (!stack.isEmpty()) {
				items.add(stack);
			}
		});
		return items;
	}

	public static List<ItemStack> protectedStacks(CompoundTag current, HolderLookup.Provider registries) {
		List<ItemStack> items = placedStacks(current, registries);
		items.addAll(withoutPlace(current, registries));
		return items;
	}

	/** {@link #protectedStacks} in the places this class knows. */
	private static List<ItemStack> placedStacks(CompoundTag current, HolderLookup.Provider registries) {
		List<ItemStack> items = new ArrayList<>();
		visitStacks(current, tag -> {
			ItemStack stack = ItemStack.parseOptional(registries, tag);
			if (keepsStack(stack)) {
				items.add(stack);
			}
		});
		if (current.getBoolean("ChestedHorse") && StandProofItems.isProtected(new ItemStack(Items.CHEST))) {
			items.add(new ItemStack(Items.CHEST));
		}
		return items;
	}

	/**
	 * The items proof against Stands that another mod's block or creature holds in a form of its own, none in its box.
	 * {@link #turnBack} and {@link #restoreSlots} cannot give every one of them its place in an image: whoever replaces the
	 * carrier hands on what the new one does not hold, or lays it down if that one is of another kind.
	 */
	public static List<ItemStack> withoutPlace(CompoundTag current, HolderLookup.Provider registries) {
		if (!OwnFormStacks.isIn(current)) {
			return new ArrayList<>();
		}
		List<ItemStack> stacks = OwnFormStacks.in(current, registries);
		if (current.contains(BlockCopies.PARTS, Tag.TAG_COMPOUND)) {
			List<ItemStack> known = new ArrayList<>(stacks);
			visitStacks(current, tag -> known.addAll(looseStacks(ItemStack.parseOptional(registries, tag))));
			stacks.addAll(OutsideContents.protectedItems(current.getCompound(BlockCopies.PARTS), registries, known));
		}
		return stacks;
	}

	/** Whether an entry of saved data is no matter of a form of its own: its slots are known here. */
	static boolean knowsPlace(String key, Tag value) {
		if (SINGLE.contains(key) && value instanceof CompoundTag stack) {
			return isStackOrEmpty(stack);
		}
		if ((SLOTTED.contains(key) || EQUIPMENT.contains(key)) && value instanceof ListTag list) {
			return list.stream().allMatch(StandProofHistory::isStackOrEmpty);
		}
		return key.equals(AttachmentHolder.ATTACHMENTS_NBT_KEY) || key.equals(BlockCopies.PARTS);
	}

	static boolean knowsAttachment(String id, Tag value) {
		return id.equals(BACKPACK);
	}

	// under the same names another mod may keep its stacks in boxes of its own
	private static boolean isStackOrEmpty(Tag tag) {
		return tag instanceof CompoundTag stack && (stack.isEmpty() || stack.contains("id", Tag.TAG_STRING));
	}

	/** Visits the stacks in the places that this class knows; none of a being that only shows an item. */
	public static void visitStacks(CompoundTag saved, Consumer<CompoundTag> visit) {
		if (ShownItems.isPicture(saved)) {
			return;
		}
		Consumer<Tag> place = tag -> {
			if (tag instanceof CompoundTag stack && stack.contains("id", Tag.TAG_STRING)) {
				visit.accept(stack);
			}
		};
		for (String field : SINGLE) {
			place.accept(saved.getCompound(field));
		}
		for (String field : SLOTTED) {
			saved.getList(field, Tag.TAG_COMPOUND).forEach(place);
		}
		for (String field : EQUIPMENT) {
			saved.getList(field, Tag.TAG_COMPOUND).forEach(place);
		}
		saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound(BACKPACK)
				.getList("Items", Tag.TAG_COMPOUND).forEach(place);
	}

	/** Visits whatever else is attached to a creature or thing and may hold stacks. */
	public static void visitAttached(CompoundTag saved, Consumer<Tag> visit) {
		CompoundTag attachments = saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
		ShownItems.heldIn(attachments).stream().filter(id -> !id.equals(BACKPACK))
				.forEach(id -> visit.accept(attachments.get(id)));
	}

	/**
	 * Turns the saved data of a carrier back to the mark, the rule of every rewind. Only an item proof against Stands is
	 * exempt: it stays in the place where the carrier has it now, in its box or bundle if that lay in the same inventory at
	 * the mark, else without it. What the image has in such a place moves to where the item lay then, or to a free one.
	 *
	 * <p>If another kind of block or creature is the carrier now, it goes, and the items come out of it. Those that another
	 * mod holds in a form of its own are never among them, see {@link #withoutPlace}.</p>
	 *
	 * @param image   the data at the mark; becomes the data to write
	 * @param current the data now, of the image's kind if it names none; empty for a carrier that has to be made
	 * @param over    gets every stack that has no place in the carrier any more. Once nothing takes the rewind back, the
	 *                caller gives them to the player or lays them down where the carrier is
	 */
	public static void turnBack(CompoundTag image, CompoundTag current, HolderLookup.Provider registries,
			List<ItemStack> over) {
		CompoundTag now = current;
		if (image.contains("id") && current.contains("id") && !image.getString("id").equals(current.getString("id"))) {
			placedStacks(current, registries).forEach(stack -> over.addAll(looseStacks(stack)));
			now = new CompoundTag();
		}
		List<ItemStack> left = new ArrayList<>();
		new ProofCarrier(image, now, registries, false, left).merge();
		if (OwnFormStacks.isIn(image)) {
			OwnFormStacks.merge(image, now, registries, false);
		}
		if (image.contains(BlockCopies.PARTS, Tag.TAG_COMPOUND)) {
			// what was seen from outside is put in at the end, and says itself what of it finds no room
			List<ItemStack> ordinary = left.stream().filter(stack -> !StandProofItems.isProtected(stack)).toList();
			left.removeAll(ordinary);
			left.addAll(OutsideContents.unseen(image.getCompound(BlockCopies.PARTS), ordinary, registries));
		}
		over.addAll(left);
	}

	/**
	 * {@link #turnBack(CompoundTag, CompoundTag, HolderLookup.Provider, List)} for places that are no saved data.
	 *
	 * @param image   what each slot held at the mark; becomes what it has to hold
	 * @param current what each slot holds now; is only read
	 * @param slots   those that can be filled
	 * @param over    gets every stack that finds no slot
	 */
	public static void turnBack(SortedMap<Integer, ItemStack> image, SortedMap<Integer, ItemStack> current, IntStream slots,
			HolderLookup.Provider registries, List<ItemStack> over) {
		if (Stream.concat(image.values().stream(), current.values().stream()).noneMatch(StandProofHistory::keepsStack)) {
			return;
		}
		ProofPlaces places = new ProofPlaces(registries, false);
		SortedMap<Integer, ItemStack> now = new TreeMap<>(current);
		// all else goes, and another mod's stack may be one that cannot be saved
		now.values().removeIf(stack -> !StandProofItems.isProtected(stack) && !stack.has(DataComponents.CONTAINER)
				&& !stack.has(DataComponents.BUNDLE_CONTENTS));
		SortedMap<Integer, CompoundTag> stacks = places.save(image);
		List<CompoundTag> homeless = new ArrayList<>();
		places.merge(stacks, places.save(now), slots, homeless);
		image.clear();
		stacks.forEach((slot, stack) -> image.put(slot, places.parse(stack)));
		homeless.forEach(stack -> over.add(places.parse(stack)));
	}

	/**
	 * Gives an image the items proof against Stands that its carrier has now, for who does not turn time back. Unlike with
	 * {@link #turnBack} a box or bundle with such an item in it counts as one itself, and stays as it is now.
	 *
	 * @param over gets every stack of the image that has no place in the carrier any more
	 */
	public static void restoreSlots(CompoundTag image, CompoundTag current, HolderLookup.Provider registries,
			List<ItemStack> over) {
		new ProofCarrier(image, current, registries, true, over).merge();
		if (OwnFormStacks.isIn(image)) {
			OwnFormStacks.merge(image, current, registries, true);
		}
	}

	/** {@link #restoreSlots(CompoundTag, CompoundTag, HolderLookup.Provider, List)}; what has no place is gone. */
	public static void restoreSlots(CompoundTag image, CompoundTag current, HolderLookup.Provider registries) {
		List<ItemStack> over = new ArrayList<>();
		restoreSlots(image, current, registries, over);
		over.forEach(stack -> LOGGER.warn("No free slot for {}, where an item proof against Stands lies now: it is gone", stack));
	}

	/** Whether this is one and the same box, which got a protected stack into it after the mark. */
	static boolean isNowProtected(CompoundTag then, CompoundTag now, HolderLookup.Provider registries) {
		return sameItem(then, now) && !StandProofItems.isProtected(ItemStack.parseOptional(registries, now));
	}

	private static boolean sameItem(CompoundTag one, CompoundTag other) {
		return one.getString("id").equals(other.getString("id"));
	}
}
