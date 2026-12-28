package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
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
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.ScrollPaging;
import rotp.core.config.client.screen.PaperKit;

/**
 * The Dinosaurized Tools tab of the Dinosaur Orders panel (design 7.2) in the Hamon window: the user's tools where the
 * server found them as the page asked, each with its icon (glint and teeth), place, durability, kills and one button,
 * Remove when it is on him and Revoke otherwise, which wants a second press. The core's list scrolls them (drag, track and
 * keys page, the wheel glides) with the window's bar; the search shows once they fill more than a page. The page asks the
 * server as it opens, after a button and every 2 s, and each answer replaces the rows, so a tool that broke or was ground
 * back is gone within 2 s.
 */
final class DinosaurToolsTab {
    private static final String TEXT = DinosaurToolPage.TEXT;
    private static final int BUTTON_MIN = 54;
    /** The core list keeps its rows this far in from its left; the list starts that far left of the page's text. */
    private static final int LIST_INSET = 6;
    /** The core list's drag and track maths take a thumb at least this tall; its bar is drawn by the same. */
    private static final int LIST_MIN_THUMB = 18;
    private static String searchText = "";

    private final DinosaurOrderScreen screen;
    private final DinosaurToolPage.View view = new DinosaurToolPage.View();
    private ToolList list;
    private DinosaurSearch search;
    private DinosaurPanelLayout.Tools layout;
    private int left;
    private int width;
    private int listTopPlain;
    private int listTopSearch;
    private int listBottom;
    private int perPage;
    private int buttonWidth;
    private int statsWidth;
    // why the server refused a button comes with the list that follows it; the panel covers the action bar
    @Nullable private DinosaurToolsPayload answered;
    @Nullable private Component reply;
    private long replyUntil;
    private int ticks;

    /** A new panel shows no list from an earlier one until the server answers. */
    DinosaurToolsTab(DinosaurOrderScreen screen) {
        this.screen = screen;
        DinosaurToolsPayload.clear();
    }

    void init(DinosaurPanelLayout.Tools layout) {
        Font font = screen.font();
        this.layout = layout;
        left = layout.left();
        width = layout.width();
        Component refreshText = Component.translatable("scary_monsters.orders.refresh");
        int refreshWidth = Math.max(68, font.width(refreshText) + 16);
        screen.add(Button.builder(refreshText, pressed -> request())
                .bounds(left + width - refreshWidth, layout.refreshY(), refreshWidth, DinosaurPanelLayout.CONTROL).build());
        listBottom = layout.listBottom();
        listTopPlain = layout.listTopPlain();
        listTopSearch = layout.listTopSearch();
        perPage = DinosaurToolPage.perPage(listBottom - listTopPlain);
        search = new DinosaurSearch(font, left, layout.searchY(), width, searchText, this::searched);
        screen.add(search.field);
        list = screen.add(new ToolList(screen.minecraft(), left - LIST_INSET, listTopPlain, width + LIST_INSET,
                listBottom - listTopPlain));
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
        if (action == null) return;
        reply = null;
        PacketDistributor.sendToServer(new DinosaurToolActionPayload(row.id(), action));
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
        search.field.visible = searching;
        if (!searching && screen.getFocused() == search.field) screen.setFocused(null);
        int listTop = searching ? listTopSearch : listTopPlain;
        if (list.getY() != listTop) {
            list.updateSizeAndPosition(width + LIST_INSET, listBottom - listTop, listTop);
            // the resize puts the list's left edge at 0
            list.setX(left - LIST_INSET);
        }
        list.show(view.shown(searchText));
    }

    /** Page Up and Page Down turn the list's pages wherever the keys are; Home and End unless the search has them. */
    boolean pageKey(int keyCode) {
        return list.pageKey(keyCode, screen.getFocused());
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        return search.clicked(mouseX, mouseY, button);
    }

