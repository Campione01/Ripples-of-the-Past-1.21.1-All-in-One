package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.scarymonsters.network.DinosaurToolActionPayload;
import rotp.addons.scarymonsters.network.DinosaurToolActionPayload.Action;
import rotp.addons.scarymonsters.network.DinosaurToolsPayload;
import rotp.addons.scarymonsters.network.DinosaurToolsRequestPayload;
import rotp.addons.scarymonsters.tool.ToolRow;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;

/**
 * The Dinosaurized Tools tab of the Dinosaur Orders panel (design 7.2): the user's tools where the server found them as
 * the page asked, each with its icon (glint and teeth), place, durability, kills and one button, Remove when it is on
 * him and Revoke otherwise, which wants a second press. The core's paper list scrolls them (drag, track and keys page,
 * the wheel glides); the search shows once they fill more than a page. The page asks the server as it opens, after a
 * button and every 2 s, and each answer replaces the rows, so a tool that broke or was ground back is gone within 2 s.
 */
final class DinosaurToolsTab {
    private static final String TEXT = DinosaurToolPage.TEXT;
    private static final int GAP = 4;
    private static final int BUTTON_MIN = 54;
    private static final int LIST_INSET = 6;
    private static final int TOOLTIP_WIDTH = 170;
    private static String searchText = "";

    private final DinosaurOrderScreen screen;
    private final DinosaurToolPage.View view = new DinosaurToolPage.View();
    private ToolList list;
    private PaperKit.Field search;
    private PaperKit.Action clearSearch;
    private int left;
    private int top;
    private int width;
    private int listTopPlain;
    private int listTopSearch;
    private int listBottom;
    private int perPage;
    private int buttonWidth;
    private int statsWidth;
    // the server's answer to a button comes with the list that follows it; the panel covers the action bar
    @Nullable private DinosaurToolsPayload answered;
    @Nullable private Component reply;
    private long replyUntil;
    private int ticks;

    /** A new panel shows no list from an earlier one until the server answers. */
    DinosaurToolsTab(DinosaurOrderScreen screen) {
        this.screen = screen;
        DinosaurToolsPayload.clear();
    }

    void init(int left, int top, int width, int height) {
        Font font = screen.font();
        this.left = left;
        this.top = top;
        this.width = width;
        Component refreshText = Component.translatable("scary_monsters.orders.refresh");
        int refreshWidth = Math.max(68, font.width(refreshText) + 16);
        int refreshY = top + height - 8 - PaperKit.CONTROL_HEIGHT;
        screen.add(new PaperKit.Action(left + width - 12 - refreshWidth, refreshY, refreshWidth, PaperKit.CONTROL_HEIGHT,
                refreshText, this::request));
        listBottom = refreshY - 30;
        int searchY = top + 36;
        listTopPlain = top + 38;
        listTopSearch = searchY + PaperKit.CONTROL_HEIGHT + 6;
        perPage = DinosaurToolPage.perPage(listBottom - listTopPlain);
        int clearX = left + width - 12 - PaperKit.CONTROL_HEIGHT;
        search = new PaperKit.Field(font, Component.translatable(ChooseDinosaurScreen.SEARCH));
        search.setMaxLength(80);
        search.setHint(Component.translatable(ChooseDinosaurScreen.SEARCH).withColor(PaperKit.INK_FAINT & 0xFFFFFF));
        search.place(left + 12, searchY, clearX - GAP - left - 12, PaperKit.CONTROL_HEIGHT);
        search.setValue(searchText);
        search.setTooltip(Tooltip.create(Component.translatable(TEXT + "search.tip")));
        search.setResponder(this::searched);
        screen.add(search);
        clearSearch = screen.add(new PaperKit.Action(clearX, searchY, PaperKit.CONTROL_HEIGHT, PaperKit.CONTROL_HEIGHT,
                Component.literal("×"), () -> search.setValue("")));
        clearSearch.setTooltip(Tooltip.create(Component.translatable(ChooseDinosaurScreen.SEARCH + ".clear")));
        list = screen.add(new ToolList(screen.minecraft(), left + LIST_INSET, listTopPlain, width - 2 * LIST_INSET, listBottom - listTopPlain));
        buttonWidth = BUTTON_MIN;
        for (String key : List.of("remove", "revoke", "revoke.confirm")) {
            buttonWidth = Math.max(buttonWidth, font.width(Component.translatable(TEXT + key)) + 12);
        }
        ticks = 0;
        request();
        answered = DinosaurToolsPayload.latest();
        view.update(DinosaurToolsPayload.latest());
        showRows();
    }

