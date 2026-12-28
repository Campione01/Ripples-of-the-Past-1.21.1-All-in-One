package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import rotp.addons.scarymonsters.network.DinosaurToolsPayload;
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

    /** A point's offset into a scrolled list as the list is drawn: at the scroll rounded to a whole pixel. */
    public static double drawnOffset(double offset, double scroll) {
        return offset + Math.round(scroll);
    }

    /** Enter chooses the grid's slot only while no button has the keys; a focused button takes its own Enter. */
    public static boolean gridTakesEnter(boolean buttonFocused, int cursor, int cells) {
        return !buttonFocused && cursor >= 0 && cursor < cells;
    }

    /** How far a list of {@code content} pixels scrolls in a view {@code viewport} tall. */
    public static double maxScroll(int content, int viewport) {
        return Math.max(0, content - viewport);
    }

    /**
     * Choose Dinosaur's click: the slot's choice (null for Random) goes to the server only when it differs from what the
     * server holds now, so a click on the chosen slot sends nothing.
     */
    public static <V> boolean sends(@Nullable V held, @Nullable V chosen) {
        return !Objects.equals(chosen, held);
    }

    /** The family tab's name: under Objects, the swimming sources are boats. */
    public static String familyKey(boolean objects, String family) {
        return "scary_monsters.choose_dinosaur.family." + family + (objects && "aquatic".equals(family) ? ".object" : "");
    }

    /** A family tab is marked while any size of the shown list has a kind chosen for that family (not Random). */
    public static <F> boolean familyHasChoice(Collection<? extends Map<F, ?>> sizes, F family) {
        for (Map<F, ?> bySize : sizes) {
            if (bySize.get(family) != null) return true;
        }
        return false;
    }

    /** Dinosaur Orders: the last {@link #PAGE_ARROW} pixels of a row open that dinosaur's own page; the rest ticks it. */
    public static final int PAGE_ARROW = 14;

    public static boolean opensPage(double mouseX, int rowRight) {
        return mouseX >= rowRight - PAGE_ARROW && mouseX < rowRight;
    }

    /** The panel's title names the open tab. */
    public static String titleKey(boolean toolsTab) {
        return toolsTab ? "scary_monsters.dinosaurize_tool.page.tab.tools" : "scary_monsters.ability.dinosaur_orders";
    }

    /** Why a Tools button was refused, for the tab, or null when the list alone is the answer. */
    @Nullable
    public static String toolReply(DinosaurToolsPayload.Result result) {
        return result == null ? null : result.translationKey();
    }

    /** How long such a refusal stays on the tab. */
    public static final long REPLY_MILLIS = 4000L;

    /**
     * The order buttons' hover box (R773 text rules, as the core's follower panel): what an order does shows once the
     * pointer has rested 1.5 s on its button, beside the pointer, see-through with a one-pixel edge.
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

        public static int background(int page) {
            return BACKGROUND_ALPHA << 24 | page & 0xFFFFFF;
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
