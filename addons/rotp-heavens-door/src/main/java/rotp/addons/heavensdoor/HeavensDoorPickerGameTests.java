package rotp.addons.heavensdoor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.heavensdoor.client.HeavensDoorPickerMath;
import rotp.addons.heavensdoor.client.HeavensDoorPickerMath.Grid;
import rotp.addons.heavensdoor.network.BookPlayerOption;
import rotp.addons.heavensdoor.network.OpenBookSnapshotPayload;

/**
 * The player picker's head grid stays on the screen at every GUI size and scrolls only past what fits, and a crowded
 * server's player list scrolls into reach and picks the player clicked; the book counts its time down in seconds.
 */
@GameTestHolder(HeavensDoorAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeavensDoorPickerGameTests {
    private HeavensDoorPickerGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pickerGridStaysOnTheScreen(GameTestHelper helper) {
        int[] counts = {0, 1, 9, 10, 126, 127, 400};
        for (int width = 320; width <= 3840; width += 41) {
            for (int height = 240; height <= 1080; height++) {
                for (int count : counts) {
                    Grid grid = new Grid(width, height, count);
                    boolean scrolls = grid.rows() > grid.fittingRows();
                    if (grid.x() < 0 || grid.barX() + HeavensDoorPickerMath.BAR_WIDTH > width || grid.titleY() < 0
                            || grid.y() + grid.viewport() > height
                            || grid.shownRows() != Math.max(1, Math.min(grid.rows(), grid.fittingRows()))
                            || (grid.maxScroll() > 0) != scrolls
                            || scrolls && grid.cellY(count - 1, grid.maxScroll())
                                    + HeavensDoorPickerMath.CELL != grid.y() + grid.viewport()) {
                        helper.fail(count + " heads at " + width + "x" + height + ": grid at " + grid.x() + ","
                                + grid.y() + ", " + grid.shownRows() + " rows shown of " + grid.rows() + ", scroll "
                                + grid.maxScroll());
                        return;
                    }
                }
            }
        }
        // the owner's screen (768x480 GUI): 1.16's 24-pixel heads, nine to a row, fourteen rows before it scrolls
        Grid owner = new Grid(768, 480, 126);
        helper.assertTrue(owner.shownRows() == 14 && owner.maxScroll() == 0 && owner.x() == 260 && owner.y() == 44
                        && owner.titleY() == 26 && new Grid(768, 480, 127).maxScroll() == HeavensDoorPickerMath.PITCH,
                "the 768x480 grid drifted from 1.16's sizes");
        Grid twenty = new Grid(768, 480, 20);
        int x = twenty.x();
        int y = twenty.y();
        helper.assertTrue(twenty.indexAt(x + 28 + 12, y + 28 + 12, 0) == 10
                        && twenty.indexAt(x + 24 + 1, y + 12, 0) == -1
                        && twenty.indexAt(x + 3 * 28 + 12, y + 2 * 28 + 12, 0) == -1
                        && twenty.indexAt(x + 12, y - 1, 0) == -1,
                "a click finds the wrong head, or one in a gap or past the last");
        helper.succeed();
    }

    // 131 synthetic players, as the book's packet carries them: fifteen rows of nine on the owner's 768x480 screen,
    // fourteen in sight, one wheel notch to the last row; every head in sight picks its own player, at either end
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pickerScrollsAndPicksFromASyntheticPlayerList(GameTestHelper helper) {
        List<BookPlayerOption> players = players(131);
        List<BookPlayerOption> options = throughTheBook(helper, players);
        helper.assertTrue(options.equals(players), "the book's packet changed the player list: " + options.size());
        Grid grid = new Grid(768, 480, options.size());
        helper.assertTrue(grid.rows() == 15 && grid.shownRows() == 14
                        && grid.maxScroll() == HeavensDoorPickerMath.PITCH,
                "131 players: " + grid.rows() + " rows, " + grid.shownRows() + " in sight, scroll " + grid.maxScroll());
        helper.assertTrue(shown(grid, 0).equals(range(0, 126)), "in sight before scrolling: " + shown(grid, 0));
        double end = HeavensDoorPickerMath.wheel(0, -1, grid.maxScroll());
        helper.assertTrue(end == grid.maxScroll() && HeavensDoorPickerMath.wheel(end, -1, grid.maxScroll()) == end
                        && HeavensDoorPickerMath.wheel(end, 1, grid.maxScroll()) == 0
                        && HeavensDoorPickerMath.wheel(0, 1, grid.maxScroll()) == 0,
                "a wheel notch is not one row, or scrolls past the grid's ends");
        helper.assertTrue(shown(grid, end).equals(range(9, 131)), "in sight scrolled to the end: " + shown(grid, end));
        for (int y = grid.y(); y < grid.y() + grid.viewport(); y++) {
            for (int x = grid.x(); x < grid.x() + HeavensDoorPickerMath.GRID_WIDTH; x++) {
                if (grid.indexAt(x, y, 0) >= 126) {
                    helper.fail("the last row takes a click before it scrolls into sight, at " + x + "," + y);
                    return;
                }
            }
        }
        if (!picksEveryHead(helper, grid, options, 0) || !picksEveryHead(helper, grid, options, end)) {
            return;
        }
        // the packet keeps 256 players: fifteen notches bring the last of them into reach
        List<BookPlayerOption> crowd = throughTheBook(helper, players(300));
        Grid full = new Grid(768, 480, crowd.size());
        double scroll = 0;
        for (int notch = 0; notch < 15; notch++) {
            scroll = HeavensDoorPickerMath.wheel(scroll, -1, full.maxScroll());
        }
        helper.assertTrue(crowd.size() == 256 && crowd.get(255).equals(new BookPlayerOption(255, "Player255"))
                        && full.rows() == 29 && scroll == full.maxScroll()
                        && full.maxScroll() == 15 * HeavensDoorPickerMath.PITCH
                        && shown(full, scroll).equals(range(135, 256)),
                "256 players: " + crowd.size() + " kept, " + full.rows() + " rows, scrolled " + scroll + " of "
                        + full.maxScroll());
        if (!picksEveryHead(helper, full, crowd, scroll)) {
            return;
        }
        helper.succeed();
    }

    // 1.16's heads were buttons the keyboard reached: the arrow keys walk the 131 heads in their columns, onto the
    // shorter last row, and scroll each one wholly into sight
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void arrowKeysWalkTheHeadsIntoSight(GameTestHelper helper) {
        int count = 131;
        helper.assertTrue(HeavensDoorPickerMath.step(-1, 0, 1, count) == 0 && HeavensDoorPickerMath.step(-1, 1, 0, 0) == -1,
                "the first arrow press does not light the first head, or an empty grid has one");
        helper.assertTrue(HeavensDoorPickerMath.step(0, 1, 0, count) == 1 && HeavensDoorPickerMath.step(8, 1, 0, count) == 9
                        && HeavensDoorPickerMath.step(9, -1, 0, count) == 8 && HeavensDoorPickerMath.step(0, -1, 0, count) == 0
                        && HeavensDoorPickerMath.step(130, 1, 0, count) == 130,
                "left and right do not walk the heads in reading order, or leave the grid");
        helper.assertTrue(HeavensDoorPickerMath.step(3, 0, 1, count) == 12 && HeavensDoorPickerMath.step(12, 0, -1, count) == 3
                        && HeavensDoorPickerMath.step(3, 0, -1, count) == 3 && HeavensDoorPickerMath.step(120, 0, 1, count) == 129
                        && HeavensDoorPickerMath.step(125, 0, 1, count) == 130
                        && HeavensDoorPickerMath.step(127, 0, 1, count) == 127,
                "up and down leave the column, or miss the shorter last row");
        Grid grid = new Grid(768, 480, count);
        int focus = -1;
        double scroll = 0;
        for (int press = 0; press < 15; press++) {
            focus = HeavensDoorPickerMath.step(focus, 0, 1, count);
            scroll = grid.reveal(focus, scroll);
            int top = grid.cellY(focus, scroll);
            if (top < grid.y() || top + HeavensDoorPickerMath.CELL > grid.y() + grid.viewport()) {
                helper.fail("down to head " + focus + " leaves it cut by the grid's edge at scroll " + scroll);
                return;
            }
        }
        helper.assertTrue(focus == 126 && scroll == grid.maxScroll(),
                "fifteen presses down reach head " + focus + " at scroll " + scroll + ", not head 126 at the end");
        for (int press = 0; press < 14; press++) {
            focus = HeavensDoorPickerMath.step(focus, 0, -1, count);
            scroll = grid.reveal(focus, scroll);
        }
        helper.assertTrue(focus == 0 && scroll == 0, "back up, head " + focus + " at scroll " + scroll);
        helper.succeed();
    }

    // a click on each head in sight (the middle of its face) finds that head and its player's option
    private static boolean picksEveryHead(GameTestHelper helper, Grid grid, List<BookPlayerOption> options,
            double scroll) {
        for (int index : shown(grid, scroll)) {
            int top = grid.cellY(index, scroll);
            if (top < grid.y() || top + HeavensDoorPickerMath.CELL > grid.y() + grid.viewport()) {
                helper.fail("head " + index + " is cut by the grid's edge at scroll " + scroll);
                return false;
            }
            int picked = grid.indexAt(grid.cellX(index) + 12, top + 12, scroll);
            if (picked != index || options.get(picked).optionId() != index
                    || !options.get(picked).displayName().equals("Player" + index)) {
                helper.fail("a click on head " + index + " at scroll " + scroll + " picks " + picked);
                return false;
            }
        }
        return true;
    }

    private static List<BookPlayerOption> players(int count) {
        List<BookPlayerOption> players = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            players.add(new BookPlayerOption(index, "Player" + index));
        }
        return players;
    }

    // the list as the picker gets it: in the book's snapshot, written and read back
    private static List<BookPlayerOption> throughTheBook(GameTestHelper helper, List<BookPlayerOption> players) {
        OpenBookSnapshotPayload snapshot = new OpenBookSnapshotPayload(1, Component.literal("Target"),
                Component.literal("Cow"), 10.0F, 10.0F, 0, 0.9F, 1.4F, Component.empty(), Component.empty(),
                Component.empty(), 0, 600L, new UUID(7L, 9L), 1L, 1200L, 0, false, false, players);
        RegistryFriendlyByteBuf buffer =
                new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            OpenBookSnapshotPayload.STREAM_CODEC.encode(buffer, snapshot);
            return OpenBookSnapshotPayload.STREAM_CODEC.decode(buffer).playerOptions();
        }
        finally {
            buffer.release();
        }
    }

    private static List<Integer> shown(Grid grid, double scroll) {
        return IntStream.range(0, grid.count()).filter(index -> grid.shows(index, scroll)).boxed().toList();
    }

    private static List<Integer> range(int from, int to) {
        return IntStream.range(from, to).boxed().toList();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void bookTimeCountsDownInSeconds(GameTestHelper helper) {
        helper.assertTrue(HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1000L) == 30L,
                "600 ticks at opening shows " + HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1000L));
        helper.assertTrue(HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1200L) == 20L,
                "ten seconds later shows " + HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1200L));
        helper.assertTrue(HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1599L) == 1L
                        && HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1700L) == 0L,
                "the last tick or after the end");
        helper.succeed();
    }
}
