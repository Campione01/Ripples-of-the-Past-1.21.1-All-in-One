package rotp.addons.twoh.client.overwrite.timeflow;

import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.INK;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.LINE_SOFT;
import static rotp.addons.twoh.client.overwrite.timeflow.TimeFlowDraw.PENDING;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.hud.SoulHud;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.page.PageHover;
import rotp.addons.twoh.client.overwrite.page.PageLayout;
import rotp.addons.twoh.client.overwrite.page.PaperScroll;
import rotp.addons.twoh.client.overwrite.page.SearchQuery;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * The Truth Page's Time Flow tab (ADDENDUM-62 A), in the page's paper style; it draws both pages and takes its own
 * input, as the World tab does. Left: who the flow touches, by kind or by being, searchable, with the default rows on
 * top (speeding up spares players, slowing down spares the caster) and a tick per row; each table holds up to 64
 * choices. Right: the scope (limited by what the server allows him), the radius in chunks for an area, the rate (fixed
 * stops and a fine step, as ×N and how much faster or slower), the thought toggle above 1x, his flows in force with a
 * Stop on each, and at the foot the server's quote and Arm. Controls stay local until Arm or Stop; previews are asked
 * of the server as the edits rest (TimeFlowSession).
 */
public final class TimeFlowTab {
    /** The tab's icon in the page's tab column. */
    public static final ResourceLocation TAB_ICON = TimeFlowDraw.sprite("overwrite/tab/time_flow");

    private static final int ROW_H = 18;
    /** A row whose name takes two lines (no list row is cut with dots at 640 x 400). */
    private static final int ROW_H2 = ROW_H + 10;
    private static final int FIELD_H = 22;
    private static final int FOLD_H = 13;
    private static final int NOTE_H = 12;
    private static final int CHIP_H = 16;

    private enum Mode { KINDS, BEINGS }

    private final Runnable sound;
    private Mode mode = Mode.KINDS;
    /** Whether he opened the other kinds (not creatures) at the list's end. */
    private boolean othersOpen;
    private String query = "";
    @Nullable
    private PaperKit.Field search;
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

    public TimeFlowTab(PageHover hover, Runnable sound) {
        this.hover = hover;
        this.sound = sound;
    }

    // ---------------------------------------------------------------------------------------------- the page's calls
    /** The search box joins the screen's widgets, hidden until the tab is shown. */
    public void initFields(Font font, Consumer<PaperKit.Field> add) {
        search = new PaperKit.Field(font, Component.translatable("gui.rotp_twoh.timeflow.search"));
        search.setMaxLength(80);
        search.setHint(Component.translatable("gui.rotp_twoh.timeflow.search.hint").withColor(INK_FAINT & 0xFFFFFF));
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
    }

