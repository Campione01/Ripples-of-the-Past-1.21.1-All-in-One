package rotp.core.subsystems.history.copy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * What saved data lost on its way through an object that read it and wrote it again. Gone, emptied, or back at what an
 * empty object says is a loss. Another value is none: a clock may go on and a list may change its order, as after any
 * chunk load.
 */
public final class Loss {
	/** One lost value. */
	public record Lost(String path, Tag value) {}

	private static final Set<String> NOT_CONTENT = Set.of("id", "x", "y", "z", "keepPacked", BlockCopies.PARTS);
	private static final int NAMED_PATHS = 8;

	private Loss() {}

	/** @param empty what an object of the type writes that has read nothing; null if it writes nothing */
	public static List<Lost> between(CompoundTag saved, CompoundTag again, @Nullable CompoundTag empty) {
		List<Lost> lost = new ArrayList<>();
		compound("", saved, again, empty, lost);
		return lost;
	}

	/** The lost paths for a log line. */
	public static String describe(List<Lost> lost) {
		StringBuilder text = new StringBuilder();
		for (int index = 0; index < Math.min(lost.size(), NAMED_PATHS); index++) {
			text.append(index > 0 ? ", " : "").append(lost.get(index).path());
		}
		return lost.size() > NAMED_PATHS ? text + " and " + (lost.size() - NAMED_PATHS) + " more" : text.toString();
	}

	static boolean isContent(String topLevelKey) {
		return !NOT_CONTENT.contains(topLevelKey);
	}

	private static void compound(String path, CompoundTag saved, CompoundTag again, @Nullable CompoundTag empty,
			List<Lost> lost) {
		for (String key : saved.getAllKeys()) {
			if (!path.isEmpty() || isContent(key)) {
				value(path.isEmpty() ? key : path + "." + key, saved.get(key), again.get(key),
						empty != null ? empty.get(key) : null, lost);
			}
		}
	}

	private static void value(String path, Tag saved, @Nullable Tag again, @Nullable Tag empty, List<Lost> lost) {
		if (saved.equals(again) || isBlank(saved) && (again == null || empty == null || isBlank(empty))) {
			return;
		}
		if (again == null) {
			if (!saved.equals(empty)) {
				lost.add(new Lost(path, saved));
			}
		}
		else if (saved instanceof CompoundTag before && again instanceof CompoundTag after) {
			compound(path, before, after, empty instanceof CompoundTag blank ? blank : null, lost);
		}
		else if (saved instanceof ListTag before && again instanceof ListTag after) {
			list(path, before, after, lost);
		}
		else if (saved instanceof CollectionTag<?> before && again instanceof CollectionTag<?> after) {
			if (after.size() < before.size() || isBlank(after)) {
				lost.add(new Lost(path, saved));
			}
		}
		else if (saved instanceof NumericTag && again instanceof NumericTag after) {
			double untouched = empty instanceof NumericTag blank ? blank.getAsDouble() : 0.0;
			if (after.getAsDouble() == untouched) {
				lost.add(new Lost(path, saved));
			}
		}
		else if (!(saved instanceof StringTag && again instanceof StringTag) || isBlank(again) || again.equals(empty)) {
			lost.add(new Lost(path, saved));
		}
	}

	private static void list(String path, ListTag saved, ListTag again, List<Lost> lost) {
		List<Tag> before = filled(saved);
		List<Tag> after = filled(again);
		if (after.size() < before.size()) {
			lost.add(new Lost(path, saved));
			return;
		}
		Set<Tag> anywhere = null;
		for (int index = 0; index < before.size(); index++) {
			List<Lost> here = new ArrayList<>();
			value(path + "[" + index + "]", before.get(index), after.get(index), null, here);
			if (!here.isEmpty()) {
				if (anywhere == null) {
					anywhere = new HashSet<>(after);
				}
				if (!anywhere.contains(before.get(index))) {
					lost.addAll(here);
				}
			}
		}
	}

	private static List<Tag> filled(ListTag list) {
		List<Tag> filled = new ArrayList<>(list.size());
		for (Tag element : list) {
			if (element instanceof NumericTag || !isBlank(element)) {
				filled.add(element);
			}
		}
		return filled;
	}

	/** Says nothing: no entry, no text, only zeros. */
	static boolean isBlank(Tag tag) {
		if (tag instanceof NumericTag number) {
			return number.getAsDouble() == 0.0;
		}
		if (tag instanceof CompoundTag compound) {
			for (String key : compound.getAllKeys()) {
				if (!isBlank(compound.get(key))) {
					return false;
				}
			}
			return true;
		}
		if (tag instanceof CollectionTag<?> collection) {
			for (Tag element : collection) {
				if (!isBlank(element)) {
					return false;
				}
			}
			return true;
		}
		return tag.getAsString().isEmpty();
	}
}
