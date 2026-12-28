package rotp.addons.twoh.client.overwrite.timeflow;

import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.INK;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.LINE_SOFT;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.PENDING;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwFeedback;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.client.overwrite.page.PageField;
import rotp.addons.twoh.client.overwrite.page.PageHover;
import rotp.addons.twoh.client.overwrite.page.PageLayout;
import rotp.addons.twoh.client.overwrite.page.PaperScroll;
import rotp.addons.twoh.client.overwrite.page.SearchQuery;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TimeFlowPayloads.Purpose;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.world.DimensionNames;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * The Truth Page's Time Flow tab (ADDENDUM-62 A), in the page's kit window; it draws both pages and takes its own
 * input, as the World tab does. Left: who the flow touches, by kind or by being, searchable, with the default rows on
 * top (speeding up spares players, slowing down spares the caster) and a tick per row; each table holds up to 64
 * choices. Right: the scope (limited by what the server allows him), the radius in chunks for an area, the rate (fixed
 * stops and a fine step, as ×N and how much faster or slower), the thought toggle above 1x, his flows in force with a
 * Stop on each, and at the foot the server's quote and Write, which has him speak and write the flow; the page closes as
 * he begins. Controls stay local until Write or Stop; previews are asked of the server as the edits rest
 * (TimeFlowSession).
 */
public final class TimeFlowTab {
    /** The tab's icon in the page's tab column. */
    public static final ResourceLocation TAB_ICON = TimeFlowDraw.sprite("overwrite/tab/time_flow");

    private static final int ROW_H = 18;
    /** A row whose name takes two lines (no list row is cut with dots at 640 x 400). */
    private static final int ROW_H2 = ROW_H + 10;
    private static final int FIELD_H = 22;
    private static final int FOLD_H = 13;
    private static final int CHIP_H = 16;

    private enum Mode { KINDS, BEINGS }

    private final Runnable sound;
    private Mode mode = Mode.KINDS;
    /** Whether he opened the other kinds (not creatures) at the list's end. */
    private boolean othersOpen;
    private String query = "";
    @Nullable
    private PageField search;
    private boolean shown;
    private final PaperScroll leftScroll = new PaperScroll();
    private final PaperScroll fieldScroll = new PaperScroll();
    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> clicks = new ArrayList<>();
    private final List<Object[]> bars = new ArrayList<>();
    @Nullable
    private PaperScroll dragging;
    /** The radius slider this frame [x, y, w], or null; and whether it is being dragged. */
    @Nullable
    private int[] radiusSlider;
    private boolean radiusDrag;
    /** The rate's value this frame [x, y, w, h], for the wheel. */
    @Nullable
    private int[] rateBox;
    private int mouseX;
    private int mouseY;
    @Nullable
    private List<FormattedCharSequence> tip;

    private final PageHover hover;
    /** The width of a row's state and tick box this frame, the same on every row. */
    private int cells;
    @Nullable
    private KindRows kindRows;

    /** What the kinds' rows hang on. */
    private record KindsAsked(List<TimeFlowKinds.Kind> all, Set<ResourceLocation> table, boolean speedsUp, String query,
            boolean othersOpen, int width, int cells) {}

    /** The kinds as last asked for, with their rows' heights: several hundred names, too many to measure every frame. */
    private record KindRows(KindsAsked asked, TimeFlowKinds.Sections parts, int[] edited, int[] pinned, int[] creatures,
            int[] others) {}

    public TimeFlowTab(PageHover hover, Runnable sound) {
        this.hover = hover;
        this.sound = sound;
    }

    // ---------------------------------------------------------------------------------------------- the page's calls
    /** The search box joins the screen's widgets, hidden until the tab is shown. */
    public void initFields(Font font, Consumer<PageField> add) {
        search = PageField.search(font, Component.translatable("gui.rotp_twoh.timeflow.search"));
        search.setMaxLength(80);
        search.setHint(Component.translatable("gui.rotp_twoh.timeflow.search.hint"));
        search.setValue(query);
        search.setResponder(value -> {
            if (!value.equals(query)) {
                query = value;
                leftScroll.home();
            }
        });
        search.visible = shown;
        add.accept(search);
    }

    /** The page shows or leaves the tab. */
    public void shown(boolean on) {
        shown = on;
        if (search != null) {
            search.visible = on;
            if (!on) {
                search.setFocused(false);
            }
        }
        radiusDrag = false;
        dragging = null;
    }

    /** The search box has the keyboard. */
    public boolean typing() {
        return shown && search != null && search.isFocused();
    }

    public void stopTyping() {
        if (search != null) {
            search.setFocused(false);
        }
    }

    /** A new page session: the lists go back to their tops (the session's edits are cleared by TimeFlowSession). */
    public void newSession() {
        leftScroll.home();
        fieldScroll.home();
        radiusDrag = false;
        othersOpen = false;
        TimeFlowClient.session().draft().forgetRealmAnswer();
    }

    /** Each tick while the tab is shown: previews go out as the edits rest; an unanswered write says so. */
    public void tick() {
        TimeFlowSession s = TimeFlowClient.session();
        long now = TimeFlowClient.now();
        s.tick(now);
        if (TimeFlowClient.channel() && samePage(s) && s.wantsPreview(now)) {
            TimeFlowClient.send(s.preview(now));
        }
    }

    private static boolean samePage(TimeFlowSession s) {
        OwModel.Page page = OwState.page();
        return page != null && s.nonce() != null && s.nonce().equals(page.nonce().value());
    }

