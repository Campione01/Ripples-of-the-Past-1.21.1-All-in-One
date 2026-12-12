package rotp.addons.d4c.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import rotp.addons.d4c.D4CCorpseAdminPayloads;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Result;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Row;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Snapshot;
import rotp.addons.d4c.D4CCorpseAdminPayloads.Summary;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.ScrollPaging;
import rotp.core.config.client.screen.PaperKit;

/**
 * The Saint's Corpse registry, a page of the JoJo menu's Settings (MIH-UI design, corpse-admin-ui v3): the parts on
 * the left in the server's order, ten ordinary parts and the complete corpse, each with its quota and, for an operator
 * of level 4, its limit between − and +; the chosen part's instances on the right, a page at a time. Everything shown
 * is the server's last answer ({@link D4CCorpseAdminView}).
 */
public final class D4CCorpseAdminScreen extends Screen implements IJojoMenuScreen {
    static final String KEY = D4CCorpseAdminPayloads.SCREEN_KEY;
    private static final int MAX_WIDTH = 480;
    private static final int MAX_HEIGHT = 380;
    private static final int SIDE_TABS = 60;
    private static final int HEADER = 33;
    private static final int FOOTER = 26;
    private static final int COLUMN_HEAD = 14;
    private static final int PART_ROW = 22;
    private static final int INSTANCE_ROW = 24;
    private static final int PAGER = 22;
    private static final int STEP = 11;
    private static final int BOX = 22;

    private final Tab tab;
    private final D4CCorpseAdminView view;
    private int windowWidth = DEFAULT_WIDTH;
    private int windowHeight = DEFAULT_HEIGHT;
    private int partsScroll;
    private int rowsScroll;
    private PaperKit.Action refresh;
    private PaperKit.Action apply;
    private PaperKit.Action done;
    private PaperKit.Action previous;
    private PaperKit.Action next;
    @Nullable
    private ScrollDrag scrollDrag;
    @Nullable
    private List<Component> tooltip;

    public D4CCorpseAdminScreen(Tab tab, D4CCorpseAdminView view) {
        super(Component.translatable(KEY + "title"));
        this.tab = tab;
        this.view = view;
    }

    @Override
    public TabCategory getTabCategory() {
        return JojoMenuTabs.CATEGORY_SETTINGS;
    }

    @Override
    public Tab getTab() {
        return tab;
    }

    @Override
    public int getWindowX(Screen screen) {
        return (screen.width - windowWidth) / 2;
    }

    @Override
    public int getWindowY(Screen screen) {
        return (screen.height - windowHeight) / 2;
    }

    @Override
    public int getWindowWidth() {
        return windowWidth;
    }

    @Override
    public int getWindowHeight() {
        return windowHeight;
    }

    private int left() {
        return getWindowX(this);
    }

    private int top() {
        return getWindowY(this);
    }

    private int partsWidth() {
        return Mth.clamp(windowWidth * 2 / 5, 150, 200);
    }

    private int listTop() {
        return top() + HEADER + COLUMN_HEAD;
    }

    private int listBottom() {
        return top() + windowHeight - FOOTER - 2;
    }

    private int rowsLeft() {
        return left() + 8 + partsWidth() + 6;
    }

    private int rowsRight() {
        return left() + windowWidth - 8;
    }

    private int rowsBottom() {
        return listBottom() - PAGER;
    }

    private int partsRight() {
        return left() + 8 + partsWidth();
    }

    @Override
    protected void init() {
        // the same window as the core's settings pages, so the tabs stay where they were
        windowWidth = Math.max(300, Math.min(MAX_WIDTH, width - SIDE_TABS));
        windowHeight = Math.max(200, Math.min(MAX_HEIGHT, height - 8));
        int x = left();
        int buttonY = top() + windowHeight - FOOTER + 5;
        int h = PaperKit.CONTROL_HEIGHT;
        Component refreshText = Component.translatable(KEY + "refresh");
        refresh = addRenderableWidget(new PaperKit.Action(x + 9, buttonY, Math.max(50, font.width(refreshText) + 16), h,
                refreshText, view::refresh));
        int doneWidth = Math.max(50, font.width(CommonComponents.GUI_DONE) + 16);
        done = addRenderableWidget(new PaperKit.Action(x + windowWidth - 9 - doneWidth, buttonY, doneWidth, h,
                CommonComponents.GUI_DONE, this::onClose));
        Component applyText = Component.translatable(KEY + "apply");
        int applyWidth = Math.max(50, font.width(applyText) + 16);
        apply = addRenderableWidget(new PaperKit.Action(x + windowWidth - 9 - doneWidth - 4 - applyWidth, buttonY,
                applyWidth, h, applyText, view::apply));
        int pagerY = rowsBottom() + 3;
        Component previousText = Component.translatable(KEY + "previous_page");
        Component nextText = Component.translatable(KEY + "next_page");
        previous = addRenderableWidget(new PaperKit.Action(rowsLeft(), pagerY, Math.max(40, font.width(previousText) + 12),
                h, previousText, () -> turnPage(-1)));
        int nextWidth = Math.max(40, font.width(nextText) + 12);
        next = addRenderableWidget(new PaperKit.Action(rowsRight() - nextWidth, pagerY, nextWidth, h, nextText,
                () -> turnPage(1)));
        scrollDrag = null;
        view.open();
        updateControls();
    }

