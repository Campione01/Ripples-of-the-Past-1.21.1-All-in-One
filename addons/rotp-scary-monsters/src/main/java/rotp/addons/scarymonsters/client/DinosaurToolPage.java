package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import rotp.addons.scarymonsters.network.DinosaurToolActionPayload.Action;
import rotp.addons.scarymonsters.network.DinosaurToolsPayload;
import rotp.addons.scarymonsters.tool.DinosaurizedNames;
import rotp.addons.scarymonsters.tool.ToolPlace;
import rotp.addons.scarymonsters.tool.ToolRow;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.utils.SearchQuery;

/**
 * The rules of the Dinosaurized Tools tab (design 7.2-7.4), apart from its screen so they can be checked without a
 * game: a row's texts, the one button it has and the second press a revoke asks for, when the search shows, how often
 * the page asks the server, that each answer replaces the rows (a tool the server no longer lists is gone at once), and
 * where the two right-side tabs are.
 */
public final class DinosaurToolPage {
    public static final String TEXT = "scary_monsters.dinosaurize_tool.page.";
    public static final int ROW_HEIGHT = 22;
    /** The page asks as it opens and every 2 s while open; the server answers a player at most every 10 ticks. */
    public static final int REFRESH_TICKS = 40;
    public static final int CONFIRM_TICKS = 60;
    /** The prefix on paper (approved mockup 03): the theme cyan of the dark item tooltip is too light on it. */
    public static final int PAPER_PREFIX_RGB = 0x0E7490;
    public static final int TABS = 2;

    private DinosaurToolPage() {}

    public static Component header(int used, int cap) {
        return Component.translatable(TEXT + "header", used, cap);
    }

    /** "+1 at Resolve n", or null when the cap rises no more. */
    @Nullable
    public static Component nextRise(int nextRise) {
        return nextRise < 0 ? null : Component.translatable(TEXT + "next_rise", nextRise);
    }

    /** "Dinosaurized" in deep teal, then the item's own name, a custom one too, in the line's ink. */
    public static Component name(ToolRow row) {
        return Component.translatable(DinosaurizedNames.NAME_KEY,
                Component.translatable(DinosaurizedNames.PREFIX_KEY).withColor(PAPER_PREFIX_RGB), plainName(row));
    }

    public static Component plainName(ToolRow row) {
        return DinosaurizedNames.plain(row.icon().getHoverName());
    }

    /** Where the server found the tool as the page asked, or how long ago it was last seen. */
    public static Component place(ToolRow row) {
        if (lost(row)) return Component.translatable(ToolPlace.UNKNOWN.translationKey(), ago(row.lastSeenTicksAgo()));
        return placeOf(row.place(), row.who(), row.pos());
    }

    public static boolean lost(ToolRow row) {
        return row.place() == ToolPlace.UNKNOWN;
    }

    /** A missing tool's tooltip: where it was last seen; null for one that is not missing or was never placed. */
    @Nullable
    public static Component lastSeen(ToolRow row) {
        if (!lost(row) || row.lastPlace() == ToolPlace.UNKNOWN) return null;
        return Component.translatable(TEXT + "last_seen", placeOf(row.lastPlace(), row.who(), row.pos()));
    }

    static Component placeOf(ToolPlace place, Component who, Optional<BlockPos> pos) {
        return switch (place) {
            case OTHER_PLAYER, MOB -> Component.translatable(place.translationKey(), who);
            case CONTAINER, GROUND -> pos.map(at -> Component.translatable(place.translationKey(), at.getX(), at.getY(), at.getZ()))
                    .orElseGet(() -> Component.translatable(place.translationKey(), "?", "?", "?"));
            default -> Component.translatable(place.translationKey());
        };
    }

