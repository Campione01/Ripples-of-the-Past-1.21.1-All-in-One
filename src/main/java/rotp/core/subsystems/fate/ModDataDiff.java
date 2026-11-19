package rotp.core.subsystems.fate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * What changed between two saved forms of a data attachment, as paths into its compounds, and the same set back onto
 * a later form. Only compounds are walked: a list or any other value that differs is one change, whole.
 */
public final class ModDataDiff {
	/** The path of a saved form that is not a compound (a number, a string): the value itself. */
	public static final String WHOLE = "";
	private static final char SEPARATOR = '\u001F';
	private static final int MAX_DEPTH = 6;

	private ModDataDiff() {}

	/** Paths whose value differs or is new, with the new value; and in {@code removed} the paths that are gone. */
	public static Map<String, Tag> changed(@Nullable Tag before, @Nullable Tag after, Set<String> removed) {
		Map<String, Tag> set = new LinkedHashMap<>();
		walk(WHOLE, before, after, set, removed, 0);
		return set;
	}

	private static void walk(String path, @Nullable Tag before, @Nullable Tag after, Map<String, Tag> set,
			Set<String> removed, int depth) {
		if (Objects.equals(before, after)) {
			return;
		}
		if (after == null) {
			removed.add(path);
			return;
		}
		if (before instanceof CompoundTag old && after instanceof CompoundTag now && depth < MAX_DEPTH) {
			Set<String> keys = new TreeSet<>(old.getAllKeys());
			keys.addAll(now.getAllKeys());
			for (String key : keys) {
				walk(path.isEmpty() ? key : path + SEPARATOR + key, old.get(key), now.get(key), set, removed, depth + 1);
			}
			return;
		}
		set.put(path, after.copy());
	}

	/**
	 * The saved form with the recorded paths set and the removed ones taken out; everything else as it is.
	 *
	 * @return the patched form, or null if the patch removes the whole value
	 */
	@Nullable
	public static Tag patch(@Nullable Tag current, CompoundTag set, ListTag removed) {
		Tag result = current != null ? current.copy() : null;
		for (String path : set.getAllKeys()) {
			result = put(result, decode(path), set.get(path).copy());
		}
		for (int index = 0; index < removed.size(); index++) {
			result = put(result, decode(removed.getString(index)), null);
		}
		return result;
	}

	@Nullable
	private static Tag put(@Nullable Tag root, String path, @Nullable Tag value) {
		if (path.isEmpty()) {
			return value;
		}
		CompoundTag top = root instanceof CompoundTag compound ? compound : new CompoundTag();
		CompoundTag at = top;
		String[] keys = path.split(String.valueOf(SEPARATOR), -1);
		for (int index = 0; index < keys.length - 1; index++) {
			if (!(at.get(keys[index]) instanceof CompoundTag)) {
				if (value == null) {
					return top;
				}
				at.put(keys[index], new CompoundTag());
			}
			at = at.getCompound(keys[index]);
		}
		if (value == null) {
			at.remove(keys[keys.length - 1]);
		}
		else {
			at.put(keys[keys.length - 1], value);
		}
		return top;
	}

	// a compound's own key may not be empty, which is the path of the whole value
	public static String encode(String path) {
		return path.isEmpty() ? String.valueOf(SEPARATOR) : path;
	}

	private static String decode(String key) {
		return key.equals(String.valueOf(SEPARATOR)) ? WHOLE : key;
	}

	/** The diff as a node's payload parts. */
	public static void write(Map<String, Tag> set, Set<String> removed, CompoundTag payload) {
		CompoundTag values = new CompoundTag();
		set.forEach((path, value) -> values.put(encode(path), value));
		ListTag gone = new ListTag();
		removed.forEach(path -> gone.add(StringTag.valueOf(encode(path))));
		payload.put("Set", values);
		payload.put("Removed", gone);
	}

	/** A path as people read it, for logs and messages. */
	public static String readable(String path) {
		return path.isEmpty() ? "(value)" : path.replace(SEPARATOR, '.');
	}
}