    /** Under the widgets: the count line, the search's field, a word while the list loads, why a button was refused. */
    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        Font font = screen.font();
        HamonTheme theme = screen.theme();
        int listTop = list.getY();
        if (view.loaded()) {
            HamonWindow.text(graphics, font, theme, DinosaurToolPage.header(view.used(), view.cap()), left, layout.headerY(),
                    theme.text);
            Component rise = DinosaurToolPage.nextRise(view.nextRise());
            if (rise != null) {
                HamonWindow.text(graphics, font, theme, rise, left + width - font.width(rise), layout.headerY(), theme.soft);
            }
        }
        search.render(graphics, mouseX, mouseY);
        if (!view.loaded()) {
            HamonWindow.text(graphics, font, theme, Component.translatable(TEXT + "loading"), left + 2, listTop + 6, theme.soft);
        }
        // why a button was refused, which the action bar behind the panel would hide
        Component reply = Util.getMillis() < replyUntil ? this.reply : null;
        if (reply != null) {
            List<FormattedCharSequence> answer = PaperKit.fit(font, reply.getString(), width, DinosaurPanelLayout.NOTE_LINES);
            for (int line = 0; line < answer.size(); line++) {
                HamonWindow.text(graphics, font, theme, answer.get(line), left, layout.noteY() + 10 * line, theme.text);
            }
        }
    }

    /** Over the widgets: where a missing tool was last seen. */
    void renderTooltip(int mouseX, int mouseY) {
        Font font = screen.font();
        ToolRow under = list.rowAt(mouseX, mouseY);
        Component tip = under != null && mouseX < buttonX() ? DinosaurToolPage.lastSeen(under) : null;
        if (tip != null) screen.setTooltipForNextRenderPass(font.split(tip, ChooseDinosaurScreen.TOOLTIP_WRAP));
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

        // the window's bar in place of the paper's, and no paper shade at the ends
        @Override
        protected void renderDecorations(GuiGraphics graphics, int mouseX, int mouseY) {
            int max = getMaxScroll();
            if (max <= 0) return;
            int thumb = Math.min(ScrollPaging.thumb(height, height, getMaxPosition(), LIST_MIN_THUMB), height - 4);
            HamonWindow.scrollBar(graphics, screen.theme(), getScrollbarPosition(), getY(), height,
                    getY() + ScrollPaging.thumbTop(height, thumb, getScrollAmount(), max), thumb);
        }
    }

    private final class Row extends ContainerObjectSelectionList.Entry<Row> {
        private ToolRow row;
        private final Button button;

        private Row(ToolRow row) {
            this.row = row;
            button = Button.builder(Component.empty(), pressed -> press(this.row))
                    .bounds(0, 0, buttonWidth, DinosaurPanelLayout.CONTROL).build();
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                int mouseX, int mouseY, boolean hovering, float partialTick) {
            Font font = screen.font();
            HamonTheme theme = screen.theme();
            int barX = DinosaurToolsTab.this.list.barX();
            int buttonX = barX - 4 - buttonWidth;
            int statsX = buttonX - 6 - statsWidth;
            int textX = left + 20;
            graphics.renderItem(row.icon(), left, top + 2);
            HamonWindow.text(graphics, font, theme, fit(font, DinosaurToolPage.name(row, theme.heading), statsX - 6 - textX),
                    textX, top + 1, theme.text);
            String place = PaperKit.oneLine(font, DinosaurToolPage.place(row).getString(), statsX - 6 - textX);
            HamonWindow.text(graphics, font, theme, Component.literal(place), textX, top + 11,
                    DinosaurToolPage.lost(row) ? theme.bad : theme.soft);
            HamonWindow.text(graphics, font, theme, DinosaurToolPage.durability(row), statsX, top + 1, theme.soft);
            HamonWindow.text(graphics, font, theme, DinosaurToolPage.kills(row), statsX, top + 11, theme.soft);
            button.setRectangle(buttonWidth, DinosaurPanelLayout.CONTROL, buttonX, top);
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
