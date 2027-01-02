package rotp.addons.stand_bearing_creatures.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import rotp.core.api.client.SettingEditors;
import rotp.core.config.client.screen.ConfigChoiceIcons;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.config.editor.ConfigChoices.IconKind;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads.Reply;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads.Request;
import rotp.addons.stand_bearing_creatures.config.MobStandChanceTable;
import rotp.addons.stand_bearing_creatures.config.MobStandChanceTable.Choice;
import rotp.addons.stand_bearing_creatures.config.MobStandChanceTable.Note;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Reason;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Row;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Tier;

/**
 * standTierOverrides' own editor on the JoJo menu's settings screen (R775), in the look of the screen it came from: every
 * Stand of the server's creature roll with its icon and name, its tier or a weight of its own, and its weight and share of
 * a roll, or why it is left out, as the server answers for the choices on screen. What it saves is MobStandChanceTable's:
 * only the Stands whose choice differs from what the tables give them. A server that does not answer leaves the list editor.
 */
public final class MobStandChanceScreen extends SettingEditors.EditorScreen {
    private static final String TEXT = "rotp_mwp.chance_table.";
    private static final String SCREEN = "jojo_ripples.config.screen.";
    private static final int ROW_HEIGHT = 22;
    private static final int ICON_ROOM = 24;
    private static final int CHOICE_WIDTH = 70;
    private static final int NUMBER_WIDTH = 46;
    private static final int CHANCE_WIDTH = 86;
    private static final int GAP = 4;
    // a request at most every 5 ticks while choices change, and again when the last had no answer in 3 seconds
    private static final int ASK_EVERY = 5;
    private static final int ASK_AGAIN = 60;
    private static final int CLASSIC_INK = 0xFFFFFFFF;
    private static final int CLASSIC_SOFT = 0xFFA0A0A0;
    private static final int CLASSIC_FAINT = 0xFF707070;
    private static final int CLASSIC_ERROR = 0xFFFF5555;
    private static final int CLASSIC_MARK = 0xFFFFFF55;
    private static final int CLASSIC_BOX_TEXT = 0xFFE0E0E0;
    private static int lastId;

    private final MobStandChanceTable table;
    private final boolean classic;
    private final double[] tierWeights;
    private final String defaultTier;
    private final Map<ResourceLocation, RowEntry> entries = new HashMap<>();
    private List<ResourceLocation> listed = List.of();
    private long drawn;
    private String query = "";
    private int ticks;
    private int asked = -1;
    private int askedAt;
    private int answered = -1;
    private boolean changedSinceAsked;
    private boolean noServer;
    private boolean waiting;
    private boolean askingToDiscard;
    private @Nullable JsonArray sent;
    private @Nullable Component failure;
    private @Nullable RowList list;
    private @Nullable AbstractWidget asList;
    private @Nullable AbstractWidget reset;
    private int cardX;
    private int cardY;
    private int cardWidth;
    private int cardHeight;
    private int headerY;
    private int listTop;
    private int listBottom;

    public MobStandChanceScreen(SettingEditors.Setting setting) {
        super(setting, Component.translatableWithFallback(TEXT + "title", "Creature Stand Chances"));
        List<String> lines = new ArrayList<>();
        JsonElement shown = setting.shown();
        if (shown != null && shown.isJsonArray()) {
            for (JsonElement line : shown.getAsJsonArray()) {
                if (line.isJsonPrimitive()) {
                    lines.add(line.getAsString());
                }
            }
        }
        table = new MobStandChanceTable(lines);
        classic = setting.classicLook();
        tierWeights = MobStandChanceTable.tierWeights(setting::shown);
        defaultTier = MobStandChanceTable.defaultTier(setting::shown);
    }

    /** standTierOverrides opens this on the settings screen. Client side. */
    public static void register() {
        SettingEditors.register(MobsWithPowersAddon.MOD_ID, MobStandChanceTable.PATH, MobStandChanceScreen::new);
    }

    private double tierWeight(Tier tier) {
        return tier == Tier.OUT ? 0.0D : tierWeights[tier.ordinal()];
    }

    private boolean live() {
        return setting.editable() && !waiting && table.answered();
    }