    /** Each tick while the tab is shown: previews go out as the edits rest; an unanswered arming says so. */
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
        TimeFlowDraw.wrap(g, Component.translatable("gui.rotp_twoh.timeflow.what"), l.rightX(), l.top() + 2,
                l.rightW(), INK_SOFT, l.bottom());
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
            search.place(x, y, w - 20, PaperKit.CONTROL_HEIGHT);
            search.render(g, mouseX, mouseY, partialTick);
        }
        boolean canClear = !query.isEmpty();
        TimeFlowDraw.button(g, Component.empty(), x + w - 18, y, 18, 18, canClear, canClear && hover(x + w - 18, y, 18, 18));
        TimeFlowDraw.cross(g, x + w - 13, y + 5, canClear && hover(x + w - 18, y, 18, 18));
        if (canClear) {
            click(x + w - 18, y, 18, 18, () -> {
                if (search != null) {
                    search.setValue("");
                }
                sound.run();
            });
        }
        y += 21;
        Component rule = Component.translatable(d.speedsUp() ? "gui.rotp_twoh.timeflow.default.faster"
                : "gui.rotp_twoh.timeflow.default.slower");
        y += TimeFlowDraw.wrap(g, rule, x, y, w, INK_SOFT, y + 20) + 3;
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
        // a kind the table names that this client does not know (another side's mod) still shows, and can be undone
        TimeFlowKinds.Sections parts = TimeFlowKinds.sections(TimeFlowKinds.all(), d.kinds().keySet(), d.speedsUp(), q,
                othersOpen);
        int at = y;
        if (!parts.edited().isEmpty()) {
            at = fold(g, x, at, w, Component.translatable("gui.rotp_twoh.timeflow.list.edited"), parts.edited().size());
            for (TimeFlowKinds.Kind k : parts.edited()) {
                at = kindRow(g, d, k, x, at, w, top, bottom);
            }
        }
        if (!parts.pinned().isEmpty()) {
            at = fold(g, x, at, w, Component.translatable("gui.rotp_twoh.timeflow.list.defaults"), -1);
            for (TimeFlowKinds.Kind k : parts.pinned()) {
                at = kindRow(g, d, k, x, at, w, top, bottom);
            }
        }
        at = fold(g, x, at, w, Component.translatable("gui.rotp_twoh.timeflow.list.creatures"),
                parts.creatures().size());
        if (parts.creatures().isEmpty() && parts.others().isEmpty() && parts.edited().isEmpty()
                && parts.pinned().isEmpty()) {
            TimeFlowDraw.text(g, Component.translatable("gui.rotp_twoh.page.search.no_match"), x + 11, at + 2, INK_SOFT);
            at += 14;
        }
        at = kindList(g, d, parts.creatures(), x, at, w, top, bottom);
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
        return open ? kindList(g, d, parts.others(), x, at, w, top, bottom) : at;
    }

    private int kindList(GuiGraphics g, TimeFlowDraft d, List<TimeFlowKinds.Kind> kinds, int x, int at, int w, int top,
            int bottom) {
        for (TimeFlowKinds.Kind k : kinds) {
            int h = kindHeight(d, k, w);
            if (at + h > top && at < bottom) {
                kindRow(g, d, k, x, at, w, top, bottom);
            }
            at += h;
        }
        return at;
    }

    private static int kindHeight(TimeFlowDraft d, TimeFlowKinds.Kind k, int w) {
        boolean edited = d.kindVerdict(k.id()).source() == TimeFlowDraft.Source.KIND;
        return rowHeight(k.name(), nameRoom(w, edited));
    }

    /** The room a row's name has: the row less its icon, its state cells and, when his own, the undo cross. */
    private static int nameRoom(int w, boolean undo) {
        return w - cellsWidth() - 20 - (undo ? 14 : 4);
    }

    private static int rowHeight(Component name, int room) {
        return TimeFlowDraw.width(name) <= room ? ROW_H : ROW_H2;
    }

    private static void rowName(GuiGraphics g, Component name, int x, int y, int room, int h, int colour) {
        if (h == ROW_H) {
            TimeFlowDraw.fitText(g, name, x, y + 5, room, colour);
        }
        else {
            TimeFlowDraw.twoLines(g, name, x, y + 4, room, colour);
        }
    }

    private int kindRow(GuiGraphics g, TimeFlowDraft d, TimeFlowKinds.Kind k, int x, int y, int w, int top, int bottom) {
        TimeFlowDraft.Verdict v = d.kindVerdict(k.id());
        int h = kindHeight(d, k, w);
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
            hover.zone(g, x, y, w, h - 1, Component.literal(k.id().toString()), why(v, null));
        }
        click(x, y, w - (edited ? cell + 11 : 0), h - 1, top, bottom, () -> {
            d.setKind(k.id(), !v.affected());
            edited();
        });
        return y + h;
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
        return cellsWidth();
    }

    private static int cellsWidth() {
        int affected = TimeFlowDraw.width(Component.translatable("gui.rotp_twoh.timeflow.affected"));
        int exempt = TimeFlowDraw.width(Component.translatable("gui.rotp_twoh.timeflow.exempt"));
        return TimeFlowDraw.BOX + 3 + Math.max(affected, exempt);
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

    /** Why a row is as it is: the default, his choice, or its kind's (named). */
    private static Component why(TimeFlowDraft.Verdict v, @Nullable Component kind) {
        String state = v.affected() ? "affected" : "exempt";
        return switch (v.source()) {
            case DEFAULT -> Component.translatable("gui.rotp_twoh.timeflow.why.default." + state);
            case BEING -> Component.translatable("gui.rotp_twoh.timeflow.why.own." + state);
            case KIND -> kind != null ? Component.translatable("gui.rotp_twoh.timeflow.why.kind." + state, kind)
                    : Component.translatable("gui.rotp_twoh.timeflow.why.own." + state);
        };
    }

    private int beingRows(GuiGraphics g, TimeFlowDraft d, int x, int y, int w, int top, int bottom) {
        List<TimeFlowBeings.Being> rows = TimeFlowBeings.rows(d.beings().keySet(), SearchQuery.parse(query));
        UUID caster = casterId();
        int at = y;
        TimeFlowBeings.Origin section = null;
        if (rows.isEmpty()) {
            TimeFlowDraw.text(g, Component.translatable("gui.rotp_twoh.page.search.no_match"), x + 11, at + 2, INK_SOFT);
            return at + 14;
        }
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
            if (b.origin() == TimeFlowBeings.Origin.YOU) {
                // his Stand has no row: it follows his own rate and exemption (the server's rule)
                TimeFlowDraw.fitText(g, Component.translatable("gui.rotp_twoh.timeflow.stand_follows"), x + 20, at + 1,
                        w - 20, INK_SOFT);
                at += NOTE_H;
            }
        }
        return at;
    }

    private static Component beingName(TimeFlowBeings.Being b) {
        return b.origin() == TimeFlowBeings.Origin.YOU
                ? Component.translatable("gui.rotp_twoh.timeflow.being.you", b.name()) : b.name();
    }

    private static int beingHeight(TimeFlowDraft d, TimeFlowBeings.Being b, UUID caster, int w) {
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
            hover.zone(g, x, y, w, h - 1, why(v, TimeFlowKinds.name(b.type())));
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
            hover.zone(g, x, y, w, 12, Component.translatable("gui.rotp_twoh.timeflow.thought.desc",
                    TimeFlowText.rate(1F / d.multiplier())));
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
                hover.zone(g, cx, cy, cw, CHIP_H, Component.translatable(TimeFlowText.scopeKey(sc) + ".desc"));
            }
            else {
                TimeFlowDraw.lockedChoice(g, label, cx, cy, cw, CHIP_H);
                hover.zone(g, cx, cy, cw, CHIP_H, lockReason(sc, d.limits()));
            }
            cx += cw + 2;
        }
        return cy - y + CHIP_H;
    }

    private static Component lockReason(Scope scope, TwohTimeFlow.Limits limits) {
        if (!limits.available()) {
            return Component.translatable("gui.rotp_twoh.timeflow.code.disabled");
        }
        return switch (scope) {
            case REALM -> Component.translatable("gui.rotp_twoh.timeflow.lock.realm");
            case DIMENSION, UNIVERSE -> CorpsePower.parts() < CorpsePower.PARTS && SoulHud.corpseOnServer()
                    ? Component.translatable("gui.rotp_twoh.timeflow.lock.all_nine", CorpsePower.parts(), CorpsePower.PARTS)
                    : Component.translatable("gui.rotp_twoh.timeflow.lock.not_here");
            default -> Component.translatable("gui.rotp_twoh.timeflow.lock.not_here");
        };
    }

    private int radiusRow(GuiGraphics g, TimeFlowDraft d, int x, int y, int w, int headW) {
        TimeFlowDraw.text(g, Component.translatable("gui.rotp_twoh.timeflow.radius"), x, y + 4, INK_SOFT);
        int sx = x + headW;
        int sw = x + w - sx;
        int max = d.maxRadius();
        double frac = max > 1 ? (d.radius() - 1) / (double) (max - 1) : 1;
        String label = Component.translatable("gui.rotp_twoh.timeflow.radius.value", d.radius()).getString();
        boolean hot = hover(sx, y, sw, 16) || radiusDrag;
        TimeFlowDraw.slider(g, sx, y, sw, 16, frac, label, hot);
        radiusSlider = new int[] {sx, y, sw};
        click(sx, y, sw, 16, () -> {
            radiusDrag = true;
            radiusTo(mouseX);
        });
        y += 18;
        int side = TimeFlowText.side(d.radius());
        Component line = Component.translatable("gui.rotp_twoh.timeflow.radius.area", side, side, max);
        if (CorpsePower.parts() < CorpsePower.PARTS && SoulHud.corpseOnServer()) {
            line = line.copy().append(Component.translatable("gui.rotp_twoh.timeflow.radius.grows", CorpsePower.parts(),
                    CorpsePower.PARTS));
        }
        TimeFlowDraw.fitText(g, line, sx, y, sw, INK_SOFT);
        hover.zone(g, sx, y - 1, sw, 10, Component.translatable("gui.rotp_twoh.timeflow.radius.desc"));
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

    /** The rate: its value with the fine step, the fixed stops, then what it means. */
    private int rateRows(GuiGraphics g, TimeFlowDraft d, TwohTimeFlow.Limits limits, int x, int y, int w, int headW) {
        TimeFlowDraw.text(g, Component.translatable("gui.rotp_twoh.timeflow.rate"), x, y + 4, INK_SOFT);
        float m = d.multiplier();
        int vx = x + headW;
        boolean down = m - TimeFlowDraft.STEP >= Math.max(limits.minimum(), TimeFlowSpec.MIN_MULTIPLIER);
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
        TimeFlowDraw.bold(g, value, vx + 14 + (valueW - TimeFlowDraw.width(value) - 2) / 2, y + 4, valueW, INK);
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
        hover.zone(g, vx, y, px + 12 - vx, 16, Component.translatable("gui.rotp_twoh.timeflow.rate.desc",
                TimeFlowText.rate(TimeFlowDraft.STEP), TimeFlowText.rate(Math.max(limits.minimum(),
                        TimeFlowSpec.MIN_MULTIPLIER)), TimeFlowText.rate(limits.maximum())));
        y += 18;
        int cx = x;
        for (float stop : TimeFlowDraft.STOPS) {
            if (!d.offers(stop)) {
                continue;
            }
            Component label = Component.literal(TimeFlowText.rate(stop));
            int cw = TimeFlowDraw.width(label) + 8;
            if (cx + cw > x + w) {
                break;
            }
            boolean on = m == stop;
            TimeFlowDraw.filter(g, label, cx, y, cw, CHIP_H, on, hover(cx, y, cw, CHIP_H));
            if (!on) {
                click(cx, y, cw, CHIP_H, () -> {
                    if (d.setMultiplier(stop)) {
                        edited();
                    }
                });
            }
            cx += cw + 2;
        }
        y += CHIP_H + 3;
        TimeFlowDraw.fitText(g, meaningOf(m), x, y, w, m == 1F ? ERROR : INK);
        return y + 13;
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
        if (rows.isEmpty()) {
            TimeFlowDraw.wrap(g, Component.translatable("gui.rotp_twoh.timeflow.fields.none"), x + 11, at + 1,
                    rowW - 11, INK_SOFT, listBottom);
        }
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
        Component head = summary(spec);
        TimeFlowDraw.fitText(g, head, x, y + 1, bx - x - 4, row.effective() ? INK : INK_SOFT);
        Component where = where(row);
        if (!row.effective()) {
            where = Component.translatable("gui.rotp_twoh.timeflow.field.paused_at", where);
        }
        TimeFlowDraw.fitText(g, where, x, y + 11, bx - x - 4, row.effective() ? INK_SOFT : ERROR);
        if (!hover(bx, y + 3, bw, 16)) {
            List<Component> lines = new ArrayList<>();
            lines.add(meaningOf(spec.multiplier()));
            if (spec.multiplier() > 1F) {
                lines.add(Component.translatable(spec.thoughtEnabled() ? "gui.rotp_twoh.timeflow.field.thought_on"
                        : "gui.rotp_twoh.timeflow.field.thought_off"));
            }
            lines.add(Component.translatable("gui.rotp_twoh.timeflow.field.edits", spec.types().size(),
                    spec.entities().size()));
            if (!row.effective()) {
                lines.add(Component.translatable("gui.rotp_twoh.timeflow.field.paused"));
            }
            hover.zone(g, x, y, w, FIELD_H - 1, lines);
        }
    }

    /** "Area 3 · ×2", "My Heaven · ×1/2", "Universe · ×4". */
    static Component summary(TimeFlowSpec spec) {
        Component scope = spec.scope() == Scope.AREA
                ? Component.translatable("gui.rotp_twoh.timeflow.scope.area_r", spec.radiusChunks())
                : Component.translatable(TimeFlowText.scopeKey(spec.scope()));
        return Component.translatable("gui.rotp_twoh.timeflow.field.line", scope, TimeFlowText.rate(spec.multiplier()));
    }

    private static Component meaningOf(float m) {
        return m > 1F ? Component.translatable("gui.rotp_twoh.timeflow.faster", TimeFlowText.amount(m))
                : m < 1F ? Component.translatable("gui.rotp_twoh.timeflow.slower", TimeFlowText.amount(m))
                : Component.translatable("gui.rotp_twoh.timeflow.unchanged");
    }

    private static Component where(TwohTimeFlow.ActiveRow row) {
        Component dimension = rotp.addons.twoh.client.overwrite.DimensionNames.of(row.dimension());
        return switch (row.spec().scope()) {
            case AREA -> Component.translatable("gui.rotp_twoh.timeflow.field.at_chunk", dimension, row.chunkX(),
                    row.chunkZ());
            case DIMENSION -> dimension;
            case UNIVERSE -> Component.translatable("gui.rotp_twoh.timeflow.field.everywhere");
            case REALM -> Component.translatable("gui.rotp_twoh.timeflow.field.realm");
            case SERVER -> Component.literal("—");
        };
    }

    // ---------------------------------------------------------------------------------------------- the foot
    /** The quote, the arming's state and the buttons, from the page's foot up; returns the foot's top. */
    private int foot(GuiGraphics g, PageLayout l, TimeFlowSession s, int x, int w) {
        TimeFlowDraft d = s.draft();
        int by = l.bottom() - 18;
        List<Component> lines = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        Component band = null;
        int bandColour = ERROR;
        TimeFlowDraft.Problem problem = d.problem();
        TimeFlowSession.Quote q = s.freshQuote();
        long souls = OwState.page() != null ? OwState.page().souls() : 0;
        if (problem == TimeFlowDraft.Problem.UNAVAILABLE) {
            band = Component.translatable("gui.rotp_twoh.timeflow.code.disabled");
        }
        else if (problem == TimeFlowDraft.Problem.NO_SCOPE) {
            band = Component.translatable("gui.rotp_twoh.timeflow.no_scope");
        }
        else if (problem == TimeFlowDraft.Problem.NO_CHANGE) {
            band = Component.translatable("gui.rotp_twoh.timeflow.unchanged.note");
            bandColour = INK_SOFT;
        }
        else if (q == null) {
            lines.add(Component.translatable("gui.rotp_twoh.timeflow.pricing"));
            colours.add(INK_FAINT);
        }
        else if (q.code() != Code.OK) {
            band = Component.translatableWithFallback(TimeFlowText.codeKey(q.code(), d.multiplier(), d.radius(), d.scope(),
                    d.limits()), q.code().name());
        }
        else {
            boolean realm = q.request().scope() == Scope.REALM;
            boolean short_ = q.souls() > souls;
            lines.add(Component.translatable(realm ? "gui.rotp_twoh.timeflow.price.realm" : "gui.rotp_twoh.timeflow.price",
                    OwText.souls(q.souls()), OwText.souls(souls)));
            colours.add(short_ ? ERROR : INK);
            if (q.ritualTicks() > 0) {
                lines.add(Component.translatable("gui.rotp_twoh.page.charge", TimeFlowText.seconds(q.ritualTicks())));
                colours.add(INK_SOFT);
            }
        }
        Code refusal = s.refusal();
        if (refusal != null && band == null && refusal != Code.OK) {
            band = Component.translatableWithFallback(TimeFlowText.codeKey(refusal, d.multiplier(), d.radius(), d.scope(),
                    d.limits()), refusal.name());
        }
        // the arming's own line
        Component status = null;
        int statusColour = INK;
        PaperKit.Glyph glyph = null;
        TimeFlowSpec held = s.serverArmed();
        switch (s.arm()) {
            case ARMING -> {
                status = Component.translatable("gui.rotp_twoh.timeflow.arming");
                statusColour = INK_SOFT;
            }
            case UNANSWERED -> {
                status = Component.translatable("gui.rotp_twoh.timeflow.unanswered");
                statusColour = ERROR;
            }
            default -> {
                if (s.armedNow()) {
                    status = Component.translatable("gui.rotp_twoh.timeflow.armed");
                    glyph = PaperKit.Glyph.CHECK;
                }
                else if (held != null) {
                    status = Component.translatable("gui.rotp_twoh.timeflow.armed_earlier", summary(held));
                    statusColour = PENDING;
                }
            }
        }
        if (status == null && s.carried()) {
            status = Component.translatable("gui.rotp_twoh.timeflow.carried");
            statusColour = INK_SOFT;
        }
        if (status == null && held == null && replacesWorldRule()) {
            status = Component.translatable("gui.rotp_twoh.timeflow.replaces_rule");
            statusColour = INK_SOFT;
        }
        int y = by - 3;
        if (status != null) {
            int sh = TimeFlowDraw.bandHeight(status, w);
            y -= sh;
            if (glyph != null) {
                TimeFlowDraw.band(g, x, y, w, status, glyph, INK, INK);
            }
            else {
                TimeFlowDraw.wrap(g, status, x, y + 1, w, statusColour, y + sh + 10);
            }
        }
        if (band != null) {
            int bh = TimeFlowDraw.bandHeight(band, w);
            y -= bh;
            TimeFlowDraw.band(g, x, y, w, band, PaperKit.Glyph.LOCK, bandColour == ERROR ? ERROR : INK_SOFT,
                    bandColour == ERROR ? INK : INK_SOFT);
        }
        for (int i = lines.size() - 1; i >= 0; i--) {
            y -= 10;
            TimeFlowDraw.fitText(g, lines.get(i), x, y, w, colours.get(i));
        }
        // the buttons
        boolean can = s.canArm() && TimeFlowClient.channel();
        Component armLabel = Component.translatable(held != null && !s.armedNow() ? "gui.rotp_twoh.timeflow.arm_instead"
                : "gui.rotp_twoh.timeflow.arm");
        int aw = Math.max(44, TimeFlowDraw.buttonWidth(armLabel));
        TimeFlowDraw.button(g, armLabel, x, by, aw, 18, can, can && hover(x, by, aw, 18));
        if (can) {
            click(x, by, aw, 18, this::arm);
        }
        else if (s.armedNow()) {
            hover.zone(g, x, by, aw, 18, Component.translatable("gui.rotp_twoh.timeflow.armed.desc"));
        }
        Component reset = Component.translatable("gui.rotp_twoh.timeflow.defaults");
        int rw = Math.max(44, TimeFlowDraw.buttonWidth(reset));
        int rx = x + aw + 3;
        if (rx + rw <= x + w) {
            TimeFlowDraw.button(g, reset, rx, by, rw, 18, true, hover(rx, by, rw, 18));
            click(rx, by, rw, 18, () -> {
                d.reset();
                edited();
            });
        }
        return y;
    }

    /** A world rule of the World tab waits on the same world slot: arming the flow replaces it (the server's rule). */
    private static boolean replacesWorldRule() {
        OwModel.Page page = OwState.page();
        if (page == null) {
            return false;
        }
        for (OwModel.Assignment a : page.assignments()) {
            if (a.target() == OwCodes.TargetKind.WORLD) {
                return true;
            }
        }
        return false;
    }

    private void arm() {
        TimeFlowSession s = TimeFlowClient.session();
        TimeFlowSession.Request request = s.arm(TimeFlowClient.now());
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

    /** Enter arms the draft when nothing stops it. */
    public boolean enter() {
        if (!TimeFlowClient.session().canArm() || !TimeFlowClient.channel()) {
            return false;
        }
        arm();
        return true;
    }
}