    private void edited() {
        TimeFlowClient.session().edited(TimeFlowClient.now());
        sound.run();
    }

    // ---------------------------------------------------------------------------------------------- frame helpers
    private boolean hover(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        boxes.add(new int[] {x, y, w, h, Integer.MIN_VALUE, Integer.MAX_VALUE});
        clicks.add(action);
    }

    private void click(int x, int y, int w, int h, int top, int bottom, Runnable action) {
        if (y + h > top && y < bottom) {
            boxes.add(new int[] {x, y, w, h, top, bottom});
            clicks.add(action);
        }
    }

    private void list(GuiGraphics g, PaperScroll scroll, int x0, int top, int barX, int bottom, int content, int rowH) {
        scroll.layout(top, bottom - top, content);
        TimeFlowDraw.shadows(g, scroll, x0, barX - x0 - 1, top, bottom);
        boolean onBar = scroll.scrolls() && mouseX >= barX - 1 && mouseX < barX + PaperScroll.BAR_W + 1
                && mouseY >= top && mouseY < bottom;
        TimeFlowDraw.scrollbar(g, scroll, barX, top, bottom, onBar);
        bars.add(new Object[] {scroll, new int[] {x0, top, barX, bottom, rowH}});
    }

    // ---------------------------------------------------------------------------------------------- render
    /** Draws both pages; returns the tooltip, if any. */
    @Nullable
    public List<FormattedCharSequence> render(GuiGraphics g, PageLayout l, int mouseX, int mouseY, float partialTick) {
        TimeFlowDraw.use();
        cells = TimeFlowDraw.BOX + 3 + Math.max(TimeFlowDraw.width(Component.translatable(
                "gui.rotp_twoh.timeflow.affected")), TimeFlowDraw.width(Component.translatable(
                "gui.rotp_twoh.timeflow.exempt")));
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        boxes.clear();
        clicks.clear();
        bars.clear();
        tip = null;
        radiusSlider = null;
        rateBox = null;
        TimeFlowSession s = TimeFlowClient.session();
        if (search != null) {
            search.visible = false;
        }
        if (!TimeFlowClient.channel()) {
            notice(g, l, Component.translatable("gui.rotp_twoh.timeflow.no_channel"), PaperKit.Glyph.WARNING, ERROR);
            return tip;
        }
        if (!samePage(s)) {
            notice(g, l, Component.translatable("gui.rotp_twoh.timeflow.waiting"), PaperKit.Glyph.SYNC, INK_SOFT);
            return tip;
        }
        left(g, l, s, partialTick);
        right(g, l, s);
        return tip;
    }

    private void notice(GuiGraphics g, PageLayout l, Component text, PaperKit.Glyph glyph, int colour) {
        TimeFlowDraw.band(g, l.leftX(), l.top() + 2, l.leftW(), text, glyph, colour, INK);
    }