    @Override
    protected void init() {
        super.init();
        if (asked < 0 && !noServer) {
            ask(false);
        }
        cardWidth = Math.min(460, width - 16);
        cardHeight = Math.min(360, height - 12);
        cardX = (width - cardWidth) / 2;
        cardY = (height - cardHeight) / 2;
        int searchY = cardY + 34;
        Component hint = Component.translatableWithFallback(TEXT + "search", "Search Stands");
        EditBox search;
        if (classic) {
            search = new EditBox(font, cardX + 10, searchY, cardWidth - 20, 18, hint);
        }
        else {
            PaperKit.Field paper = new PaperKit.Field(font, hint);
            paper.place(cardX + 10, searchY, cardWidth - 20, PaperKit.CONTROL_HEIGHT);
            search = paper;
        }
        search.setHint(hint);
        search.setValue(query);
        search.setResponder(this::search);
        addRenderableWidget(search);
        int footerY = cardY + cardHeight - 26;
        headerY = searchY + 24;
        listTop = headerY + 12;
        listBottom = footerY - 18;
        double scroll = list != null ? list.scroll() : 0.0D;
        if (classic) {
            list = addRenderableWidget(new ClassicRows(cardX + 6, listTop, cardWidth - 12, listBottom - listTop));
        }
        else {
            list = addRenderableWidget(new PaperRows(cardX + 6, listTop, cardWidth - 12, listBottom - listTop));
        }
        refill(scroll);

        asList = null;
        reset = null;
        if (askingToDiscard) {
            footer(footerY, List.of(
                    new Footer(Component.translatableWithFallback(SCREEN + "list.keep", "Keep editing"), true, () -> {
                        askingToDiscard = false;
                        rebuildWidgets();
                    }),
                    new Footer(Component.translatableWithFallback(SCREEN + "list.discard", "Discard"), true, setting::close)));
            return;
        }
        List<Footer> buttons = new ArrayList<>();
        buttons.add(new Footer(Component.translatableWithFallback(TEXT + "as_list", "Edit as list"), true, setting::openOwnEditor));
        boolean editing = setting.editable() && !noServer;
        if (editing) {
            buttons.add(new Footer(Component.translatableWithFallback(TEXT + "reset", "Reset all"), true, this::resetAll));
            buttons.add(new Footer(CommonComponents.GUI_DONE, !waiting, this::save));
            buttons.add(new Footer(CommonComponents.GUI_CANCEL, !waiting, this::onClose));
        }
        else {
            buttons.add(new Footer(CommonComponents.GUI_DONE, true, setting::close));
        }
        List<AbstractWidget> made = footer(footerY, buttons);
        asList = made.get(0);
        reset = editing ? made.get(1) : null;
        updateFooter();
    }

    private record Footer(Component text, boolean active, Runnable press) {}

    private List<AbstractWidget> footer(int y, List<Footer> buttons) {
        int gap = 6;
        int each = (cardWidth - 20 - gap * (buttons.size() - 1)) / buttons.size();
        List<AbstractWidget> made = new ArrayList<>();
        for (int i = 0; i < buttons.size(); i++) {
            Footer footer = buttons.get(i);
            int x = cardX + 10 + i * (each + gap);
            AbstractWidget button = classic
                    ? Button.builder(footer.text(), pressed -> footer.press().run()).bounds(x, y, each, 20).build()
                    : new PaperKit.Action(x, y, each, PaperKit.CONTROL_HEIGHT, footer.text(), footer.press());
            button.active = footer.active();
            made.add(addRenderableWidget(button));
        }
        return made;
    }

    private void updateFooter() {
        if (asList != null) {
            // the list editor reads the saved setting: changes made here would be lost on the way
            asList.active = !waiting && !table.dirty();
        }
        if (reset != null) {
            reset.active = live();
        }
    }

    private void search(String text) {
        if (!text.equals(query)) {
            query = text;
            refill(0.0D);
        }
    }

    private String nameOf(Row row) {
        String key = Util.makeDescriptionId("stand", row.id());
        Language language = Language.getInstance();
        return language.has(key) ? language.getOrDefault(key) : row.id().toString();
    }

    // the rows that match the search, by name; a row keeps its widgets while the screen is open
    private void refill(double scroll) {
        if (list == null) {
            return;
        }
        List<RowEntry> shown = new ArrayList<>();
        for (Row row : table.filtered(query, this::nameOf)) {
            shown.add(entries.computeIfAbsent(row.id(), id -> new RowEntry(id, nameOf(row))));
        }
        shown.sort(Comparator.comparing(entry -> entry.name.toLowerCase(Locale.ROOT)));
        list.fill(shown);
        list.scrollTo(scroll);
    }

