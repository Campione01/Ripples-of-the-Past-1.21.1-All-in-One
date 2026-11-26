package rotp.core.client.ui.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

/**
 * What a search field asks, by the rule of the Gold Experience lifeform picker: the words are one name to find, case
 * ignored, and a word {@code mod:<text>} keeps only what a mod whose id or name contains the text added (several mod words
 * keep any of their mods). A last word that is the start of {@code mod} while still typed is not read as a name yet.
 * <p>
 * Shared by the menu's lists: the settings pages, the settings checklists, and any add-on or core list that wants the
 * same search. Parse once per change of the field, then ask {@link #matches} per row.
 */
public final class SearchQuery {
	public static final SearchQuery EMPTY = new SearchQuery("", List.of());
	private static final String MOD = "mod:";

	private final String name;
	private final List<String> mods;

	private SearchQuery(String name, List<String> mods) {
		this.name = name;
		this.mods = mods;
	}

	public static SearchQuery parse(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return EMPTY;
		}
		String[] words = raw.trim().toLowerCase(Locale.ROOT).split("\\s+");
		boolean typing = !raw.endsWith(" ");
		StringBuilder name = new StringBuilder();
		List<String> mods = new ArrayList<>();
		for (int i = 0; i < words.length; i++) {
			String word = words[i];
			if (word.startsWith(MOD)) {
				String mod = word.substring(MOD.length());
				if (!mod.isEmpty()) {
					mods.add(mod);
				}
			}
			else if (!(typing && i == words.length - 1 && MOD.startsWith(word))) {
				if (name.length() > 0) {
					name.append(' ');
				}
				name.append(word);
			}
		}
		return new SearchQuery(name.toString(), List.copyOf(mods));
	}

	public boolean isEmpty() {
		return name.isEmpty() && mods.isEmpty();
	}

	/** The name words, lower case and joined by single spaces; empty when only mods are asked for. */
	public String name() {
		return name;
	}

	/** The texts after {@code mod:}, lower case. */
	public List<String> mods() {
		return mods;
	}

	/** Whether a row with these names (shown name, id...) and these mod texts (namespace, mod name...) is kept. */
	public boolean matches(Collection<String> names, Collection<String> modTexts) {
		return matchesName(names) && matchesMod(modTexts);
	}

	/**
	 * A row of one thing with an id {@code namespace:path}: the name words are looked for in its shown name, its id and any
	 * {@code extraNames} the caller adds (a gene row adds its Stand's name); {@code mod:} in the id's namespace and in
	 * {@code modName}, the mod list's name for it ({@link #modName}), null when there is none.
	 */
	public boolean matchesId(String shownName, String id, @Nullable String modName, String... extraNames) {
		List<String> names = new ArrayList<>(2 + extraNames.length);
		names.add(shownName);
		names.add(id);
		names.addAll(List.of(extraNames));
		List<String> modTexts = new ArrayList<>(2);
		modTexts.add(namespace(id));
		if (modName != null) {
			modTexts.add(modName);
		}
		return matches(names, modTexts);
	}

	/** The namespace of an id, {@code minecraft} for one without. */
	public static String namespace(String id) {
		int colon = id.indexOf(':');
		return colon > 0 ? id.substring(0, colon) : "minecraft";
	}

	/** The name the mod list gives the mod of this namespace, or the namespace itself when no mod has it. */
	public static String modName(String namespace) {
		try {
			return net.neoforged.fml.ModList.get().getModContainerById(namespace)
					.map(container -> container.getModInfo().getDisplayName()).orElse(namespace);
		}
		catch (RuntimeException noModList) {
			// outside a running game (a plain test) there is no mod list to ask
			return namespace;
		}
	}

	private boolean matchesName(Collection<String> names) {
		if (name.isEmpty()) {
			return true;
		}
		for (String text : names) {
			if (text != null && text.toLowerCase(Locale.ROOT).contains(name)) {
				return true;
			}
		}
		return false;
	}

	private boolean matchesMod(Collection<String> modTexts) {
		if (mods.isEmpty()) {
			return true;
		}
		for (String mod : mods) {
			for (String text : modTexts) {
				if (text != null && text.toLowerCase(Locale.ROOT).contains(mod)) {
					return true;
				}
			}
		}
		return false;
	}
}