    // ---------------------------------------------------------------------------------------------- left: who
    private void left(GuiGraphics g, PageLayout l, TimeFlowSession s, float partialTick) {
        TimeFlowDraft d = s.draft();
        int x = l.leftX();
        int w = l.leftW();
        int y = l.top();
        int cx = x;
        for (Mode m : Mode.values()) {
            int count = m == Mode.KINDS ? d.kinds().size() : d.beings().size();
            // the tables have no cap since TWOH-LISTS (12-03): the count alone
            Component label = Component.translatable("gui.rotp_twoh.timeflow."
                    + (m == Mode.KINDS ? "kinds_count" : "beings_count"), count);
            int cw = TimeFlowDraw.width(label) + 12;
            boolean on = mode == m;
            TimeFlowDraw.filter(g, label, cx, y, cw, CHIP_H, on, hover(cx, y, cw, CHIP_H));
            if (!on) {
                click(cx, y, cw, CHIP_H, () -> {
                    mode = m;
                    leftScroll.home();
                    sound.run();
                });
            }
            cx += cw + 2;
        }
        if (!d.kinds().isEmpty() || !d.beings().isEmpty()) {
            Component clear = Component.translatable("gui.rotp_twoh.timeflow.clear_edits");
            int bw = TimeFlowDraw.buttonWidth(clear);
            if (cx + bw <= x + w) {
                TimeFlowDraw.button(g, clear, x + w - bw, y, bw, CHIP_H, true, hover(x + w - bw, y, bw, CHIP_H));
                click(x + w - bw, y, bw, CHIP_H, () -> {
                    new ArrayList<>(d.kinds().keySet()).forEach(d::clearKind);
                    new ArrayList<>(d.beings().keySet()).forEach(d::clearBeing);
                    edited();
                });
            }
        }
        y += CHIP_H + 3;
        if (search != null) {
            search.visible = true;
            search.place(x, y, w, PaperKit.CONTROL_HEIGHT);
            search.render(g, mouseX, mouseY, partialTick);
        }
        y += 21;
        int listTop = y;
        int listBottom = l.bottom();
        int rowW = w - PaperScroll.BAR_W - 3;
        g.enableScissor(x - TimeFlowDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int start = listTop - leftScroll.offset();
        int at = mode == Mode.KINDS ? kindRows(g, d, x, start, rowW, listTop, listBottom)
                : beingRows(g, d, x, start, rowW, listTop, listBottom);
        g.disableScissor();
        list(g, leftScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, at - start, ROW_H);
    }

    private int fold(GuiGraphics g, int x, int y, int w, Component label, int count) {
        TimeFlowDraw.fold(g, x, y + 2, w, label, count);
        return y + FOLD_H;
    }

    private int kindRows(GuiGraphics g, TimeFlowDraft d, int x, int y, int w, int top, int bottom) {
        SearchQuery q = SearchQuery.parse(query);
        KindRows rows = kinds(d, q, w);
        TimeFlowKinds.Sections parts = rows.parts();
        int at = y;
        if (!parts.edited().isEmpty()) {
            at = fold(g, x, at, w, Component.translatable("gui.rotp_twoh.timeflow.list.edited"), parts.edited().size());
            at = kindList(g, d, parts.edited(), rows.edited(), x, at, w, top, bottom);
        }
        if (!parts.pinned().isEmpty()) {
            at = fold(g, x, at, w, Component.translatable("gui.rotp_twoh.timeflow.list.defaults"), -1);
            at = kindList(g, d, parts.pinned(), rows.pinned(), x, at, w, top, bottom);
        }
        at = fold(g, x, at, w, Component.translatable("gui.rotp_twoh.timeflow.list.creatures"),
                parts.creatures().size());
        at = kindList(g, d, parts.creatures(), rows.creatures(), x, at, w, top, bottom);
        if (parts.others().isEmpty() && !q.isEmpty()) {
            return at;
        }
        // the other kinds: folded until he opens them; a search that finds some opens them by itself
        boolean open = parts.othersOpen();
        TimeFlowDraw.fold(g, x, at + 2, w, Component.translatable("gui.rotp_twoh.timeflow.list.others"),
                parts.others().size(), open);
        if (q.isEmpty()) {
            click(x, at, w, FOLD_H, top, bottom, () -> {
                othersOpen = !othersOpen;
                sound.run();
            });
        }
        at += FOLD_H;
        return open ? kindList(g, d, parts.others(), rows.others(), x, at, w, top, bottom) : at;
    }

    private KindRows kinds(TimeFlowDraft d, SearchQuery q, int w) {
        // a kind the table names that this client does not know (another side's mod) still shows, and can be undone
        KindsAsked asked = new KindsAsked(TimeFlowKinds.all(), new LinkedHashSet<>(d.kinds().keySet()), d.speedsUp(),
                query, othersOpen, w, cells);
        if (kindRows == null || !kindRows.asked().equals(asked)) {
            TimeFlowKinds.Sections parts = TimeFlowKinds.sections(asked.all(), asked.table(), asked.speedsUp(), q,
                    othersOpen);
            kindRows = new KindRows(asked, parts, heights(parts.edited(), nameRoom(w, true)),
                    heights(parts.pinned(), nameRoom(w, false)), heights(parts.creatures(), nameRoom(w, false)),
                    heights(parts.others(), nameRoom(w, false)));
        }
        return kindRows;
    }

    private static int[] heights(List<TimeFlowKinds.Kind> kinds, int room) {
        return kinds.stream().mapToInt(k -> rowHeight(k.name(), room)).toArray();
    }

    private int kindList(GuiGraphics g, TimeFlowDraft d, List<TimeFlowKinds.Kind> kinds, int[] heights, int x, int at,
            int w, int top, int bottom) {
        for (int i = 0; i < heights.length; i++) {
            if (at + heights[i] > top && at < bottom) {
                kindRow(g, d, kinds.get(i), x, at, w, heights[i], top, bottom);
            }
            at += heights[i];
        }
        return at;
    }

    /** The room a row's name has: the row less its icon, its state cells and, when his own, the undo cross. */
    private int nameRoom(int w, boolean undo) {
        return w - cells - 20 - (undo ? 14 : 4);
    }

    private static int rowHeight(Component name, int room) {
        return TimeFlowDraw.width(name) <= room ? ROW_H : ROW_H2;
    }

    /** Whether a row of this height does not show the whole name. */
    private static boolean cut(Component name, int room, int h) {
        return h != ROW_H && !TimeFlowDraw.fitsTwoLines(name, room);
    }

    private static void rowName(GuiGraphics g, Component name, int x, int y, int room, int h, int colour) {
        if (h == ROW_H) {
            TimeFlowDraw.fitText(g, name, x, y + 5, room, colour);
        }
        else {
            TimeFlowDraw.twoLines(g, name, x, y + 4, room, colour);
        }
    }

    private void kindRow(GuiGraphics g, TimeFlowDraft d, TimeFlowKinds.Kind k, int x, int y, int w, int h, int top,
            int bottom) {
        TimeFlowDraft.Verdict v = d.kindVerdict(k.id());
        boolean over = hover(x, y, w, h - 1) && mouseY >= top && mouseY < bottom;
        TimeFlowDraw.rowBack(g, x - 2, y, w + 2, h - 1, false, over);
        TimeFlowDraw.kindIcon(g, k.id(), x, y);
        int cell = stateCells(g, v, x + w, y, over);
        boolean edited = v.source() == TimeFlowDraft.Source.KIND;
        rowName(g, k.name(), x + 20, y, nameRoom(w, edited), h, v.affected() ? INK : INK_SOFT);
        if (edited) {
            undo(g, x + w - cell - 10, y, top, bottom, () -> {
                d.clearKind(k.id());
                edited();
            });
        }
        if (!hoverUndo(x + w - cell, y)) {
            hover.named(g, x, y, w, h - 1, k.name(), cut(k.name(), nameRoom(w, edited), h));
        }
        click(x, y, w - (edited ? cell + 11 : 0), h - 1, top, bottom, () -> {
            d.setKind(k.id(), !v.affected());
            edited();
        });
    }

    /**
     * The row's state at its right: "affected" or "exempt" (faint while it is the default, the exempt word in the
     * waiting colour when he chose it) and the tick box. Returns the cells' width, the same on every row.
     */
    private int stateCells(GuiGraphics g, TimeFlowDraft.Verdict v, int right, int y, boolean over) {
        TimeFlowDraw.tickBox(g, right - TimeFlowDraw.BOX, y + 3, v.affected(), over);
        Component affected = Component.translatable("gui.rotp_twoh.timeflow.affected");
        Component exempt = Component.translatable("gui.rotp_twoh.timeflow.exempt");
        int colour = v.source() == TimeFlowDraft.Source.DEFAULT ? INK_FAINT : v.affected() ? INK : PENDING;
        TimeFlowDraw.textRight(g, v.affected() ? affected : exempt, right - TimeFlowDraw.BOX - 3, y + 5, colour);
        return cells;
    }

    private void undo(GuiGraphics g, int x, int y, int top, int bottom, Runnable action) {
        boolean over = hover(x - 1, y + 4, 10, 10);
        TimeFlowDraw.cross(g, x, y + 5, over);
        click(x - 1, y + 4, 10, 10, top, bottom, action);
    }

    /** The undo cross left of the state cells, whose left edge is {@code cellLeft}. */
    private boolean hoverUndo(int cellLeft, int y) {
        return hover(cellLeft - 11, y + 4, 10, 10);
    }

    private int beingRows(GuiGraphics g, TimeFlowDraft d, int x, int y, int w, int top, int bottom) {
        List<TimeFlowBeings.Being> rows = TimeFlowBeings.rows(d.beings().keySet(), SearchQuery.parse(query));
        UUID caster = casterId();
        int at = y;
        TimeFlowBeings.Origin section = null;
        for (TimeFlowBeings.Being b : rows) {
            if (b.origin() != section) {
                section = b.origin();
                at = fold(g, x, at, w, Component.translatable("gui.rotp_twoh.timeflow.list."
                        + section.name().toLowerCase(Locale.ROOT)), -1);
            }
            int h = beingHeight(d, b, caster, w);
            if (at + h > top && at < bottom) {
                beingRow(g, d, b, caster, x, at, w, top, bottom);
            }
            at += h;
        }
        return at;
    }

    private static Component beingName(TimeFlowBeings.Being b) {
        return b.origin() == TimeFlowBeings.Origin.YOU
                ? Component.translatable("gui.rotp_twoh.timeflow.being.you", b.name()) : b.name();
    }

    private int beingHeight(TimeFlowDraft d, TimeFlowBeings.Being b, UUID caster, int w) {
        boolean own = d.verdict(b.id(), b.type(), b.player(), caster).source() == TimeFlowDraft.Source.BEING;
        return rowHeight(beingName(b), nameRoom(w, own));
    }

    private void beingRow(GuiGraphics g, TimeFlowDraft d, TimeFlowBeings.Being b, UUID caster, int x, int y, int w,
            int top, int bottom) {
        TimeFlowDraft.Verdict v = d.verdict(b.id(), b.type(), b.player(), caster);
        int h = beingHeight(d, b, caster, w);
        boolean over = hover(x, y, w, h - 1) && mouseY >= top && mouseY < bottom;
        TimeFlowDraw.rowBack(g, x - 2, y, w + 2, h - 1, false, over);
        TimeFlowDraw.beingIcon(g, b.skin(), b.stand(), b.type(), x, y);
        int cell = stateCells(g, v, x + w, y, over);
        Component name = beingName(b);
        boolean own = v.source() == TimeFlowDraft.Source.BEING;
        rowName(g, name, x + 20, y, nameRoom(w, own), h, v.affected() ? INK : INK_SOFT);
        if (own) {
            undo(g, x + w - cell - 10, y, top, bottom, () -> {
                d.clearBeing(b.id());
                edited();
            });
        }
        if (!hoverUndo(x + w - cell, y)) {
            // his Stand has no row: it follows his own rate and exemption (the server's rule)
            hover.named(g, x, y, w, h - 1, name, cut(name, nameRoom(w, own), h));
        }
        click(x, y, w - (own ? cell + 11 : 0), h - 1, top, bottom, () -> {
            d.setBeing(b.id(), !v.affected(), b.type(), b.player(), caster);
            edited();
        });
    }

    private static UUID casterId() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null ? minecraft.player.getUUID() : new UUID(0L, 0L);
    }

