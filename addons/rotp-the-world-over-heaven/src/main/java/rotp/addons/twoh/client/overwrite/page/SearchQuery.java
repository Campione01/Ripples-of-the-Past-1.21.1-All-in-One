package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A search over a long list (owner, 2026-11-26), with the words of the core's Gold Experience picker: words match the
 * name or the id, {@code mod:<name>} keeps only one mod's entries (by its name in the mod list, or its namespace), and
 * a word still being typed as "mod" is not used yet. Pure: the caller gives each entry's name, id and mod name.
 */
public final class SearchQuery {
    private final String name;
    private final List<String> mods;

    private SearchQuery(String name, List<String> mods) {
        this.name = name;
        this.mods = mods;
    }

    public static final SearchQuery ALL = new SearchQuery("", List.of());

    public static SearchQuery parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return ALL;
        }
        String[] words = raw.toLowerCase(Locale.ROOT).trim().split("\\s+");
        boolean typing = !raw.endsWith(" ");
        List<String> mods = new ArrayList<>();
        StringBuilder rest = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (word.startsWith("mod:")) {
                String mod = word.substring(4);
                if (!mod.isEmpty()) {
                    mods.add(mod);
                }
            }
            else if (!(typing && i == words.length - 1 && "mod".startsWith(word))) {
                if (rest.length() > 0) {
                    rest.append(' ');
                }
                rest.append(word);
            }
        }
        return new SearchQuery(rest.toString(), List.copyOf(mods));
    }

    public boolean isEmpty() {
        return name.isEmpty() && mods.isEmpty();
    }

    /** An entry matches when its name or id holds the words and, with mod: words, its mod (name or namespace) holds one. */
    public boolean matches(String entryName, String entryId, String modName) {
        String lowName = entryName.toLowerCase(Locale.ROOT);
        String lowId = entryId.toLowerCase(Locale.ROOT);
        boolean nameOk = name.isEmpty() || lowName.contains(name) || lowId.contains(name);
        if (!nameOk) {
            return false;
        }
        if (mods.isEmpty()) {
            return true;
        }
        String lowMod = modName.toLowerCase(Locale.ROOT);
        int colon = lowId.indexOf(':');
        String namespace = colon > 0 ? lowId.substring(0, colon) : "";
        for (String mod : mods) {
            if (lowMod.contains(mod) || namespace.contains(mod)) {
                return true;
            }
        }
        return false;
    }
}