    void tick() {
        ticks++;
        takeReply(DinosaurToolsPayload.latest());
        if (view.update(DinosaurToolsPayload.latest())) showRows();
        if (DinosaurToolPage.requestDue(ticks)) request();
    }

    private void takeReply(@Nullable DinosaurToolsPayload latest) {
        if (latest == null || latest == answered) return;
        answered = latest;
        String key = DinosaurPanelRules.toolReply(latest.result());
        if (key == null) return;
        reply = Component.translatable(key);
        replyUntil = Util.getMillis() + DinosaurPanelRules.REPLY_MILLIS;
    }

    private void request() {
        PacketDistributor.sendToServer(DinosaurToolsRequestPayload.INSTANCE);
    }

    // the server answers an action with a fresh list, so a button needs no request of its own
    private void press(ToolRow row) {
        Action action = view.press(row, ticks);
        if (action != null) PacketDistributor.sendToServer(new DinosaurToolActionPayload(row.id(), action));
    }

    private void searched(String value) {
        searchText = value;
        showRows();
        list.setScrollAmount(0.0D);
    }

    private void showRows() {
        Font font = screen.font();
        statsWidth = 0;
        for (ToolRow row : view.rows()) {
            statsWidth = Math.max(statsWidth, Math.max(font.width(DinosaurToolPage.durability(row)),
                    font.width(DinosaurToolPage.kills(row))));
        }
        boolean searching = DinosaurToolPage.searchShown(view.rows().size(), perPage, searchText);
        search.visible = searching;
        clearSearch.visible = searching;
        clearSearch.active = !searchText.isEmpty();
        if (!searching && screen.getFocused() == search) screen.setFocused(null);
        int listTop = searching ? listTopSearch : listTopPlain;
        if (list.getY() != listTop) {
            list.updateSizeAndPosition(width - 12, listBottom - listTop, listTop);
            // the resize puts the list's left edge at 0
            list.setX(left + LIST_INSET);
        }
        list.show(view.shown(searchText));
    }

    /** Page Up and Page Down turn the list's pages wherever the keys are; Home and End unless the search has them. */
    boolean pageKey(int keyCode) {
        return list.pageKey(keyCode, screen.getFocused());
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        Font font = screen.font();
        int listTop = list.getY();
        if (view.loaded()) {
            PaperKit.text(graphics, font, DinosaurToolPage.header(view.used(), view.cap()), left + 12, top + 24, PaperKit.INK);
            Component rise = DinosaurToolPage.nextRise(view.nextRise());
            if (rise != null) {
                PaperKit.text(graphics, font, rise, left + width - 12 - font.width(rise), top + 24, PaperKit.INK_FAINT);
            }
        }
        graphics.fill(left + 8, listTop - 3, left + width - 8, listTop - 2, PaperKit.LINE_SOFT);
        graphics.fill(left + 8, listBottom + 2, left + width - 8, listBottom + 3, PaperKit.LINE_SOFT);
        String empty = !view.loaded() ? "loading" : view.rows().isEmpty() ? "empty" : list.children().isEmpty() ? "no_match" : null;
        if (empty != null) {
            PaperKit.text(graphics, font, Component.translatable(TEXT + empty), left + 14, listTop + 4, PaperKit.INK_SOFT);
        }
        // the server's answer to a button, which the action bar behind the panel would hide, in place of the note
        Component reply = Util.getMillis() < replyUntil ? this.reply : null;
        List<FormattedCharSequence> note = PaperKit.fit(font,
                (reply != null ? reply : Component.translatable(TEXT + "note")).getString(), width - 24, 2);
        for (int line = 0; line < note.size(); line++) {
            PaperKit.text(graphics, font, note.get(line), left + 12, listBottom + 7 + 10 * line,
                    reply != null ? PaperKit.INK : PaperKit.INK_FAINT);
        }
        ToolRow under = list.rowAt(mouseX, mouseY);
        Component seen = under == null ? null : DinosaurToolPage.lastSeen(under);
        if (seen != null && mouseX < buttonX()) {
            screen.setTooltipForNextRenderPass(font.split(seen.copy().withStyle(ChatFormatting.BLACK), TOOLTIP_WIDTH));
            TooltipParams.set(TooltipParams.paperStyle());
        }
    }