    // ---------------------------------------------------------------------------------------------- right: how
    private void right(GuiGraphics g, PageLayout l, TimeFlowSession s) {
        TimeFlowDraft d = s.draft();
        TwohTimeFlow.Limits limits = d.limits();
        int x = l.rightX();
        int w = l.rightW();
        int y = l.top();
        int headW = headWidth();
        y += scopeRow(g, d, x, y, w, headW) + 3;
        if (d.scope() == Scope.AREA && d.allowed(Scope.AREA)) {
            y = radiusRow(g, d, x, y, w, headW);
        }
        y = rateRows(g, d, limits, x, y, w, headW);
        if (d.thoughtVisible()) {
            boolean over = hover(x, y, w, 12);
            TimeFlowDraw.tickBox(g, x, y, d.thought(), over);
            TimeFlowDraw.fitText(g, Component.translatable("gui.rotp_twoh.timeflow.thought"), x + 15, y + 2, w - 15, INK);
            click(x, y, w, 12, () -> {
                d.setThought(!d.thought());
                edited();
            });
            y += 15;
        }
        int footTop = foot(g, l, s, x, w);
        fields(g, s, x, y + 2, w, footTop - 4);
    }

    private static int headWidth() {
        int w = 0;
        for (String k : new String[] {"scope", "radius", "rate"}) {
            w = Math.max(w, TimeFlowDraw.width(Component.translatable("gui.rotp_twoh.timeflow." + k)));
        }
        return w + 5;
    }