    private void resetAll() {
        table.resetAll();
        entries.values().forEach(RowEntry::sync);
        changed();
    }

    private void changed() {
        changedSinceAsked = true;
        failure = null;
        updateFooter();
    }

    // again: the same request under its id, so that an answer slower than ASK_AGAIN still counts
    private void ask(boolean again) {
        ClientPacketListener connection = minecraft.getConnection();
        if (connection == null || !connection.hasChannel(Request.TYPE) || !connection.hasChannel(Reply.TYPE)) {
            noServer = true;
            return;
        }
        if (!again) {
            asked = ++lastId;
        }
        askedAt = ticks;
        changedSinceAsked = false;
        MobPoolPreviewPayloads.send(new Request(asked, table.requestLines(), tierWeights[0], tierWeights[1], tierWeights[2],
                tierWeights[3], defaultTier));
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        Reply reply = MobPoolPreviewPayloads.latest();
        if (reply != null && reply.id() == asked && answered != asked) {
            answered = asked;
            for (ResourceLocation id : table.accept(reply.pool())) {
                RowEntry entry = entries.get(id);
                if (entry != null) {
                    entry.sync();
                }
            }
            drawn = table.rows().stream().filter(row -> row.reason() == null).count();
            List<ResourceLocation> ids = table.rows().stream().map(Row::id).toList();
            // a new list only when the server lists other Stands: a box being typed in keeps its focus
            if (!ids.equals(listed)) {
                listed = ids;
                refill(list != null ? list.scroll() : 0.0D);
            }
        }
        if (!noServer && asked >= 0) {
            if (changedSinceAsked) {
                if (ticks - askedAt >= ASK_EVERY) {
                    ask(false);
                }
            }
            else if (answered != asked && ticks - askedAt >= ASK_AGAIN) {
                ask(true);
            }
        }
        if (waiting && !setting.waiting()) {
            waiting = false;
            if (sent != null && sent.equals(setting.entry().value())) {
                setting.close();
                return;
            }
            String reason = setting.refusal();
            failure = reason != null ? Component.translatable(reason)
                    : Component.translatableWithFallback(SCREEN + "status.invalid_value", "That value can't be used.");
            rebuildWidgets();
        }
        updateFooter();
    }

    private void save() {
        if (!table.readable()) {
            failure = Component.translatableWithFallback(SCREEN + "status.invalid_value", "That value can't be used.");
            return;
        }
        if (!table.dirty()) {
            setting.close();
            return;
        }
        JsonArray value = new JsonArray();
        table.lines().forEach(value::add);
        failure = null;
        if (setting.set(value)) {
            sent = value;
            waiting = true;
            rebuildWidgets();
        }
        else {
            failure = Component.translatableWithFallback(SCREEN + "status.forbidden",
                    "You don't have permission to change these settings.");
        }
    }

    @Override
    public void onClose() {
        if (waiting) {
            return;
        }
        if (askingToDiscard) {
            askingToDiscard = false;
            rebuildWidgets();
            return;
        }
        if (setting.editable() && table.dirty()) {
            askingToDiscard = true;
            rebuildWidgets();
            return;
        }
        super.onClose();
    }

    private int ink() {
        return classic ? CLASSIC_INK : PaperKit.INK;
    }

    private int soft() {
        return classic ? CLASSIC_SOFT : PaperKit.INK_SOFT;
    }

    private int faint() {
        return classic ? CLASSIC_FAINT : PaperKit.INK_FAINT;
    }

    private int error() {
        return classic ? CLASSIC_ERROR : PaperKit.ERROR;
    }

    private int marked() {
        return classic ? CLASSIC_MARK : PaperKit.ACCENT;
    }

    private void text(GuiGraphics graphics, String text, int x, int y, int color) {
        if (classic) {
            graphics.drawString(font, text, x, y, color);
        }
        else {
            PaperKit.text(graphics, font, Component.literal(text), x, y, color);
        }
    }

