package rotp.addons.hermitpurple.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.annotation.Nullable;

import rotp.addons.hermitpurple.HermitPurpleSpec;
import rotp.addons.hermitpurple.network.HermitTargetEntry;
import rotp.core.client.ui.utils.SearchQuery;
import net.minecraft.network.chat.Component;

/**
 * One tab of the target picker as rows: its targets that the search keeps, by name; all but players under a heading
 * per mod, Minecraft's first, the others by the mod's name.
 */
public final class HermitTargetRows {
    private static final String MINECRAFT = "minecraft";

    /** A target with its name and its mod's name, or a mod's heading ({@code entry} null). */
    public record Row(@Nullable HermitTargetEntry entry, Component name, String modName) {
        public boolean heading() {
            return entry == null;
        }

        public int height() {
            return heading() ? HermitTargetLayout.HEADING_HEIGHT : HermitTargetLayout.ROW_HEIGHT;
        }
    }

    private HermitTargetRows() {}

    public static List<Row> build(List<HermitTargetEntry> entries, int mode, String search, Comparator<String> order) {
        SearchQuery query = SearchQuery.parse(search);
        Comparator<Row> byName = Comparator.comparing((Row row) -> row.name().getString(), order)
                .thenComparing(row -> row.entry().id());
        if (mode == HermitPurpleSpec.TARGET_MODE_PLAYER) {
            List<Row> players = new ArrayList<>();
            for (HermitTargetEntry entry : entries) {
                if (entry.mode() == mode && query.matches(List.of(entry.id()), List.of())) {
                    players.add(new Row(entry, HermitTargetNames.name(mode, entry.id()), ""));
                }
            }
            players.sort(byName);
            return players;
        }
        Map<String, List<Row>> byMod = new TreeMap<>();
        Map<String, String> modNames = new TreeMap<>();
        for (HermitTargetEntry entry : entries) {
            if (entry.mode() != mode) {
                continue;
            }
            String namespace = SearchQuery.namespace(entry.id());
            String modName = modNames.computeIfAbsent(namespace, HermitTargetNames::modName);
            Component name = HermitTargetNames.name(mode, entry.id());
            if (query.matchesId(name.getString(), entry.id(), modName)) {
                byMod.computeIfAbsent(namespace, key -> new ArrayList<>()).add(new Row(entry, name, modName));
            }
        }
        List<String> mods = new ArrayList<>(byMod.keySet());
        mods.sort(Comparator.comparing((String namespace) -> !namespace.equals(MINECRAFT))
                .thenComparing(modNames::get, order)
                .thenComparing(namespace -> namespace));
        List<Row> rows = new ArrayList<>();
        for (String namespace : mods) {
            rows.add(new Row(null, Component.literal(modNames.get(namespace)), modNames.get(namespace)));
            List<Row> group = byMod.get(namespace);
            group.sort(byName);
            rows.addAll(group);
        }
        return rows;
    }

    public static int height(List<Row> rows) {
        int height = 0;
        for (Row row : rows) {
            height += row.height();
        }
        return height;
    }

    /** Where a row starts in the list, its rows above it. */
    public static int top(List<Row> rows, int index) {
        int top = 0;
        for (int i = 0; i < index && i < rows.size(); i++) {
            top += rows.get(i).height();
        }
        return top;
    }

    /**
     * The target the up and down keys move the focus to, over the mods' headings: the first target while none has the
     * focus, the same one at the end of the list; -1 when the list has no target.
     */
    public static int step(List<Row> rows, int focus, int delta) {
        int first = -1;
        for (int i = 0; i < rows.size() && first < 0; i++) {
            if (!rows.get(i).heading()) {
                first = i;
            }
        }
        if (first < 0) {
            return -1;
        }
        if (focus < 0 || focus >= rows.size() || rows.get(focus).heading()) {
            return first;
        }
        int direction = Integer.signum(delta);
        for (int i = focus + direction; direction != 0 && i >= 0 && i < rows.size(); i += direction) {
            if (!rows.get(i).heading()) {
                return i;
            }
        }
        return focus;
    }

    /**
     * The scroll that brings a row wholly into sight, moving the list as little as it can; the first target of a mod
     * brings its heading along.
     */
    public static double reveal(List<Row> rows, int index, double scroll, int viewport) {
        if (index < 0 || index >= rows.size()) {
            return scroll;
        }
        int top = top(rows, index);
        int bottom = top + rows.get(index).height();
        if (index > 0 && rows.get(index - 1).heading()) {
            top -= rows.get(index - 1).height();
        }
        long shown = Math.round(scroll);
        if (top < shown) {
            return top;
        }
        if (bottom > shown + viewport) {
            return Math.min(Math.max(0, height(rows) - viewport), bottom - viewport);
        }
        return scroll;
    }
}