    /** The scope chips, wrapped after the heading; a locked one shows the lock and says why on hover. */
    private int scopeRow(GuiGraphics g, TimeFlowDraft d, int x, int y, int w, int headW) {
        TimeFlowDraw.text(g, Component.translatable("gui.rotp_twoh.timeflow.scope"), x, y + 4, INK_SOFT);
        Scope[] scopes = {Scope.AREA, Scope.REALM, Scope.DIMENSION, Scope.UNIVERSE};
        int cx = x + headW;
        int cy = y;
        for (Scope sc : scopes) {
            Component label = Component.translatable(TimeFlowText.scopeKey(sc));
            boolean open = d.allowed(sc);
            int cw = TimeFlowDraw.width(label) + 8 + (open ? 0 : 9);
            if (cx + cw > x + w && cx > x + headW) {
                cx = x + headW;
                cy += CHIP_H + 2;
            }
            boolean over = hover(cx, cy, cw, CHIP_H);
            if (open) {
                boolean on = d.scope() == sc;
                TimeFlowDraw.filter(g, label, cx, cy, cw, CHIP_H, on, over);
                if (!on) {
                    click(cx, cy, cw, CHIP_H, () -> {
                        if (d.setScope(sc)) {
                            edited();
                        }
                    });
                }
            }
            else {
                TimeFlowDraw.lockedChoice(g, label, cx, cy, cw, CHIP_H);
                hover.zone(g, cx, cy, cw, CHIP_H, lockReason(sc, d.limits()));
            }
            cx += cw + 2;
        }
        return cy - y + CHIP_H;
    }

    /** With the parts the server counts, the absorbed ones: those he only carries open nothing here. */
    private static Component lockReason(Scope scope, TwohTimeFlow.Limits limits) {
        return Component.translatable(TimeFlowText.lockKey(scope, limits), limits.absorbedParts(), CorpsePower.PARTS);
    }

    private int radiusRow(GuiGraphics g, TimeFlowDraft d, int x, int y, int w, int headW) {
        TimeFlowDraw.text(g, Component.translatable("gui.rotp_twoh.timeflow.radius"), x, y + 4, INK_SOFT);
        int sx = x + headW;
        int sw = x + w - sx;
        int max = d.maxRadius();
        double frac = max > 1 ? (d.radius() - 1) / (double) (max - 1) : 1;
        // the field is laid out in chunks; the page speaks in blocks
        String label = Component.translatable("gui.rotp_twoh.timeflow.radius.value", d.radius() * 16).getString();
        boolean hot = hover(sx, y, sw, 16) || radiusDrag;
        TimeFlowDraw.slider(g, sx, y, sw, 16, frac, label, hot);
        radiusSlider = new int[] {sx, y, sw};
        click(sx, y, sw, 16, () -> {
            radiusDrag = true;
            radiusTo(mouseX);
        });
        y += 18;
        int side = TimeFlowText.side(d.radius());
        TimeFlowDraw.fitText(g, Component.translatable("gui.rotp_twoh.timeflow.radius.area", side * 16, side * 16), sx, y, sw,
                INK_SOFT);
        return y + 12;
    }

    private void radiusTo(double mx) {
        int[] s = radiusSlider;
        TimeFlowDraft d = TimeFlowClient.session().draft();
        if (s == null) {
            return;
        }
        double frac = Mth.clamp((mx - s[0] - 1) / Math.max(1, s[2] - 4), 0, 1);
        if (d.setRadius(1 + (int) Math.round(frac * (d.maxRadius() - 1)))) {
            TimeFlowClient.session().edited(TimeFlowClient.now());
        }
    }