    private void centered(GuiGraphics graphics, Component text, int y, int color, boolean bold) {
        Component shown = Component.literal(PaperKit.oneLine(font, text.getString(), cardWidth - 24));
        if (bold) {
            shown = shown.copy().withStyle(ChatFormatting.BOLD);
        }
        int x = cardX + (cardWidth - font.width(shown)) / 2;
        if (classic) {
            graphics.drawString(font, shown, x, y, color);
        }
        else {
            PaperKit.text(graphics, font, shown, x, y, color);
        }
    }

    @Override
    protected void renderEditor(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (classic) {
            graphics.fill(cardX, cardY, cardX + cardWidth, cardY + cardHeight, 0xF0101010);
            graphics.renderOutline(cardX, cardY, cardWidth, cardHeight, 0xFF6F6F6F);
        }
        else {
            graphics.blitSprite(PaperKit.WINDOW, cardX, cardY, cardWidth, cardHeight);
        }
        centered(graphics, title, cardY + 8, ink(), true);
        centered(graphics, Component.translatableWithFallback(TEXT + "weights",
                "Tier weights: common %s · uncommon %s · rare %s · very rare %s",
                MobStandChanceTable.weightText(tierWeights[0]), MobStandChanceTable.weightText(tierWeights[1]),
                MobStandChanceTable.weightText(tierWeights[2]), MobStandChanceTable.weightText(tierWeights[3])),
                cardY + 20, soft(), false);
        if (list != null && table.answered()) {
            int left = list.rowLeft();
            int right = left + list.rowWidth();
            String stand = Component.translatableWithFallback(TEXT + "column.stand", "Stand").getString();
            String tier = Component.translatableWithFallback(TEXT + "column.tier", "Tier").getString();
            String chance = PaperKit.oneLine(font,
                    Component.translatableWithFallback(TEXT + "column.chance", "Weight · chance").getString(), CHANCE_WIDTH - 2);
            text(graphics, PaperKit.oneLine(font, stand, CHOICE_WIDTH), left + ICON_ROOM, headerY, faint());
            text(graphics, PaperKit.oneLine(font, tier, CHOICE_WIDTH), right - CHANCE_WIDTH - GAP - CHOICE_WIDTH, headerY, faint());
            text(graphics, chance, right - 2 - font.width(chance), headerY, faint());
        }
        super.renderEditor(graphics, mouseX, mouseY, partialTick);
        if (list != null && table.answered() && list.empty()) {
            centered(graphics, Component.translatableWithFallback(SCREEN + "checklist.no_match", "Nothing matches"),
                    (listTop + listBottom) / 2 - 4, faint(), false);
        }
        int statusY = listBottom + 5;
        if (askingToDiscard) {
            centered(graphics, Component.translatableWithFallback(SCREEN + "list.discard_question", "Discard your changes?"),
                    statusY, error(), false);
        }
        else if (failure != null) {
            centered(graphics, failure, statusY, error(), false);
        }
        else if (waiting) {
            centered(graphics, Component.translatableWithFallback(SCREEN + "status.waiting", "Waiting for the server..."),
                    statusY, soft(), false);
        }
        else if (noServer) {
            centered(graphics, Component.translatableWithFallback(TEXT + "no_server",
                    "The server does not send the chances: edit the setting as a list."), statusY, error(), false);
        }
        else if (!table.answered()) {
            centered(graphics, Component.translatableWithFallback(TEXT + "asking", "Asking the server for the chances…"),
                    statusY, soft(), false);
        }
        else {
            centered(graphics, Component.translatableWithFallback(TEXT + "summary", "%s of %s Stands can be given", drawn,
                    listed.size()), statusY, soft(), false);
        }
    }

    private static Component choiceLabel(Choice choice) {
        String fallback = switch (choice) {
            case COMMON -> "Common";
            case UNCOMMON -> "Uncommon";
            case RARE -> "Rare";
            case VERY_RARE -> "Very rare";
            case OUT -> "Out";
            case CUSTOM -> "Custom";
        };
        return Component.translatableWithFallback(TEXT + "tier." + choice.id(), fallback);
    }

