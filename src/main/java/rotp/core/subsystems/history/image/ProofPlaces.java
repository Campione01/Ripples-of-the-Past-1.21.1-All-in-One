package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PrimitiveIterator;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.commons.lang3.math.Fraction;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import rotp.core.api.stand.StandProofItems;

/**
 * The places of one inventory on the way back to the mark, in saved form. A stack proof against Stands stays in the place
 * where it lies now; all else is as at the mark, the box or bundle around such a stack included.
 */
final class ProofPlaces {
	private static final String COMPONENTS = "components";
	private static final String COUNT = "count";
	private static final String BOX = savedAs(DataComponents.CONTAINER);
	private static final String BUNDLE = savedAs(DataComponents.BUNDLE_CONTENTS);
	private static final List<String> CONTENTS = List.of(BOX, BUNDLE);

	private final HolderLookup.Provider registries;
	private final boolean boxesStay;

	/** @param boxesStay whether a box or bundle with a proof stack in it counts as one itself and stays as a whole */
	ProofPlaces(HolderLookup.Provider registries, boolean boxesStay) {
		this.registries = registries;
		this.boxesStay = boxesStay;
	}

	private static String savedAs(DataComponentType<?> type) {
		return String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type));
	}

	/**
	 * Makes one of two states of an inventory, by place. What the mark has where a proof stack lies now goes to where that
	 * stack lay then, or to a free place.
	 *
	 * @param stacks   the inventory at the mark; becomes the result
	 * @param now      the inventory now; is used up, and its stacks become part of the result
	 * @param places   the places that can be filled
	 * @param homeless stacks that need a place as well; afterwards all that have found none
	 * @return whether the result is another than the inventory at the mark
	 */
	boolean merge(SortedMap<Integer, CompoundTag> stacks, SortedMap<Integer, CompoundTag> now, IntStream places,
			List<CompoundTag> homeless) {
		boolean proof = Stream.concat(stacks.values().stream(), now.values().stream()).anyMatch(this::holdsProof);
		if (!proof && homeless.isEmpty()) {
			return false;
		}
		SortedMap<Integer, CompoundTag> gone = only(stacks, this::isProof);
		Map<Integer, Integer> cameFrom = new HashMap<>();
		mergeBoxes(stacks, now, gone, cameFrom, homeless);
		now.values().removeIf(stack -> !stays(stack));
		findOrigins(now, gone, cameFrom);

		stacks.keySet().removeAll(gone.keySet());
		SortedMap<Integer, CompoundTag> displaced = new TreeMap<>(stacks);
		displaced.keySet().retainAll(now.keySet());
		stacks.putAll(now);
		displaced.forEach((place, stack) -> {
			Integer to = cameFrom.get(place);
			while (to != null && now.containsKey(to)) {
				to = cameFrom.get(to);
			}
			if (to != null) {
				stacks.put(to, stack);
			}
			else {
				homeless.add(stack);
			}
		});
		PrimitiveIterator.OfInt free = IntStream.concat(gone.keySet().stream().mapToInt(Integer::intValue), places)
				.filter(place -> !stacks.containsKey(place)).iterator();
		boolean placed = false;
		while (!homeless.isEmpty() && free.hasNext()) {
			stacks.put(free.nextInt(), homeless.removeFirst());
			placed = true;
		}
		return proof || placed;
	}

	/**
	 * A box of the mark gets the proof stacks that lie in it now and keeps no other. Those whose box was not here then lie
	 * loose where it is now.
	 */
	private void mergeBoxes(SortedMap<Integer, CompoundTag> stacks, SortedMap<Integer, CompoundTag> now,
			SortedMap<Integer, CompoundTag> gone, Map<Integer, Integer> cameFrom, List<CompoundTag> homeless) {
		Set<String> kinds = Stream.concat(stacks.values().stream(), now.values().stream())
				.filter(stack -> holdsProof(stack) && !isProof(stack)).map(ProofPlaces::idOf).collect(Collectors.toSet());
		Predicate<CompoundTag> ofTheseKinds = stack -> kinds.contains(idOf(stack)) && !isProof(stack);
		SortedMap<Integer, CompoundTag> boxes = only(now, ofTheseKinds);
		SortedMap<Integer, CompoundTag> then = only(stacks, ofTheseKinds);
		Map<Integer, Integer> same = new HashMap<>();
		findOrigins(only(boxes, ProofPlaces::isOne), only(then, ProofPlaces::isOne), same);
		boxes.forEach((place, box) -> {
			if (!holdsProof(box)) {
				return;
			}
			CompoundTag old = same.containsKey(place) ? then.remove(same.get(place)) : null;
			if (stays(box)) {
				if (old != null) {
					cameFrom.put(place, same.get(place));
					gone.put(same.get(place), old);
				}
			}
			else if (old != null) {
				now.remove(place);
				mergeContents(old, box, homeless);
			}
			else {
				List<CompoundTag> loose = proofIn(box);
				now.put(place, loose.removeFirst());
				homeless.addAll(loose);
			}
		});
		then.forEach((place, box) -> {
			// one that has left this inventory stays as a whole wherever it is
			if (boxesStay && holdsProof(box) && !same.containsValue(place)) {
				gone.put(place, box);
			}
			else {
				mergeContents(box, new CompoundTag(), homeless);
			}
		});
	}

	private void mergeContents(CompoundTag box, CompoundTag now, List<CompoundTag> homeless) {
		for (String kind : CONTENTS) {
			SortedMap<Integer, CompoundTag> stacks = contents(box, kind);
			SortedMap<Integer, CompoundTag> present = contents(now, kind);
			int size = Stream.concat(stacks.keySet().stream(), present.keySet().stream()).mapToInt(place -> place + 1).max()
					.orElse(0);
			if (Block.byItem(parse(box).getItem()) instanceof ShulkerBoxBlock) {
				size = Math.max(size, ShulkerBoxBlockEntity.CONTAINER_SIZE);
			}
			List<CompoundTag> left = new ArrayList<>();
			if (merge(stacks, present, IntStream.range(0, kind.equals(BUNDLE) ? Integer.MAX_VALUE : size), left)) {
				if (kind.equals(BUNDLE)) {
					lighten(stacks, left);
				}
				setContents(box, kind, stacks);
				homeless.addAll(left);
			}
		}
	}

	/** Takes out what is too much for a bundle, but nothing with a proof stack in it. */
	private void lighten(SortedMap<Integer, CompoundTag> stacks, List<CompoundTag> left) {
		List<Integer> ordinary = new ArrayList<>(only(stacks, stack -> !holdsProof(stack)).keySet());
		while (!ordinary.isEmpty() && new BundleContents(stacks.values().stream().map(this::parse).toList()).weight()
				.compareTo(Fraction.ONE) > 0) {
			left.add(stacks.remove(ordinary.removeLast()));
		}
	}

	/** The saved stack as it is without the proof stacks in it. */
	CompoundTag emptied(CompoundTag box) {
		CompoundTag empty = box.copy();
		mergeContents(empty, new CompoundTag(), new ArrayList<>());
		return empty;
	}

	/** This stack if it is proof itself, else all such stacks in it. */
	List<CompoundTag> proofIn(CompoundTag stack) {
		List<CompoundTag> found = new ArrayList<>();
		if (isProof(stack)) {
			found.add(stack);
			return found;
		}
		for (String kind : CONTENTS) {
			contents(stack, kind).values().forEach(inner -> found.addAll(proofIn(inner)));
		}
		return found;
	}

	/** Finds for every stack the one it was at the mark, the surest pairs first. Those that have an origin keep it. */
	private void findOrigins(SortedMap<Integer, CompoundTag> now, SortedMap<Integer, CompoundTag> then,
			Map<Integer, Integer> origins) {
		record Pair(int place, int before, int alike) {}
		Map<CompoundTag, Look> looks = new IdentityHashMap<>();
		List<Pair> pairs = new ArrayList<>();
		now.forEach((place, stack) -> then.forEach((before, old) -> {
			if (idOf(stack).equals(idOf(old))) {
				int alike = looks.computeIfAbsent(stack, this::look)
						.alike(looks.computeIfAbsent(old, this::look), place.equals(before));
				pairs.add(new Pair(place, before, alike));
			}
		}));
		pairs.sort(Comparator.comparingInt(Pair::alike).reversed());
		Set<Integer> taken = new HashSet<>(origins.values());
		for (Pair pair : pairs) {
			if (!origins.containsKey(pair.place()) && taken.add(pair.before())) {
				origins.put(pair.place(), pair.before());
			}
		}
	}

	/** What one knows a stack by. */
	private record Look(CompoundTag components, CompoundTag contents, Set<String> proof) {
		int alike(Look other, boolean samePlace) {
			return (components.equals(other.components) ? 8 : 0)
					+ (!contents.isEmpty() && contents.equals(other.contents) ? 4 : 0)
					+ (samePlace ? 2 : 0)
					+ (Collections.disjoint(proof, other.proof) ? 0 : 1);
		}
	}

	private Look look(CompoundTag stack) {
		CompoundTag components = emptied(stack).getCompound(COMPONENTS);
		CompoundTag contents = new CompoundTag();
		for (String kind : CONTENTS) {
			ListTag list = components.getList(kind, Tag.TAG_COMPOUND);
			if (!list.isEmpty()) {
				contents.put(kind, list);
			}
			components.remove(kind);
		}
		return new Look(components, contents, proofIn(stack).stream().map(ProofPlaces::idOf).collect(Collectors.toSet()));
	}

	/** What lies in a box, by slot, or in a bundle, by its order. */
	private static SortedMap<Integer, CompoundTag> contents(CompoundTag box, String kind) {
		SortedMap<Integer, CompoundTag> stacks = new TreeMap<>();
		for (Tag tag : box.getCompound(COMPONENTS).getList(kind, Tag.TAG_COMPOUND)) {
			CompoundTag entry = (CompoundTag) tag;
			if (kind.equals(BUNDLE)) {
				stacks.put(stacks.size(), entry);
			}
			else {
				stacks.put(entry.getInt("slot"), entry.getCompound("item"));
			}
		}
		return stacks;
	}

	private static void setContents(CompoundTag box, String kind, SortedMap<Integer, CompoundTag> stacks) {
		ListTag list = new ListTag();
		stacks.forEach((place, stack) -> {
			if (kind.equals(BUNDLE)) {
				list.add(stack);
				return;
			}
			CompoundTag entry = new CompoundTag();
			entry.putInt("slot", place);
			entry.put("item", stack);
			list.add(entry);
		});
		CompoundTag components = box.getCompound(COMPONENTS);
		components.put(kind, list);
		box.put(COMPONENTS, components);
	}

	private static SortedMap<Integer, CompoundTag> only(SortedMap<Integer, CompoundTag> stacks,
			Predicate<CompoundTag> wanted) {
		SortedMap<Integer, CompoundTag> some = new TreeMap<>(stacks);
		some.values().removeIf(wanted.negate());
		return some;
	}

	private static String idOf(CompoundTag stack) {
		return stack.getString("id");
	}

	/** Several boxes in one stack all have the same in them: none of them can be told apart. */
	private static boolean isOne(CompoundTag stack) {
		return !stack.contains(COUNT) || stack.getInt(COUNT) == 1;
	}

	private boolean stays(CompoundTag stack) {
		return isProof(stack) || (boxesStay || !isOne(stack)) && holdsProof(stack);
	}

	boolean isProof(CompoundTag stack) {
		return StandProofItems.isProtected(parse(stack));
	}

	boolean holdsProof(CompoundTag stack) {
		return StandProofHistory.keepsStack(parse(stack));
	}

	/** Other mods can save something else than a stack where the game saves one: that is none. */
	ItemStack parse(CompoundTag stack) {
		ResourceLocation id = ResourceLocation.tryParse(idOf(stack));
		return id != null && BuiltInRegistries.ITEM.containsKey(id) ? ItemStack.parseOptional(registries, stack)
				: ItemStack.EMPTY;
	}

	SortedMap<Integer, CompoundTag> save(SortedMap<Integer, ItemStack> stacks) {
		SortedMap<Integer, CompoundTag> saved = new TreeMap<>();
		stacks.forEach((place, stack) -> saved.put(place, save(stack)));
		return saved;
	}

	/** A stack of any size: the game itself saves none above 99. */
	CompoundTag save(ItemStack stack) {
		CompoundTag saved = (CompoundTag) stack.copyWithCount(1).save(registries);
		saved.putInt(COUNT, stack.getCount());
		return saved;
	}

	ItemStack load(CompoundTag saved) {
		return parse(saved).copyWithCount(saved.getInt(COUNT));
	}
}