    /** The rate: its value with the fine step, then the fixed stops. */
    private int rateRows(GuiGraphics g, TimeFlowDraft d, TwohTimeFlow.Limits limits, int x, int y, int w, int headW) {
        TimeFlowDraw.text(g, Component.translatable("gui.rotp_twoh.timeflow.rate"), x, y + 4, INK_SOFT);
        float m = d.multiplier();
        int vx = x + headW;
        boolean down = m - TimeFlowDraft.STEP >= d.lowest();
        boolean up = m + TimeFlowDraft.STEP <= limits.maximum();
        TimeFlowDraw.button(g, Component.literal("-"), vx, y + 2, 12, 12, down, down && hover(vx, y + 2, 12, 12));
        if (down) {
            click(vx, y + 2, 12, 12, () -> {
                if (d.step(-1)) {
                    edited();
                }
            });
        }
        Component value = Component.literal(TimeFlowText.rate(m));
        int valueW = Math.max(40, TimeFlowDraw.width(value) + 8);
        // a long value keeps clear of the + beside it, which stays where it is as he steps
        int valueX = Math.min((valueW - TimeFlowDraw.width(value) - 2) / 2, valueW - TimeFlowDraw.boldWidth(value) - 1);
        TimeFlowDraw.bold(g, value, vx + 14 + valueX, y + 4, valueW, INK);
        rateBox = new int[] {vx + 13, y, valueW, 16};
        int px = vx + 14 + valueW;
        TimeFlowDraw.button(g, Component.literal("+"), px, y + 2, 12, 12, up, up && hover(px, y + 2, 12, 12));
        if (up) {
            click(px, y + 2, 12, 12, () -> {
                if (d.step(1)) {
                    edited();
                }
            });
        }
        for (Switch each : d.realmSwitches()) {
            int cw = TimeFlowDraw.width(each.name()) + 8;
            if (px + 14 + cw > x + w) {
                // a long word in a narrow window
                y += 18;
            }
            int cx = x + w - cw;
            TimeFlowDraw.filter(g, each.name(), cx, y, cw, CHIP_H, each.on(), hover(cx, y, cw, CHIP_H));
            click(cx, y, cw, CHIP_H, () -> {
                d.turnRealmAnswer();
                edited();
            });
        }
        y += 18;
        int cx = x;
        if (d.offersStill()) {
            Component label = Component.translatable("gui.rotp_twoh.timeflow.still");
            int cw = TimeFlowDraw.width(label) + 8;
            cx = rateChip(g, d, label, 0F, m == 0F, cx, y, cw);
        }
        for (float stop : TimeFlowDraft.STOPS) {
            if (!d.offers(stop)) {
                continue;
            }
            Component label = Component.literal(TimeFlowText.rate(stop));
            int cw = TimeFlowDraw.width(label) + 8;
            if (cx + cw > x + w && cx > x) {
                cx = x;
                y += CHIP_H + 2;
            }
            cx = rateChip(g, d, label, stop, m == stop, cx, y, cw);
        }
        return y + CHIP_H + 3;
    }

    /** One rate chip at {@code cx}; returns where the next one starts. */
    private int rateChip(GuiGraphics g, TimeFlowDraft d, Component label, float rate, boolean on, int cx, int y, int cw) {
        TimeFlowDraw.filter(g, label, cx, y, cw, CHIP_H, on, hover(cx, y, cw, CHIP_H));
        if (!on) {
            click(cx, y, cw, CHIP_H, () -> {
                if (d.setMultiplier(rate)) {
                    edited();
                }
            });
        }
        return cx + cw + 2;
    }

