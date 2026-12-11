package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import rotp.core.client.ui.utils.SearchQuery;

/**
 * The list rules of Scary's two panels (owner's interface rules, 2026-11-26: a search with mod: on long lists of
 * creatures or kinds, a bar to drag and page), apart from their screens so they can be checked without a game.
 */
public final class DinosaurPanelRules {
    private DinosaurPanelRules() {}

    /**
     * The lang key that names a live order on a dinosaur's row. A mode of Scary's own order (Pose as source: when used, when
     * approached, on reveal) is named by Scary's key; the core's stance modes by the core's; an order of the core by the core's.
     */
    public static String orderKey(String namespace, String path, String mode) {
        boolean own = "scary_monsters".equals(namespace);
        if (mode.isEmpty()) return own ? "scary_monsters.order." + path : "jojo_ripples.order." + path;
        return own ? "scary_monsters.order." + path + ".mode." + mode : "jojo_ripples.stance." + mode;
    }

    /** Whether a kind, or a dinosaur's row, is shown for the search: by its shown text or its kind's id, mod: by that id's mod. */
    public static boolean shows(SearchQuery query, String shownText, String kindId) {
        return query.isEmpty() || query.matchesId(shownText, kindId, SearchQuery.modName(SearchQuery.namespace(kindId)));
    }

    /** Random leads each size's choices only while nothing is searched: a search looks for a kind. */
    public static boolean showsRandom(SearchQuery query) {
        return query.isEmpty();
    }

    /** The dinosaurs an order goes to: those ticked that the search still shows, in the list's order. */
    public static <T> List<T> ordered(Collection<T> picked, List<T> shown) {
        List<T> targets = new ArrayList<>();
        for (T row : shown) {
            if (picked.contains(row)) targets.add(row);
        }
        return targets;
    }

    /** How far a list of {@code content} pixels scrolls in a view {@code viewport} tall. */
    public static double maxScroll(int content, int viewport) {
        return Math.max(0, content - viewport);
    }

    /**
     * The order buttons' hover box (R773 text rules, as the core's follower panel): what an order does shows once the
     * pointer has rested 1.5 s on its button, beside the pointer, on the paper's colour with a one-pixel edge.
     */
    public static final class Hover {
        public static final long DELAY_MILLIS = 1500L;
        public static final int MAX_WIDTH = 160;
        public static final int PADDING = 4;
        public static final int BORDER = 1;
        public static final int OFFSET = 8;
        public static final int BACKGROUND_ALPHA = 0xC8;
        public static final int LINE_HEIGHT = 10;
        public static final int TEXT_WIDTH = MAX_WIDTH - 2 * (PADDING + BORDER);

        private Object on;
        private long since;
        private boolean cancelled;

        public static int background(int paper) {
            return BACKGROUND_ALPHA << 24 | paper & 0xFFFFFF;
        }

        public static int boxWidth(int widestLine) {
            return Math.min(widestLine, TEXT_WIDTH) + 2 * (PADDING + BORDER);
        }

        public static int boxHeight(int lines) {
            return lines * LINE_HEIGHT - 1 + 2 * (PADDING + BORDER);
        }

        /** One axis of the box's corner: past the pointer, or before it where the box would leave the screen. */
        public static int place(int pointer, int size, int screen) {
            int at = pointer + OFFSET;
            if (at + size > screen) at = pointer - OFFSET - size;
            return Math.max(0, Math.min(at, screen - size));
        }

        /** The button under the pointer this frame (null for none); whether its box shows now. Leaving it starts again. */
        public boolean step(Object button, long now) {
            if (button != on) {
                on = button;
                since = now;
                cancelled = false;
            }
            return on != null && !cancelled && now - since >= DELAY_MILLIS;
        }

        /** A click, a scroll or a drag: no box until the pointer leaves the button. */
        public void cancel() {
            cancelled = true;
        }
    }
}
