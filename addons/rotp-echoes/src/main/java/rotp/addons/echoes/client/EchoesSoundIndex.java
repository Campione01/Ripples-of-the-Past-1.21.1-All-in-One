package rotp.addons.echoes.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.client.ui.hamonkit.ModGroups;
import rotp.core.client.ui.utils.SearchQuery;
import net.minecraft.resources.ResourceLocation;

/**
 * ACT1's sound list, kept free of client classes so the module's tests can check it: every registered sound under the
 * heading of its mod, Minecraft first, each mod's sounds in the order of their ids. The screen builds it once when it
 * opens, with each sound's shown name and each mod's name; the filter in force and the search then only pick rows. A
 * list of more than {@link #FOLD_ABOVE} rows opens with its mods folded to their headings, unless the player opened or
 * folded a mod himself.
 */
public final class EchoesSoundIndex {
    public static final int FOLD_ABOVE = 200;

    public enum Filter {
        ALL("all"),
        FAVORITES("favorites"),
        ENTITY("entity"),
        BLOCK("block"),
        AMBIENT("ambient"),
        ITEM("item");

        private final String key;

        Filter(String key) {
            this.key = key;
        }

        public String translationKey() {
            return "rotp_echoes.message.sound_select_filter." + key;
        }

        public boolean keeps(ResourceLocation id, Predicate<ResourceLocation> favorite) {
            String path = id.getPath();
            return switch (this) {
                case ALL -> true;
                case FAVORITES -> favorite.test(id);
                case ENTITY -> path.startsWith("entity.") || path.startsWith("mob.");
                case BLOCK -> path.startsWith("block.");
                case AMBIENT -> path.startsWith("ambient.") || path.startsWith("weather.");
                case ITEM -> path.startsWith("item.") || path.startsWith("player.");
            };
        }
    }

    /** A heading (its mod's namespace and name, {@code sound} null, and whether it is folded) or a sound under it. */
    public record Row(String namespace, String modName, @Nullable ResourceLocation sound, boolean folded) {
        public boolean heading() {
            return sound == null;
        }
    }

    private record Mod(String namespace, String name, String lowerNamespace, String lowerName, List<ResourceLocation> sounds) {}

    private final List<Mod> mods;
    private final Map<ResourceLocation, String> shown = new HashMap<>();
    private final Map<ResourceLocation, String> searched = new HashMap<>();
    private final Function<ResourceLocation, String> shownName;
    private final int size;

    private EchoesSoundIndex(List<Mod> mods, Function<ResourceLocation, String> shownName) {
        this.mods = mods;
        this.shownName = shownName;
        int count = 0;
        for (Mod mod : mods) {
            for (ResourceLocation id : mod.sounds()) {
                name(id);
            }
            count += mod.sounds().size();
        }
        this.size = count;
    }

    /** {@code shownName} is a sound's name as its row shows it, searched with its id; {@code modName} a mod's. */
    public static EchoesSoundIndex of(Collection<ResourceLocation> sounds, Function<ResourceLocation, String> shownName,
            Function<String, String> modName) {
        List<ResourceLocation> sorted = new ArrayList<>(sounds);
        sorted.sort(Comparator.comparing(ResourceLocation::getPath).thenComparing(ResourceLocation::getNamespace));
        List<Mod> mods = new ArrayList<>();
        for (ModGroups.Group<ResourceLocation> group : ModGroups.byMod(sorted, ResourceLocation::getNamespace, modName)) {
            mods.add(new Mod(group.namespace(), group.name(), group.namespace().toLowerCase(Locale.ROOT),
                    group.name().toLowerCase(Locale.ROOT), group.items()));
        }
        return new EchoesSoundIndex(List.copyOf(mods), shownName);
    }

    /** The sounds it lists. */
    public int size() {
        return size;
    }

    public String shownName(ResourceLocation id) {
        String name = shown.get(id);
        return name != null ? name : shownName.apply(id);
    }

    /** Asks the sound's shown name again, after the player renamed it. */
    public void renamed(ResourceLocation id) {
        if (shown.containsKey(id)) {
            name(id);
        }
    }

    /** Asks every shown name again. */
    public void renamedAny() {
        List.copyOf(shown.keySet()).forEach(this::name);
    }

    private void name(ResourceLocation id) {
        String name = shownName.apply(id);
        shown.put(id, name);
        searched.put(id, (name + '\n' + id).toLowerCase(Locale.ROOT));
    }

    /**
     * The rows the filter and the search keep. A mod in {@code playerFolds} is folded or open as the player left it;
     * the others are folded when the rows would be more than {@link #FOLD_ABOVE} under more than one heading.
     */
    public List<Row> rows(Filter filter, Predicate<ResourceLocation> favorite, SearchQuery query,
            Map<String, Boolean> playerFolds) {
        String name = query.name();
        List<Mod> keptMods = new ArrayList<>();
        List<List<ResourceLocation>> keptSounds = new ArrayList<>();
        int total = 0;
        for (Mod mod : mods) {
            if (!modMatches(query, mod)) {
                continue;
            }
            List<ResourceLocation> kept = new ArrayList<>();
            for (ResourceLocation id : mod.sounds()) {
                if (filter.keeps(id, favorite) && (name.isEmpty() || searched.get(id).contains(name))) {
                    kept.add(id);
                }
            }
            if (!kept.isEmpty()) {
                keptMods.add(mod);
                keptSounds.add(kept);
                total += 1 + kept.size();
            }
        }
        boolean foldAll = total > FOLD_ABOVE && keptMods.size() > 1;
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < keptMods.size(); i++) {
            Mod mod = keptMods.get(i);
            boolean folded = playerFolds.getOrDefault(mod.namespace(), foldAll);
            rows.add(new Row(mod.namespace(), mod.name(), null, folded));
            if (!folded) {
                for (ResourceLocation id : keptSounds.get(i)) {
                    rows.add(new Row(mod.namespace(), mod.name(), id, false));
                }
            }
        }
        return List.copyOf(rows);
    }

    private static boolean modMatches(SearchQuery query, Mod mod) {
        if (query.mods().isEmpty()) {
            return true;
        }
        for (String wanted : query.mods()) {
            if (mod.lowerNamespace().contains(wanted) || mod.lowerName().contains(wanted)) {
                return true;
            }
        }
        return false;
    }
}