    private static Component reasonLabel(Reason reason) {
        String fallback = switch (reason) {
            case NOT_ALLOWED -> "Not allowed";
            case PLAYERS_ONLY -> "Players only";
            case BANNED -> "Banned";
            case EVOLUTION_ONLY -> "Evolution only";
            case ADDONS_OFF -> "Add-on Stands off";
            case BLOCKED -> "Blocked";
            case NO_WEIGHT -> "Never given";
            case ON_DISC -> "On a disc";
            case DEFEATED -> "Defeated";
            case PLAYER_HELD -> "Held by a player";
            case APPEARED -> "Appeared";
        };
        return Component.translatableWithFallback(TEXT + "reason." + reason.id(), fallback);
    }

    private static Component noteLabel(Note note, double factor) {
        return switch (note) {
            case ON_DISC -> Component.translatableWithFallback(TEXT + "note.on_disc", "Stored on a disc in this world");
            case DEFEATED -> Component.translatableWithFallback(TEXT + "note.defeated", "Defeated in this world: weight ×%s",
                    MobStandChanceTable.weightText(factor));
        };
    }

    /** A paper weight box that turns its edge red while it holds no weight and greys out when it cannot be changed. */
    private static final class NumberField extends PaperKit.Field {
        NumberField(Font font, Component name) {
            super(font, name);
        }

        void mark(boolean ok) {
            valid = ok;
        }

        @Override
        public void setEditable(boolean shown) {
            super.setEditable(shown);
            editable = shown;
        }
    }

    /** One Stand: its tier button, the box for a weight of its own beside it while CUSTOM, its weight and share. */
    private final class RowEntry extends ContainerObjectSelectionList.Entry<RowEntry> {
        final ResourceLocation id;
        final String name;
        final AbstractWidget choice;
        final EditBox number;
        private @Nullable String chanceCell;
        private int cellAnswer;

        RowEntry(ResourceLocation id, String name) {
            this.id = id;
            this.name = name;
            Component label = choiceLabel(table.choice(id));
            choice = classic ? Button.builder(label, pressed -> cycle()).bounds(0, 0, CHOICE_WIDTH, 20).build()
                    : new PaperKit.Action(0, 0, CHOICE_WIDTH, PaperKit.CONTROL_HEIGHT, label, this::cycle);
            Component hint = Component.translatableWithFallback(TEXT + "weight_hint", "Weight 0–1000");
            number = classic ? new EditBox(font, 0, 0, NUMBER_WIDTH, 18, hint) : new NumberField(font, hint);
            number.setMaxLength(11);
            number.setFilter(text -> text.matches("[0-9.]*"));
            show(boxText());
        }

        private String boxText() {
            return table.boxText(id, MobStandChanceScreen.this::tierWeight);
        }

        // a text the table already holds: shown without being taken as typed
        private void show(String text) {
            number.setResponder(typed -> {});
            number.setValue(text);
            number.setResponder(this::typed);
            mark(true);
        }

        private void mark(boolean ok) {
            if (number instanceof NumberField paper) {
                paper.mark(ok);
            }
            else {
                number.setTextColor(ok ? CLASSIC_BOX_TEXT : CLASSIC_ERROR);
            }
        }

        // shift goes back; a weight of its own starts at what the Stand weighed
        private void cycle() {
            if (!live()) {
                return;
            }
            Choice next = table.cycle(id, Screen.hasShiftDown(), MobStandChanceScreen.this::tierWeight);
            show(boxText());
            if (next != Choice.CUSTOM && getFocused() == number) {
                setFocused(choice);
            }
            choice.setMessage(choiceLabel(next));
            changed();
        }

        private void typed(String text) {
            mark(table.typed(id, text));
            if (custom()) {
                changed();
            }
        }

        void sync() {
            show(boxText());
            choice.setMessage(choiceLabel(table.choice(id)));
        }

