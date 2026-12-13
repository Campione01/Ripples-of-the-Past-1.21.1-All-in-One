package rotp.core.client.ui.hamonkit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import rotp.core.client.ui.utils.SearchQuery;

/**
 * Things grouped under the mod that adds them, as 1.16's lifeform grid sorted them: Minecraft first, then the mods by
 * name; each group keeps the order it was given. A group is named as the mod list names its mod, never by a raw id.
 */
public final class ModGroups {
	public static final String MINECRAFT = "minecraft";

	public record Group<T>(String namespace, String name, List<T> items) {}

	private ModGroups() {}

	public static <T> List<Group<T>> byMod(List<T> items, Function<T, String> namespace, Function<String, String> modName) {
		Map<String, List<T>> byNamespace = new LinkedHashMap<>();
		for (T item : items) {
			byNamespace.computeIfAbsent(namespace.apply(item), key -> new ArrayList<>()).add(item);
		}
		List<Group<T>> groups = new ArrayList<>();
		byNamespace.forEach((key, members) -> groups.add(new Group<>(key, modName.apply(key), List.copyOf(members))));
		groups.sort(Comparator.<Group<T>, Boolean>comparing(group -> !group.namespace().equals(MINECRAFT))
				.thenComparing(Group::name, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(Group::namespace));
		return List.copyOf(groups);
	}

	/** The mod list's name for a namespace; for one no mod has, its words in title case: rotp_sp is "Rotp Sp". */
	public static String modName(String namespace) {
		String listed = SearchQuery.modName(namespace);
		return listed.equals(namespace) ? title(namespace) : listed;
	}

	public static String title(String path) {
		StringBuilder title = new StringBuilder();
		for (String word : path.split("[_./\\-]+")) {
			if (word.isEmpty()) {
				continue;
			}
			if (title.length() > 0) {
				title.append(' ');
			}
			title.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
		}
		return title.length() > 0 ? title.toString() : path;
	}
}