    private int page() {
        Snapshot s = view.snapshot();
        return s != null ? s.page() : 1;
    }

    @Override
    public void tick() {
        updateControls();
    }

    private void updateControls() {
        Snapshot s = view.snapshot();
        apply.visible = view.mayEdit();
        apply.active = view.canApply() && !view.waiting();
        refresh.active = !view.waiting();
        previous.active = s != null && s.page() > 1 && !view.waiting();
        next.active = s != null && s.page() < s.totalPages() && !view.waiting();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blitSprite(PaperKit.WINDOW, left(), top(), windowWidth, windowHeight);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        tooltip = null;
        pointerX = mouseX;
        pointerY = mouseY;
        super.render(graphics, mouseX, mouseY, partialTick);
        renderHeader(graphics);
        renderParts(graphics, mouseX, mouseY);
        renderRows(graphics, mouseX, mouseY);
        renderPager(graphics);
        renderStatus(graphics);
        renderTabs(graphics, this);
        if (tooltip != null) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (Component line : tooltip) {
                lines.addAll(font.split(line, 240));
            }
            setTooltipForNextRenderPass(lines);
        }
        renderTabTooltip(graphics, this, mouseX, mouseY);
    }

    private void renderHeader(GuiGraphics graphics) {
        int x = left();
        int y = top();
        Component name = title.copy().withStyle(ChatFormatting.BOLD);
        PaperKit.text(graphics, font, name, x + (windowWidth - font.width(name)) / 2, y + 7, PaperKit.INK);
        Snapshot s = view.snapshot();
        if (s != null) {
            Component line = Component.translatable(KEY + (s.mayEdit() ? "limit_help" : "read_only"));
            String shown = PaperKit.oneLine(font, line.getString(), windowWidth - 24);
            PaperKit.text(graphics, font, Component.literal(shown), x + (windowWidth - font.width(shown)) / 2, y + 18,
                    PaperKit.INK_SOFT);
            if (within(x + 12, y + 17, windowWidth - 24, 10)) {
                tooltip = s.mayEdit() ? limitHelp() : List.of(line);
            }
        }
        graphics.fill(x + 8, y + HEADER - 2, x + windowWidth - 8, y + HEADER - 1, PaperKit.LINE_SOFT);
        int footerY = y + windowHeight - FOOTER;
        graphics.fill(x + 8, footerY, x + windowWidth - 8, footerY + 1, PaperKit.LINE_SOFT);
        int headY = y + HEADER + 2;
        PaperKit.text(graphics, font, Component.translatable(KEY + "part"), x + 10, headY, PaperKit.INK_SOFT);
        Component cap = Component.translatable(KEY + "ordinary_cap");
        PaperKit.text(graphics, font, cap, partsTrack().contentRight() - 4 - font.width(cap), headY, PaperKit.INK_SOFT);
        PaperKit.text(graphics, font, Component.translatable(KEY + "instance"), rowsLeft() + 2, headY,
                PaperKit.INK_SOFT);
        graphics.fill(x + 8 + partsWidth() + 2, y + HEADER + 1, x + 8 + partsWidth() + 3, listBottom(),
                PaperKit.LINE_SOFT);
    }

    private int pointerX;
    private int pointerY;

    private boolean within(int x, int y, int w, int h) {
        return pointerX >= x && pointerX < x + w && pointerY >= y && pointerY < y + h;
    }

    // ---------------------------------------------------------------------------------------------- the parts
    private List<Summary> partRows() {
        return view.parts();
    }

    /** Every part, then a row for all of them on top. */
    private int partCount() {
        return partRows().isEmpty() ? 0 : partRows().size() + 1;
    }

    private int partsVisible() {
        return Math.max(1, (listBottom() - listTop()) / PART_ROW);
    }

    private void renderParts(GuiGraphics graphics, int mx, int my) {
        int x = left() + 8;
        ScrollTrack track = partsTrack();
        int w = track.contentRight() - x;
        partsScroll = track.first();
        graphics.enableScissor(x, listTop(), x + w, listBottom());
        int y = listTop();
        for (int i = partsScroll; i < partCount() && y < listBottom(); i++, y += PART_ROW) {
            Summary s = i == 0 ? null : partRows().get(i - 1);
            ResourceLocation id = s != null ? s.partId() : null;
            boolean chosen = view.snapshot() != null && Objects.equals(view.selected(), id);
            boolean hot = within(x, y, w, PART_ROW);
            if (chosen) {
                graphics.fill(x, y, x + w, y + PART_ROW, PaperKit.PANEL);
            }
            else if (hot) {
                graphics.fill(x, y, x + w, y + PART_ROW, PaperKit.HOVER);
            }
            PaperKit.slotFrame(graphics, x + 1, y + 1);
            graphics.renderItem(icon(id), x + 3, y + 3);
            Component name = s == null ? Component.translatable(KEY + "all_parts") : partName(id);
            int textX = x + 24;
            int controls = s != null && view.mayEdit() && D4CCorpseAdminView.editable(s) ? STEP * 2 + BOX + 4 : 0;
            int textW = w - 24 - controls - 4;
            PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, name.getString(), textW)), textX,
                    y + 2, PaperKit.INK);
            Component quota = s == null ? totals() : quota(s);
            PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, quota.getString(), textW)), textX,
                    y + 12, PaperKit.INK_SOFT);
            if (s != null) {
                renderLimit(graphics, s, x + w - 2, y, controls > 0);
            }
            if (hot && s != null && within(textX, y, textW, PART_ROW)) {
                tooltip = partTooltip(s);
            }
        }
        graphics.disableScissor();
        renderScrollBar(graphics, track, true, mx, my);
    }

    /** The limit: a box with − and + for an operator; the bare number, or "no limit of its own", for anyone else. */
    private void renderLimit(GuiGraphics graphics, Summary s, int right, int y, boolean controls) {
        if (!D4CCorpseAdminView.editable(s)) {
            return;
        }
        int shown = view.shownLimit(s);
        boolean typed = view.typed(s.partId());
        if (!controls) {
            String n = Integer.toString(shown);
            PaperKit.text(graphics, font, Component.literal(n), right - 4 - font.width(n), y + 7, PaperKit.INK);
            return;
        }
        int plusX = right - STEP;
        int boxX = plusX - 1 - BOX;
        int minusX = boxX - 1 - STEP;
        int by = y + (PART_ROW - STEP) / 2;
        boolean canDown = shown > 0;
        boolean canUp = shown < D4CCorpseAdminPayloads.MAX_LIMIT;
        PaperKit.pressable(graphics, minusX, by, STEP, STEP, canDown ? PaperKit.Press.RAISED : PaperKit.Press.OUTLINE,
                within(minusX, by, STEP, STEP));
        PaperKit.glyph(graphics, PaperKit.Glyph.MINUS, minusX + 1, by + 1, canDown ? PaperKit.INK : PaperKit.INK_FAINT);
        PaperKit.pressable(graphics, plusX, by, STEP, STEP, canUp ? PaperKit.Press.RAISED : PaperKit.Press.OUTLINE,
                within(plusX, by, STEP, STEP));
        PaperKit.glyph(graphics, PaperKit.Glyph.PLUS, plusX + 1, by + 1, canUp ? PaperKit.INK : PaperKit.INK_FAINT);
        graphics.fill(boxX, y + 3, boxX + BOX, y + PART_ROW - 3, PaperKit.PAPER_LIGHT);
        graphics.renderOutline(boxX, y + 3, BOX, PART_ROW - 6, typed ? PaperKit.ACCENT : PaperKit.LINE);
        String n = Integer.toString(shown);
        PaperKit.text(graphics, font, Component.literal(n), boxX + (BOX - font.width(n)) / 2, y + 7,
                typed ? PaperKit.ACCENT : PaperKit.INK);
        if (within(boxX, y + 3, BOX, PART_ROW - 6)) {
            tooltip = limitHelp();
        }
    }

    private static List<Component> limitHelp() {
        return List.of(Component.translatable(KEY + "limit_help"),
                Component.translatable(KEY + "limit_help.hover").withStyle(ChatFormatting.GRAY));
    }

    private static ItemStack icon(@Nullable ResourceLocation id) {
        if (id == null) {
            Item complete = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("rotp_d4c",
                    "complete_saint_corpse"));
            return new ItemStack(complete == Items.AIR ? Items.BOOK : complete);
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        return new ItemStack(item);
    }

    /** "Left Eye" for a part (rotp-d4c's short names), the item's name for the complete corpse. */
    static Component partName(@Nullable ResourceLocation id) {
        if (id == null) {
            return Component.translatable(KEY + "unknown");
        }
        String path = id.getPath();
        if (path.startsWith("saint_corpse_")) {
            return Component.translatable("corpse.part." + path.substring("saint_corpse_".length()));
        }
        return BuiltInRegistries.ITEM.get(id).getDescription();
    }

    private static Component label(String key, Object value) {
        return Component.translatable(KEY + key).append(" " + value);
    }

    private static Component quota(Summary s) {
        Component out = label("ordinary_used", s.ordinaryUsed());
        if (s.temporary() > 0) {
            out = out.copy().append(" · ").append(label("temporary", s.temporary()));
        }
        if (s.reserved() > 0) {
            out = out.copy().append(" · ").append(label("reserved", s.reserved()));
        }
        return out;
    }

    private Component totals() {
        int issued = 0;
        int temporary = 0;
        int reserved = 0;
        for (Summary s : partRows()) {
            if (D4CCorpseAdminView.editable(s)) {
                issued += s.issued();
                temporary += s.temporary();
                reserved += s.reserved();
            }
        }
        Component out = label("issued", issued);
        if (temporary > 0) {
            out = out.copy().append(" · ").append(label("temporary", temporary));
        }
        if (reserved > 0) {
            out = out.copy().append(" · ").append(label("reserved", reserved));
        }
        return out;
    }

    private static List<Component> partTooltip(Summary s) {
        List<Component> lines = new ArrayList<>();
        lines.add(partName(s.partId()).copy().withStyle(ChatFormatting.BOLD));
        lines.add(D4CCorpseAdminView.editable(s) ? label("ordinary_cap", s.limit())
                : Component.translatable(KEY + "ordinary_cap").append(" ")
                        .append(Component.translatable(KEY + "no_limit")));
        lines.add(label("ordinary_used", s.ordinaryUsed()));
        lines.add(label("issued", s.issued()));
        lines.add(label("reserved", s.reserved()));
        lines.add(label("temporary", s.temporary()));
        return lines;
    }

    // ---------------------------------------------------------------------------------------------- the instances
    private int rowsVisible() {
        return Math.max(1, (rowsBottom() - listTop()) / INSTANCE_ROW);
    }

    private void renderRows(GuiGraphics graphics, int mx, int my) {
        Snapshot s = view.snapshot();
        int x = rowsLeft();
        if (s == null || !view.showingSelectedPart()) {
            return;
        }
        List<Row> rows = s.rows();
        ScrollTrack track = rowsTrack();
        int w = track.contentRight() - x;
        rowsScroll = track.first();
        graphics.enableScissor(x, listTop(), x + w, rowsBottom());
        int y = listTop();
        for (int i = rowsScroll; i < rows.size() && y < rowsBottom(); i++, y += INSTANCE_ROW) {
            Row row = rows.get(i);
            boolean hot = within(x, y, w, INSTANCE_ROW);
            if (hot) {
                graphics.fill(x, y, x + w, y + INSTANCE_ROW, PaperKit.HOVER);
                tooltip = rowTooltip(row);
            }
            String flags = PaperKit.oneLine(font, marks(row).getString(), w / 2);
            String location = PaperKit.oneLine(font, evidence(row).getString(), w / 2);
            int marksW = font.width(flags);
            int locationW = font.width(location);
            Component first = partName(row.partId()).copy().append(" · ")
                    .append(Component.translatable("command.rotp_d4c.corpseadmin.state." + row.state()));
            Component second = holder(row).copy().append(" · ").append(place(row));
            int textW = w - Math.max(marksW, locationW) - 12;
            PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, first.getString(), textW)), x + 2,
                    y + 2, PaperKit.INK);
            PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, second.getString(), textW)), x + 2,
                    y + 13, PaperKit.INK_SOFT);
            PaperKit.text(graphics, font, Component.literal(location), x + w - 4 - locationW, y + 13, PaperKit.INK_SOFT);
            PaperKit.text(graphics, font, Component.literal(flags), x + w - 4 - marksW, y + 2,
                    row.temporary() ? PaperKit.ACCENT : PaperKit.ON);
        }
        graphics.disableScissor();
        if (rows.isEmpty()) {
            PaperKit.text(graphics, font, Component.literal("—"), x + (w - font.width("—")) / 2,
                    listTop() + (rowsBottom() - listTop()) / 2 - 4, PaperKit.INK_FAINT);
            return;
        }
        renderScrollBar(graphics, track, false, mx, my);
    }

    /** The flags of a row: temporary, waiting to be confirmed, replaceable if forgotten. */
    private static Component marks(Row row) {
        List<Component> parts = new ArrayList<>();
        if (row.temporary()) {
            parts.add(Component.translatable(KEY + "temporary"));
        }
        if (row.pendingConfirmation()) {
            parts.add(Component.translatable(KEY + "pending_confirmation"));
        }
        if (row.forgottenEligible()) {
            parts.add(Component.translatable(KEY + "forget_protection"));
        }
        Component out = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                out = out.copy().append(" · ");
            }
            out = out.copy().append(parts.get(i));
        }
        return out;
    }

    private static Component evidence(Row row) {
        return Component.translatable(row.evidence().messageKey());
    }

    private Component holder(Row row) {
        Component kind = Component.translatable(KEY + "holder." + row.holderKind());
        UUID who = row.holderId() != null ? row.holderId() : row.storageId();
        if (who == null) {
            return kind;
        }
        if (row.holderId() != null && switch (row.holderKind()) {
            case "player", "ender_chest", "claim_drop" -> true;
            default -> false;
        }) {
            var connection = minecraft.getConnection();
            var info = connection != null ? connection.getPlayerInfo(who) : null;
            if (info != null) {
                Component name = Component.literal(info.getProfile().getName());
                return row.holderKind().equals("player") ? name : kind.copy().append(" · ").append(name);
            }
        }
        return kind.copy().append(" " + shortId(who));
    }

    private static Component place(Row row) {
        if (row.dimension() == null || row.position() == null) {
            return Component.translatable(KEY + "position").append(" ")
                    .append(Component.translatable(KEY + "unknown"));
        }
        BlockPos p = row.position();
        return Component.literal(row.dimension() + " " + p.getX() + ", " + p.getY() + ", " + p.getZ());
    }

    static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    private static Component yesNo(boolean value) {
        return Component.translatable(KEY + (value ? "yes" : "no"));
    }

    private static Component orUnknown(@Nullable Object value) {
        return value == null ? Component.translatable(KEY + "unknown") : Component.literal(String.valueOf(value));
    }

    private List<Component> rowTooltip(Row row) {
        List<Component> lines = new ArrayList<>();
        lines.add(partName(row.partId()).copy().withStyle(ChatFormatting.BOLD));
        lines.add(line("instance", orUnknown(row.instanceId())));
        lines.add(line("state", Component.translatable("command.rotp_d4c.corpseadmin.state." + row.state())));
        lines.add(line("holder", holder(row)));
        lines.add(line("storage", orUnknown(row.storageId())));
        lines.add(line("dimension", orUnknown(row.dimension())));
        BlockPos p = row.position();
        lines.add(line("position", p == null ? Component.translatable(KEY + "unknown")
                : Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ())));
        lines.add(line("last_verified", lastSeen(row)));
        lines.add(line("proof", evidence(row)));
        lines.add(line("forget_protection", yesNo(row.forgottenEligible())));
        lines.add(line("temporary", yesNo(row.temporary())));
        lines.add(line("pending_confirmation", yesNo(row.pendingConfirmation())));
        return lines;
    }

    private Component lastSeen(Row row) {
        if (row.lastVerified() < 0 || minecraft.level == null) {
            return Component.translatable(KEY + "unknown");
        }
        long seconds = Math.max(0, minecraft.level.getGameTime() - row.lastVerified()) / 20;
        return seconds >= 60
                ? Component.translatable(KEY + "seen_minutes_ago", seconds / 60)
                : Component.translatable(KEY + "seen_seconds_ago", seconds);
    }

    private static Component line(String key, Component value) {
        return Component.translatable(KEY + key).withStyle(ChatFormatting.GRAY).append(": ")
                .append(value.copy().withStyle(ChatFormatting.WHITE));
    }

    private void renderPager(GuiGraphics graphics) {
        Snapshot s = view.snapshot();
        if (s == null || !view.showingSelectedPart()) {
            return;
        }
        Component text = Component.translatable(KEY + "page", s.page(), s.totalPages());
        int x = rowsLeft() + (rowsRight() - rowsLeft() - font.width(text)) / 2;
        PaperKit.text(graphics, font, text, x, rowsBottom() + 8, PaperKit.INK_SOFT);
    }

    private void renderStatus(GuiGraphics graphics) {
        Result result = view.lastResult();
        Component text = footerText(result);
        if (text == null) {
            return;
        }
        int from = refresh.getRight() + 6;
        int to = (apply.visible ? apply.getX() : done.getX()) - 6;
        if (from >= to) {
            return;
        }
        String shown = PaperKit.oneLine(font, text.getString(), to - from);
        int ink = view.waiting() || result == null ? PaperKit.INK_FAINT : colour(result);
        int y = top() + windowHeight - FOOTER;
        graphics.enableScissor(from, y, to, y + FOOTER);
        PaperKit.text(graphics, font, Component.literal(shown), from + (to - from - font.width(shown)) / 2, y + 10, ink);
        graphics.disableScissor();
        if (!shown.equals(text.getString()) && within(from, y + 6, to - from, 14)) {
            tooltip = List.of(text);
        }
    }

    @Nullable
    private Component footerText(@Nullable Result result) {
        int drafts = view.pendingLimits();
        if (view.waiting()) {
            return Component.translatable(KEY + "waiting");
        }
        if (result != null && colour(result) != PaperKit.ON) {
            return Component.translatable(result.messageKey());
        }
        if (view.canApply()) {
            Component part = partName(view.selected());
            if (within(apply.getX(), apply.getY(), apply.getWidth(), apply.getHeight())) {
                tooltip = List.of(Component.translatable(KEY + "apply_one", part));
            }
            Component draft = Component.translatable(KEY + "apply_part", part);
            return drafts == 1 ? draft : draft.copy().append(" · ")
                    .append(Component.translatable(KEY + "other_drafts", drafts - 1));
        }
        if (drafts > 0) {
            return Component.translatable(KEY + "draft_count", drafts);
        }
        return result == null ? null : Component.translatable(result.messageKey());
    }

    static int colour(Result result) {
        return switch (result) {
            case OK, APPLIED, UNCHANGED -> PaperKit.ON;
            case STALE, INVALID_PAGE -> PaperKit.PENDING;
            default -> PaperKit.ERROR;
        };
    }

    private record ScrollTrack(int right, int top, int height, int offset, int visible, int total) {
        int max() {
            return Math.max(0, total - visible);
        }

        int first() {
            return Mth.clamp(offset, 0, max());
        }

        int x() {
            return right - PaperKit.SCROLL_BAR_WIDTH;
        }

        int contentRight() {
            return max() > 0 ? x() - 2 : right;
        }

        int thumb() {
            return ScrollPaging.thumb(height, visible, total, 8);
        }

        int thumbOffset() {
            return (height - thumb()) * first() / Math.max(1, max());
        }

        boolean contains(double x, double y) {
            return max() > 0 && x >= x() && x < right && y >= top && y < top + height;
        }
    }

    private record ScrollDrag(boolean parts, double mouseY, int first) {}

    private ScrollTrack partsTrack() {
        return new ScrollTrack(partsRight(), listTop(), listBottom() - listTop(), partsScroll, partsVisible(), partCount());
    }

    private ScrollTrack rowsTrack() {
        Snapshot snapshot = view.snapshot();
        int count = snapshot != null && view.showingSelectedPart() ? snapshot.rows().size() : 0;
        return new ScrollTrack(rowsRight(), listTop(), rowsBottom() - listTop(), rowsScroll, rowsVisible(), count);
    }

    private void renderScrollBar(GuiGraphics graphics, ScrollTrack track, boolean parts, int mx, int my) {
        if (track.max() > 0) {
            PaperKit.scrollBar(graphics, track.x(), track.top(), track.height(), track.top() + track.thumbOffset(),
                    track.thumb(), track.contains(mx, my) || scrollDrag != null && scrollDrag.parts() == parts);
        }
    }

    private void setScroll(boolean parts, ScrollTrack track, double first) {
        int clamped = Mth.clamp((int) Math.round(first), 0, track.max());
        if (parts) {
            partsScroll = clamped;
        } else {
            rowsScroll = clamped;
        }
    }

    private boolean clickScrollBar(ScrollTrack track, boolean parts, double mx, double my) {
        if (!track.contains(mx, my)) {
            return false;
        }
        double next = ScrollPaging.trackClick(my - track.top(), track.thumbOffset(), track.thumb(),
                track.first(), track.max(), track.visible());
        if (Double.isNaN(next)) {
            scrollDrag = new ScrollDrag(parts, my, track.first());
        } else {
            setScroll(parts, track, next);
        }
        return true;
    }

    private void turnPage(int direction) {
        rowsScroll = 0;
        view.page(page() + direction);
        updateControls();
    }

    // ---------------------------------------------------------------------------------------------- input
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (clickTab(mx, my, button, this)) {
            return true;
        }
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT || view.snapshot() == null) {
            return false;
        }
        ScrollTrack parts = partsTrack();
        if (clickScrollBar(parts, true, mx, my) || clickScrollBar(rowsTrack(), false, mx, my)) {
            return true;
        }
        if (view.waiting()) {
            return false;
        }
        int x = left() + 8;
        int w = parts.contentRight() - x;
        if (mx < x || mx >= x + w || my < listTop() || my >= listBottom()) {
            return false;
        }
        int index = parts.first() + (int) ((my - listTop()) / PART_ROW);
        if (index >= partCount()) {
            return false;
        }
        Summary s = index == 0 ? null : partRows().get(index - 1);
        int y = listTop() + (index - parts.first()) * PART_ROW;
        if (s != null && view.mayEdit() && D4CCorpseAdminView.editable(s)) {
            int right = x + w - 2;
            int plusX = right - STEP;
            int minusX = plusX - 1 - BOX - 1 - STEP;
            int by = y + (PART_ROW - STEP) / 2;
            boolean step = my >= by && my < by + STEP;
            if (step && mx >= plusX && mx < plusX + STEP) {
                return adjust(s, hasShiftDown() ? 10 : 1);
            }
            if (step && mx >= minusX && mx < minusX + STEP) {
                return adjust(s, hasShiftDown() ? -10 : -1);
            }
            if (mx >= minusX) {
                return true;
            }
        }
        ResourceLocation id = s != null ? s.partId() : null;
        if (!Objects.equals(id, view.selected())) {
            rowsScroll = 0;
            view.select(id);
            updateControls();
        }
        return true;
    }

    private boolean adjust(Summary summary, int delta) {
        if (!summary.partId().equals(view.selected())) {
            rowsScroll = 0;
        }
        boolean adjusted = view.adjust(summary, delta);
        updateControls();
        return adjusted;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (scrollDrag != null && button == InputConstants.MOUSE_BUTTON_LEFT) {
            boolean parts = scrollDrag.parts();
            ScrollTrack track = parts ? partsTrack() : rowsTrack();
            setScroll(parts, track, ScrollPaging.drag(scrollDrag.first(), my - scrollDrag.mouseY(),
                    track.height(), track.thumb(), track.max()));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (scrollDrag != null && button == InputConstants.MOUSE_BUTTON_LEFT) {
            scrollDrag = null;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (scrollY == 0 || mx < left() + 8 || mx >= rowsRight() || my < listTop() || my >= listBottom()) {
            return super.mouseScrolled(mx, my, scrollX, scrollY);
        }
        boolean parts = mx < rowsLeft();
        ScrollTrack track = parts ? partsTrack() : rowsTrack();
        setScroll(parts, track, track.first() + (scrollY > 0 ? -1 : 1));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_PAGEUP || keyCode == InputConstants.KEY_PAGEDOWN) {
            int direction = keyCode == InputConstants.KEY_PAGEUP ? -1 : 1;
            if (within(left() + 8, listTop(), partsWidth(), listBottom() - listTop())) {
                ScrollTrack track = partsTrack();
                setScroll(true, track, track.first() + direction * track.visible());
            } else {
                turnPage(direction);
            }
            return true;
        }
        if (keyCode == InputConstants.KEY_F5) {
            view.refresh();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