        private boolean custom() {
            return table.choice(id) == Choice.CUSTOM;
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return custom() ? List.of(number, choice) : List.of(choice);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return custom() ? List.of(number, choice) : List.of(choice);
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                boolean hovering, float partialTick) {
            Row row = table.row(id);
            if (row == null) {
                return;
            }
            boolean live = live();
            choice.active = live;
            number.setEditable(live);
            if (!classic) {
                PaperKit.slotFrame(graphics, left, top + (height - PaperKit.SLOT_FRAME) / 2);
            }
            ConfigChoiceIcons.render(graphics, IconKind.STAND, id.toString(), left + (classic ? 0 : 2), top + (height - 16) / 2, 16);
            int right = left + width;
            int choiceX = right - CHANCE_WIDTH - GAP - CHOICE_WIDTH;
            int controlHeight = classic ? 20 : PaperKit.CONTROL_HEIGHT;
            choice.setPosition(choiceX, top + (height - controlHeight) / 2);
            choice.render(graphics, mouseX, mouseY, partialTick);
            int nameRight = choiceX - GAP;
            if (custom()) {
                int numberX = choiceX - GAP - NUMBER_WIDTH;
                if (number instanceof NumberField paper) {
                    paper.place(numberX, top + (height - PaperKit.CONTROL_HEIGHT) / 2, NUMBER_WIDTH, PaperKit.CONTROL_HEIGHT);
                }
                else {
                    number.setPosition(numberX, top + (height - 18) / 2);
                }
                number.render(graphics, mouseX, mouseY, partialTick);
                nameRight = numberX - GAP;
            }
            int textY = top + (height - 8) / 2;
            int nameColor = row.reason() != null ? faint() : table.changed(id) ? marked() : ink();
            int nameWidth = Math.max(0, nameRight - left - ICON_ROOM);
            // this world's records, under the name: why the Stand is out, or why it weighs less
            Note note = MobStandChanceTable.note(row);
            text(graphics, PaperKit.oneLine(font, name, nameWidth), left + ICON_ROOM, note != null ? top + 2 : textY, nameColor);
            if (note != null) {
                text(graphics, PaperKit.oneLine(font, noteLabel(note, row.factor()).getString(), nameWidth), left + ICON_ROOM,
                        top + 12, note == Note.ON_DISC || row.reason() != null ? error() : soft());
            }
            String cell;
            int cellColor;
            if (row.reason() != null) {
                cell = reasonLabel(row.reason()).getString();
                cellColor = row.reason() == Reason.NO_WEIGHT ? faint() : error();
            }
            else {
                // Another Stand's weight can change this share without changing this row.
                if (chanceCell == null || cellAnswer != answered) {
                    Double share = table.chance(id);
                    chanceCell = MobStandChanceTable.weightText(row.weight()) + " · "
                            + (share != null ? MobStandChanceTable.percent(share) : "-");
                    cellAnswer = answered;
                }
                cell = chanceCell;
                // a newer request is on its way: these are the last answer's
                cellColor = answered == asked ? ink() : faint();
            }
            cell = PaperKit.oneLine(font, cell, CHANCE_WIDTH - 4);
            text(graphics, cell, right - 2 - font.width(cell), textY, cellColor);
        }
    }

    private interface RowList {
        void fill(List<RowEntry> rows);

        double scroll();

        void scrollTo(double scroll);

        int rowLeft();

        int rowWidth();

        boolean empty();
    }

    private final class PaperRows extends PaperKit.PaperListBase<RowEntry> implements RowList {
        PaperRows(int x, int y, int width, int height) {
            super(MobStandChanceScreen.this.minecraft, x, y, width, height, ROW_HEIGHT);
        }

        @Override
        public void fill(List<RowEntry> rows) {
            replaceEntries(rows);
        }

        @Override
        public double scroll() {
            return getScrollAmount();
        }

        @Override
        public void scrollTo(double scroll) {
            setScrollAmount(scroll);
        }

        @Override
        public int rowLeft() {
            return getRowLeft();
        }

        @Override
        public int rowWidth() {
            return getRowWidth();
        }

        @Override
        public boolean empty() {
            return children().isEmpty();
        }
    }

    private final class ClassicRows extends ContainerObjectSelectionList<RowEntry> implements RowList {
        ClassicRows(int x, int y, int width, int height) {
            super(MobStandChanceScreen.this.minecraft, width, height, y, ROW_HEIGHT);
            setX(x);
        }

        @Override
        public int getRowWidth() {
            return width - 14;
        }

        @Override
        protected int getScrollbarPosition() {
            return getRight() - 6;
        }

        @Override
        public void fill(List<RowEntry> rows) {
            replaceEntries(rows);
        }

        @Override
        public double scroll() {
            return getScrollAmount();
        }

        @Override
        public void scrollTo(double scroll) {
            setScrollAmount(scroll);
        }

        @Override
        public int rowLeft() {
            return getRowLeft();
        }

        @Override
        public int rowWidth() {
            return getRowWidth();
        }

        @Override
        public boolean empty() {
            return children().isEmpty();
        }
    }
}