    // ---------------------------------------------------------------------------------------------- his fields
    private void fields(GuiGraphics g, TimeFlowSession s, int x, int y, int w, int bottom) {
        List<TwohTimeFlow.ActiveRow> rows = s.fields();
        g.fill(x, y - 2, x + w, y - 1, LINE_SOFT);
        TimeFlowDraw.fold(g, x, y + 1, w, Component.translatable("gui.rotp_twoh.timeflow.fields"), rows.size());
        y += FOLD_H;
        int listTop = y;
        int listBottom = Math.max(listTop + 10, bottom);
        int rowW = w - PaperScroll.BAR_W - 3;
        long now = TimeFlowClient.now();
        g.enableScissor(x - TimeFlowDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - fieldScroll.offset();
        for (TwohTimeFlow.ActiveRow row : rows) {
            if (at + FIELD_H > listTop && at < listBottom) {
                fieldRow(g, s, row, x, at, rowW, listTop, listBottom, now);
            }
            at += FIELD_H;
        }
        g.disableScissor();
        list(g, fieldScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, Math.max(1, rows.size()) * FIELD_H,
                FIELD_H);
    }

    private void fieldRow(GuiGraphics g, TimeFlowSession s, TwohTimeFlow.ActiveRow row, int x, int y, int w, int top,
            int bottom, long now) {
        TimeFlowSpec spec = row.spec();
        boolean over = hover(x, y, w, FIELD_H - 1) && mouseY >= top && mouseY < bottom;
        TimeFlowDraw.rowBack(g, x - 2, y, w + 2, FIELD_H - 1, false, over);
        boolean stopping = s.stopping(row.id(), now);
        Component stop = Component.translatable(stopping ? "gui.rotp_twoh.timeflow.stopping" : "gui.rotp_twoh.timeflow.stop");
        int bw = TimeFlowDraw.buttonWidth(stop);
        int bx = x + w - bw;
        TimeFlowDraw.button(g, stop, bx, y + 3, bw, 16, !stopping, !stopping && hover(bx, y + 3, bw, 16));
        if (!stopping) {
            click(bx, y + 3, bw, 16, top, bottom, () -> {
                TimeFlowClient.stop(row.id());
                sound.run();
            });
        }
        Component head = TimeFlowText.summary(spec);
        TimeFlowDraw.fitText(g, head, x, y + 1, bx - x - 4, row.effective() ? INK : INK_SOFT);
        Component where = where(row);
        if (!row.effective()) {
            where = Component.translatable("gui.rotp_twoh.timeflow.field.paused_at", where);
        }
        TimeFlowDraw.fitText(g, where, x, y + 11, bx - x - 4, row.effective() ? INK_SOFT : ERROR);
        if (!hover(bx, y + 3, bw, 16)) {
            List<Component> lines = new ArrayList<>();
            if (spec.multiplier() > 1F) {
                lines.add(Component.translatable(spec.thoughtEnabled() ? "gui.rotp_twoh.timeflow.field.thought_on"
                        : "gui.rotp_twoh.timeflow.field.thought_off"));
            }
            lines.add(Component.translatable("gui.rotp_twoh.timeflow.field.edits", spec.types().size(),
                    spec.entities().size()));
            hover.zone(g, x, y, w, FIELD_H - 1, lines);
        }
    }

    private static Component where(TwohTimeFlow.ActiveRow row) {
        Component dimension = DimensionNames.of(row.dimension());
        return switch (row.spec().scope()) {
            case AREA -> Component.translatable("gui.rotp_twoh.timeflow.field.at_chunk", dimension,
                    row.chunkX() * 16 + 8, row.chunkZ() * 16 + 8);
            case DIMENSION -> dimension;
            case UNIVERSE -> Component.translatable("gui.rotp_twoh.timeflow.field.everywhere");
            case REALM -> Component.translatable("gui.rotp_twoh.timeflow.field.realm");
            case SERVER -> Component.literal("—");
        };
    }

    // ---------------------------------------------------------------------------------------------- the foot
    /** The quote, what became of the last write and the buttons, from the page's foot up; returns the foot's top. */
    private int foot(GuiGraphics g, PageLayout l, TimeFlowSession s, int x, int w) {
        TimeFlowDraft d = s.draft();
        int by = l.bottom() - 18;
        Component price = null;
        int priceColour = INK;
        Component band = null;
        TimeFlowDraft.Problem problem = d.problem();
        TimeFlowSession.Quote q = s.freshQuote();
        long souls = souls();
        if (problem == TimeFlowDraft.Problem.UNAVAILABLE) {
            band = Component.translatable("gui.rotp_twoh.timeflow.code.disabled");
        }
        else if (problem == TimeFlowDraft.Problem.NO_SCOPE) {
            band = Component.translatable("gui.rotp_twoh.timeflow.no_scope");
        }
        // x1 changes nothing and has no price: its row stays, empty, so that no row moves
        else if (problem == TimeFlowDraft.Problem.NO_CHANGE) {
            price = Component.empty();
        }
        else {
            if (q == null) {
                price = Component.translatable("gui.rotp_twoh.timeflow.pricing");
                priceColour = INK_FAINT;
            }
            else if (q.code() != Code.OK) {
                band = Component.translatableWithFallback(TimeFlowText.codeKey(q.code(), d.multiplier(), d.radius(),
                        d.scope(), d.limits()), q.code().name());
            }
            else if (q.souls() > souls) {
                price = Component.translatable("gui.rotp_twoh.page.price_short", OwText.souls(q.souls()),
                        OwText.souls(q.souls() - souls));
                priceColour = ERROR;
            }
            else {
                price = Component.translatable("gui.rotp_twoh.timeflow.price", OwText.souls(q.souls()), OwText.souls(souls));
            }
        }
        if (band == null) {
            band = refusal(s);
        }
        Component status = null;
        int statusColour = INK_SOFT;
        if (s.asked() == TimeFlowSession.Asked.WAITING) {
            status = Component.translatable("gui.rotp_twoh.timeflow.arming");
        }
        else if (s.asked() == TimeFlowSession.Asked.UNANSWERED) {
            status = Component.translatable("gui.rotp_twoh.timeflow.unanswered");
            statusColour = ERROR;
        }
        // the buttons' row: Write, Defaults, and Aim the area while an area can be written; Aim goes above when the
        // row is too narrow for it
        boolean can = canWrite(s);
        Component busy = OwState.busy();
        Component write = Component.translatable("gui.rotp_twoh.timeflow.arm");
        int aw = Math.max(44, TimeFlowDraw.buttonWidth(write));
        Component reset = Component.translatable("gui.rotp_twoh.timeflow.defaults");
        int rw = Math.max(44, TimeFlowDraw.buttonWidth(reset));
        int rx = x + aw + 3;
        boolean aimShown = d.allowed(Scope.AREA) && TimeFlowAim.channel();
        Component aimLabel = Component.translatable("gui.rotp_twoh.timeflow.aim");
        int mw = Math.max(44, TimeFlowDraw.buttonWidth(aimLabel));
        int mx = rx + rw + 3;
        int my = by;
        if (aimShown && mx + mw > x + w) {
            mx = x;
            my = by - 20;
        }
        int y = aimShown && my != by ? my - 3 : by - 3;
        if (status != null) {
            int sh = TimeFlowDraw.bandHeight(status, w);
            y -= sh;
            TimeFlowDraw.wrap(g, status, x, y + 1, w, statusColour, y + sh + 10);
        }
        if (band != null) {
            int bh = TimeFlowDraw.bandHeight(band, w);
            y -= bh;
            TimeFlowDraw.band(g, x, y, w, band, PaperKit.Glyph.LOCK, ERROR, INK);
        }
        if (price != null) {
            y -= 10;
            TimeFlowDraw.fitText(g, price, x, y, w, priceColour);
        }
        TimeFlowDraw.button(g, write, x, by, aw, 18, can, can && hover(x, by, aw, 18));
        if (can) {
            click(x, by, aw, 18, () -> ask(Purpose.WRITE));
        }
        hover.zone(g, x, by, aw, 18, busy);
        if (rx + rw <= x + w) {
            TimeFlowDraw.button(g, reset, rx, by, rw, 18, true, hover(rx, by, rw, 18));
            click(rx, by, rw, 18, () -> {
                d.reset();
                edited();
            });
        }
        if (aimShown && mx + mw <= x + w) {
            boolean aim = can && TimeFlowAim.available();
            TimeFlowDraw.button(g, aimLabel, mx, my, mw, 18, aim, aim && hover(mx, my, mw, 18));
            if (aim) {
                click(mx, my, mw, 18, () -> ask(Purpose.AIM));
            }
            hover.zone(g, mx, my, mw, 18, busy);
        }
        return y;
    }

    private static long souls() {
        OwModel.Page page = OwState.page();
        return page != null ? page.souls() : 0;
    }

    private static boolean canWrite(TimeFlowSession s) {
        return s.canWrite(souls()) && TimeFlowClient.channel() && OwState.busy() == null;
    }

    /** Why the server did not take the last write of these settings: their own refusal, else its answer to the write. */
    @Nullable
    private static Component refusal(TimeFlowSession s) {
        Code code = s.refusal();
        if (code == null) {
            return null;
        }
        TimeFlowDraft d = s.draft();
        if (code != Code.OK) {
            return Component.translatableWithFallback(TimeFlowText.codeKey(code, d.multiplier(), d.radius(), d.scope(),
                    d.limits()), code.name());
        }
        WriteReceipts.Line told = WriteReceipts.lineFor(OwState.receiptsSince(s.askedAt()), TargetKind.WORLD, -1, opIndex());
        Component why = told != null ? OwFeedback.line(List.of(told.result())) : null;
        return why != null ? why : Component.translatable("message.rotp_twoh.overwrite.charge_running");
    }

    private static int opIndex() {
        for (OwModel.OpDef op : OwState.defs().ops()) {
            if (TimeFlowClient.OP.equals(op.id())) {
                return op.index();
            }
        }
        return -1;
    }

    private void ask(Purpose purpose) {
        TimeFlowSession.Request request = TimeFlowClient.session().ask(purpose, TimeFlowClient.now(), souls());
        if (request != null) {
            TimeFlowClient.send(request);
            sound.run();
        }
    }

    // ---------------------------------------------------------------------------------------------- input
    public boolean click(double mx, double my) {
        if (search != null && search.visible && search.isMouseOver(mx, my)) {
            return false;
        }
        if (search != null && search.isFocused()) {
            search.setFocused(false);
        }
        for (Object[] bar : bars) {
            PaperScroll scroll = (PaperScroll) bar[0];
            int[] r = (int[]) bar[1];
            if (scroll.scrolls() && mx >= r[2] - 1 && mx < r[2] + PaperScroll.BAR_W + 1 && my >= r[1] && my < r[3]) {
                scroll.press(my, r[4]);
                dragging = scroll.dragging() ? scroll : null;
                return true;
            }
        }
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3] && my >= b[4] && my < b[5]) {
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    public boolean drag(double mx, double my) {
        if (dragging != null) {
            dragging.drag(my);
            return true;
        }
        if (radiusDrag) {
            radiusTo(mx);
            return true;
        }
        return false;
    }

    public boolean release() {
        if (dragging != null) {
            dragging.release();
            dragging = null;
            return true;
        }
        if (radiusDrag) {
            radiusDrag = false;
            sound.run();
            return true;
        }
        return false;
    }

    public boolean scroll(double mx, double my, double amount) {
        TimeFlowDraft d = TimeFlowClient.session().draft();
        int[] r = radiusSlider;
        if (r != null && amount != 0 && mx >= r[0] && my >= r[1] && mx < r[0] + r[2] && my < r[1] + 16) {
            if (d.setRadius(d.radius() + (amount > 0 ? 1 : -1))) {
                TimeFlowClient.session().edited(TimeFlowClient.now());
            }
            return true;
        }
        int[] v = rateBox;
        if (v != null && amount != 0 && mx >= v[0] && my >= v[1] && mx < v[0] + v[2] && my < v[1] + v[3]) {
            if (d.step(amount > 0 ? 1 : -1)) {
                TimeFlowClient.session().edited(TimeFlowClient.now());
            }
            return true;
        }
        for (Object[] bar : bars) {
            PaperScroll scroll = (PaperScroll) bar[0];
            int[] b = (int[]) bar[1];
            if (mx >= b[0] && mx < b[2] + 2 && my >= b[1] && my < b[3]) {
                scroll.wheel(amount, b[4]);
                return true;
            }
        }
        return false;
    }

    /** The paging keys move the list under the pointer, else the left list. */
    public boolean key(int key) {
        PaperScroll target = leftScroll;
        int rowH = ROW_H;
        for (Object[] bar : bars) {
            int[] b = (int[]) bar[1];
            if (mouseX >= b[0] && mouseX < b[2] + 2 && mouseY >= b[1] && mouseY < b[3]) {
                target = (PaperScroll) bar[0];
                rowH = b[4];
            }
        }
        switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> target.page(-1, rowH);
            case GLFW.GLFW_KEY_PAGE_DOWN -> target.page(1, rowH);
            case GLFW.GLFW_KEY_HOME -> target.home();
            case GLFW.GLFW_KEY_END -> target.end();
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Enter writes the draft when nothing stops it. */
    public boolean enter() {
        if (!canWrite(TimeFlowClient.session())) {
            return false;
        }
        ask(Purpose.WRITE);
        return true;
    }
}