    public static Component ago(long ticks) {
        int seconds = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, ticks) / 20L);
        if (seconds < 60) return Component.translatable(TEXT + "ago.seconds", seconds);
        if (seconds < 3600) return Component.translatable(TEXT + "ago.minutes", seconds / 60);
        if (seconds < 86400) return Component.translatable(TEXT + "ago.hours", seconds / 3600);
        return Component.translatable(TEXT + "ago.days", seconds / 86400);
    }

    public static Component durability(ToolRow row) {
        return Component.translatable(TEXT + "durability", row.maxDamage() - row.damage(), row.maxDamage());
    }

    public static Component kills(ToolRow row) {
        return Component.translatable(TEXT + "kills", row.kills());
    }

    /** Remove only for a tool the server found on its owner; any other is revoked. */
    public static Action action(ToolRow row) {
        return row.removable() ? Action.REMOVE : Action.REVOKE;
    }

    /** The search shows once the list is longer than a page, and stays while something is typed in it. */
    public static boolean searchShown(int rows, int perPage, String typed) {
        return rows > perPage || !typed.isEmpty();
    }

    /** Whole rows in a list that tall (the core's paper list keeps 4 px above its first row). */
    public static int perPage(int listHeight) {
        return Math.max(1, (listHeight - 4) / ROW_HEIGHT);
    }

    /** As the page opens (tick 0), then every REFRESH_TICKS ticks it stays open. */
    public static boolean requestDue(int ticksOpen) {
        return ticksOpen % REFRESH_TICKS == 0;
    }

    /** The search looks at the tool's own name and its item id; mod: at the id's mod. */
    public static boolean shows(SearchQuery query, ToolRow row) {
        return DinosaurPanelRules.shows(query, plainName(row).getString(),
                BuiltInRegistries.ITEM.getKey(row.icon().getItem()).toString());
    }

    /** The right-side tab under the mouse where the core's IJojoMenuScreen.getTabAt finds it, or -1. */
    public static int tabAt(double mouseX, double mouseY, int left, int top, int width) {
        if (mouseY < top || mouseX <= left + width || mouseX > left + width + IJojoMenuScreen.TAB_LENGTH) return -1;
        int index = (int) ((mouseY - top) / IJojoMenuScreen.TAB_WIDTH);
        return index < TABS ? index : -1;
    }

    /** A right-side tab on the core's screen_tabs.png: the first tab's shape, then the others'. */
    public static int tabU(int index) {
        return IJojoMenuScreen.TAB_LENGTH * 3 + (index == 0 ? 0 : IJojoMenuScreen.TAB_LENGTH);
    }

    /** The open tab's row of the sheet sits below the closed one's. */
    public static int tabV(boolean open) {
        return IJojoMenuScreen.TAB_LENGTH * 2 + (open ? IJojoMenuScreen.TAB_WIDTH : 0);
    }

    /** What the tab shows: the server's last answer, the search over it, and a revoke waiting for its second press. */
    public static final class View {
        @Nullable private DinosaurToolsPayload answer;
        private List<ToolRow> rows = List.of();
        @Nullable private UUID armed;
        private int armedUntil;

        /** Takes the server's latest answer; true when it is a new one. Its rows replace all the old ones. */
        public boolean update(@Nullable DinosaurToolsPayload latest) {
            if (latest == null || latest == answer) return false;
            answer = latest;
            rows = latest.rows();
            if (armed != null && rows.stream().noneMatch(row -> row.id().equals(armed))) armed = null;
            return true;
        }

        public boolean loaded() {
            return answer != null;
        }

        public int used() {
            return answer == null ? 0 : answer.used();
        }

        public int cap() {
            return answer == null ? 0 : answer.cap();
        }

        public int nextRise() {
            return answer == null ? -1 : answer.nextRise();
        }

        public List<ToolRow> rows() {
            return rows;
        }

        public List<ToolRow> shown(String typed) {
            SearchQuery query = SearchQuery.parse(typed);
            List<ToolRow> kept = new ArrayList<>();
            for (ToolRow row : rows) {
                if (shows(query, row)) kept.add(row);
            }
            return kept;
        }

        /** A row's button pressed at tick {@code now}: what to send, or null while a revoke waits for its second press. */
        @Nullable
        public Action press(ToolRow row, int now) {
            Action action = action(row);
            if (action == Action.REVOKE && !armed(row, now)) {
                armed = row.id();
                armedUntil = now + CONFIRM_TICKS;
                return null;
            }
            armed = null;
            return action;
        }

        public boolean armed(ToolRow row, int now) {
            return row.id().equals(armed) && now <= armedUntil;
        }

        public Component label(ToolRow row, int now) {
            String key = action(row) == Action.REMOVE ? "remove" : armed(row, now) ? "revoke.confirm" : "revoke";
            return Component.translatable(TEXT + key);
        }
    }
}