    private int buttonX() {
        return list.barX() - 4 - buttonWidth;
    }

    /** A styled line cut to {@code width} with "..." when it is longer, its colours kept. */
    static FormattedCharSequence fit(Font font, Component text, int width) {
        if (font.width(text) <= width) return text.getVisualOrderText();
        FormattedText head = font.substrByWidth(text, Math.max(0, width - font.width("...")));
        return Language.getInstance().getVisualOrder(FormattedText.composite(head, FormattedText.of("...")));
    }

    private final class ToolList extends PaperKit.PaperListBase<Row> {
        ToolList(Minecraft minecraft, int x, int y, int width, int height) {
            super(minecraft, x, y, width, height, DinosaurToolPage.ROW_HEIGHT);
        }

        /** The answer's rows in its order, keeping the entries already shown (and the focus on a button that stays). */
        void show(List<ToolRow> rows) {
            Map<UUID, Row> shown = new HashMap<>();
            children().forEach(entry -> shown.put(entry.row.id(), entry));
            List<Row> next = new ArrayList<>();
            for (ToolRow row : rows) {
                Row entry = shown.get(row.id());
                if (entry != null) entry.row = row;
                next.add(entry != null ? entry : new Row(row));
            }
            Row focused = getFocused();
            replaceEntries(next);
            if (focused != null && !next.contains(focused)) setFocused(null);
            if (getScrollAmount() > getMaxScroll()) setScrollAmount(getMaxScroll());
        }

        @Nullable
        ToolRow rowAt(double mouseX, double mouseY) {
            if (!isMouseOver(mouseX, mouseY)) return null;
            Row entry = getEntryAtPosition(mouseX, mouseY);
            return entry == null ? null : entry.row;
        }

        int barX() {
            return getScrollbarPosition();
        }
    }

    private final class Row extends ContainerObjectSelectionList.Entry<Row> {
        private ToolRow row;
        private final PaperKit.Action button;

        private Row(ToolRow row) {
            this.row = row;
            button = new PaperKit.Action(0, 0, buttonWidth, PaperKit.CONTROL_HEIGHT, Component.empty(), () -> press(this.row));
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                int mouseX, int mouseY, boolean hovering, float partialTick) {
            Font font = screen.font();
            int barX = DinosaurToolsTab.this.list.barX();
            int buttonX = barX - 4 - buttonWidth;
            int statsX = buttonX - 6 - statsWidth;
            int textX = left + 20;
            if (hovering) graphics.fill(left - 4, top - 2, barX - 2, top + DinosaurToolPage.ROW_HEIGHT - 2, PaperKit.HOVER);
            graphics.renderItem(row.icon(), left, top + 1);
            PaperKit.text(graphics, font, fit(font, DinosaurToolPage.name(row), statsX - 6 - textX), textX, top, PaperKit.INK);
            String place = PaperKit.oneLine(font, DinosaurToolPage.place(row).getString(), statsX - 6 - textX);
            PaperKit.text(graphics, font, Component.literal(place), textX, top + 10,
                    DinosaurToolPage.lost(row) ? PaperKit.ERROR : PaperKit.INK_SOFT);
            PaperKit.text(graphics, font, DinosaurToolPage.durability(row), statsX, top, PaperKit.INK_SOFT);
            PaperKit.text(graphics, font, DinosaurToolPage.kills(row), statsX, top + 10, PaperKit.INK_SOFT);
            button.setRectangle(buttonWidth, PaperKit.CONTROL_HEIGHT, buttonX, top);
            button.setMessage(view.label(row, ticks));
            button.render(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(button);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(button);
        }
    }
}
