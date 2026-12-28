package rotp.addons.whitesnake.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.client.ui.utils.SearchQuery;

/**
 * The disguise picker's list apart from its drawing: the choices, the search over them (names, and {@code mod:} by the
 * id's mod) and their groups, Minecraft's first, then the core's, then the other mods by name. Loading replaces the
 * choices, so a screen that is laid out again shows each once.
 */
public final class DisguisePicker {
    private static final String MINECRAFT = "minecraft";
    private static final String CORE = "jojo_ripples";

    /** A choice: its shown name, what is sent when it is picked, and its registry id when it has one. */
    public record Choice(String name, String value, @Nullable String id) {}

    /** A mod's choices under its name; a choice without an id has no mod and no heading. */
    public record Group(String modName, List<Choice> choices) {}

    private final List<Choice> all = new ArrayList<>();
    private final List<Group> groups = new ArrayList<>();
    private final List<Choice> shown = new ArrayList<>();
    private Comparator<String> order = String.CASE_INSENSITIVE_ORDER;
    private String search = "";

    public void load(Collection<Choice> choices) {
        load(choices, String.CASE_INSENSITIVE_ORDER);
    }

    /** @param order how names sort, as the game's language sorts them */
    public void load(Collection<Choice> choices, Comparator<String> order) {
        this.order = order;
        all.clear();
        all.addAll(choices);
        refilter();
    }

    public void search(@Nullable String text) {
        search = text == null ? "" : text;
        refilter();
    }

    public String searchText() {
        return search;
    }

    /** What the search keeps, group after group. */
    public List<Choice> shown() {
        return shown;
    }

    public List<Group> groups() {
        return groups;
    }

    public List<Integer> groupSizes() {
        return groups.stream().map(group -> group.choices().size()).toList();
    }

    /** The hover text: the name, then the mod that adds it; never a raw id. */
    public static List<String> tooltip(Choice choice) {
        List<String> lines = new ArrayList<>(2);
        lines.add(choice.name());
        if (choice.id() != null) {
            lines.add(SearchQuery.modName(SearchQuery.namespace(choice.id())));
        }
        return lines;
    }

    private void refilter() {
        SearchQuery query = SearchQuery.parse(search);
        Map<String, List<Choice>> byMod = new HashMap<>();
        Map<String, String> modNames = new HashMap<>();
        for (Choice choice : all) {
            String namespace = choice.id() != null ? SearchQuery.namespace(choice.id()) : "";
            String modName = modNames.computeIfAbsent(namespace, key -> key.isEmpty() ? "" : SearchQuery.modName(key));
            boolean keep = query.isEmpty() || (choice.id() != null
                    ? query.matchesId(choice.name(), choice.id(), modName)
                    : query.matches(List.of(choice.name()), List.of()));
            if (keep) {
                byMod.computeIfAbsent(namespace, key -> new ArrayList<>()).add(choice);
            }
        }
        List<String> namespaces = new ArrayList<>(byMod.keySet());
        namespaces.sort(Comparator.comparingInt(DisguisePicker::rank)
                .thenComparing(modNames::get, order)
                .thenComparing(namespace -> namespace));
        Comparator<Choice> byName = Comparator.comparing(Choice::name, order).thenComparing(Choice::value);
        groups.clear();
        shown.clear();
        for (String namespace : namespaces) {
            List<Choice> members = byMod.get(namespace);
            members.sort(byName);
            groups.add(new Group(modNames.get(namespace), List.copyOf(members)));
            shown.addAll(members);
        }
    }

    private static int rank(String namespace) {
        return namespace.equals(MINECRAFT) ? 0 : namespace.equals(CORE) ? 1 : 2;
    }
}
