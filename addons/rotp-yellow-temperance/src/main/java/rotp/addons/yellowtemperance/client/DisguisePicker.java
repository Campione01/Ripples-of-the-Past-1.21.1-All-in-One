package rotp.addons.yellowtemperance.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import rotp.core.client.ui.utils.SearchQuery;

/**
 * The disguise picker's list apart from its drawing: the choices, the search over them (names, and {@code mod:} by the
 * id's mod) and the scrolled row. Loading replaces the choices, so a screen that is laid out again shows each once.
 */
public final class DisguisePicker {
    /** A choice: its shown name, what is sent when it is picked, and its registry id when it has one. */
    public record Choice(String name, String value, @Nullable String id) {}

    private static final Comparator<Choice> ORDER = Comparator
            .comparing((Choice choice) -> choice.name().toLowerCase(Locale.ROOT))
            .thenComparing(Choice::value);

    private final List<Choice> all = new ArrayList<>();
    private final List<Choice> shown = new ArrayList<>();
    private String search = "";
    private int scrollRow;

    public void load(Collection<Choice> choices) {
        all.clear();
        all.addAll(choices);
        all.sort(ORDER);
        refilter();
    }

    public void search(@Nullable String text) {
        search = text == null ? "" : text;
        scrollRow = 0;
        refilter();
    }

    public String searchText() {
        return search;
    }

    public List<Choice> shown() {
        return shown;
    }

    public int scrollRow() {
        return scrollRow;
    }

    public void scrollTo(int row, int columns, int rows) {
        scrollRow = Math.max(0, Math.min(row, maxScrollRow(columns, rows)));
    }

    public int maxScrollRow(int columns, int rows) {
        if (columns <= 0 || rows <= 0) {
            return 0;
        }
        return Math.max(0, (shown.size() + columns - 1) / columns - rows);
    }

    /** The hover text: the name, then the mod that adds it; never a raw id or a player's UUID. */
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
        shown.clear();
        for (Choice choice : all) {
            boolean keep = query.isEmpty() || (choice.id() != null
                    ? query.matchesId(choice.name(), choice.id(),
                            SearchQuery.modName(SearchQuery.namespace(choice.id())))
                    : query.matches(List.of(choice.name()), List.of()));
            if (keep) {
                shown.add(choice);
            }
        }
    }
}
