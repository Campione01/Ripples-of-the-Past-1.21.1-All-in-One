package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ACCENT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE_SOFT;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.inplace.LineIcons;
import rotp.addons.twoh.client.overwrite.line.LineAnswer;
import rotp.addons.twoh.client.overwrite.line.LineChange;
import rotp.addons.twoh.client.overwrite.line.LineControl;
import rotp.addons.twoh.client.overwrite.line.LineControl.Picker;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.client.overwrite.line.LineControl.Typed;
import rotp.addons.twoh.client.overwrite.line.LineEntry;
import rotp.addons.twoh.client.overwrite.line.LineIcon;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LineWay;
import rotp.addons.twoh.client.overwrite.line.TruthLine;
import rotp.addons.twoh.client.overwrite.page.PageDraw.Note;
import rotp.addons.twoh.client.overwrite.past.PastSentences;
import rotp.addons.twoh.client.overwrite.past.ToldPast;
import rotp.addons.twoh.overwrite.past.PastKind;
import rotp.addons.twoh.overwrite.past.PastLine.State;
import rotp.addons.twoh.overwrite.past.PastOption;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The past group of the operation column: all that the target has lived through, the last thing first. A press opens a line
 * on what can be said to have happened instead, and what is chosen there is set up, priced and written at the foot of the
 * column. What was written anew stays in its place, in gold, with what it was struck out below and its way back beside it.
 * <p>
 * What there is to tell, what can be written and for how much is up to the lines ({@link PageLines}); here it is only shown.
 */
final class PastTab {
    /** What the page gives the group. */
    interface Host {
        PageSession session();

        TargetKind kind();

        int row();

        void sound();

        /** Turns to the group where a race is changed. */
        void race();
    }

    private static final int TEXT_H = 10;
    private static final int CHIP_H = 16;
    private static final int ENTRY_H = 18;
    private static final int SWITCH_H = 14;
    private static final int BUTTON_H = 18;
    private static final int PRICE_H = 12;
    /** Where the words of a line start: before them stands the mark of one that opens. */
    private static final int INDENT = 11;
    /** So much of a choice's row is kept for its price before that is known, so that the words do not move when it comes. */
    private static final int PRICE_W = 30;
    /** So many sentences stay broken into lines, more than a whole past has with what can be said instead of it. */
    private static final int KEPT_BROKEN = 512;

    /** One thing an open line can say instead; {@code way}: null for what the page changes elsewhere. */
    private record Choice(ToldPast.Choice told, @Nullable LineWay way, @Nullable LineOffer offer, List<FormattedCharSequence> says,
            int height) {}

    /**
     * A line as it stands in the list; {@code line}: null when there is nothing it can become, {@code restores}: whether its
     * way back can be taken now.
     */
    private record Row(ToldPast.Line told, @Nullable TruthLine line, boolean opens, @Nullable LineWay back, boolean restores,
            Component restore, List<FormattedCharSequence> says, List<FormattedCharSequence> before, int headH, @Nullable Note note,
            int noteH, List<Choice> choices) {
        int height() {
            return headH + noteH + choices.stream().mapToInt(Choice::height).sum();
        }
    }

    /** What is chosen on the open line; {@code note}: what came of the last press on it. */
    private record Setup(TruthLine line, LineWay way, LineOffer offer, @Nullable Note note, List<FormattedCharSequence> says) {
        int height(int w) {
            return says.size() * TEXT_H + 3 + way.controls().stream().mapToInt(PastTab::height).sum() + PRICE_H
                    + (note == null ? 0 : note.height(w)) + 4 + BUTTON_H;
        }
    }

    /** A sentence to be broken into lines. */
    private record Broken(Component text, int width) {}

    private final Host host;
    private final PaperScroll scroll = new PaperScroll();
    private final PaperScroll pickScroll = new PaperScroll();
    @Nullable
    private PageField field;
    @Nullable
    private PageField name;

    @Nullable
    private PageLines lines;
    @Nullable
    private List<TruthLine> known;
    private Map<String, TruthLine> byId = Map.of();
    /** The line that is open, and the word on it that is being picked; "" for none. */
    private String open = "";
    private String picks = "";
    @Nullable
    private PastKind.Group group;
    private String search = "";
    private String pickSearch = "";
    /** The line and the way that the name field holds a name for; "" for none. */
    private String named = "";
    /** The last answer from before he touched the list again: it is not told any more. */
    private int heard;
    /** Whether the server has told anything of the page's target. */
    private boolean isTold;
    /** What there is to see, as it was made last: once a tick and after all that he does here. */
    private List<Row> rows = List.of();
    @Nullable
    private Setup setup;
    private int madeWidth;
    private boolean isOld = true;
    private final Map<Broken, List<FormattedCharSequence>> broken = new HashMap<>();

    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> clicks = new ArrayList<>();
    @Nullable
    private int[] bar;
    private int mouseX;
    private int mouseY;

    PastTab(Host host) {
        this.host = host;
    }

    // ---------------------------------------------------------------------------------------------- the lines
    /** Once each client tick. What he has set up goes when he turns to something else on the page. */
    void tick(boolean shown) {
        if (shown && lines != null) {
            lines.tick();
            isOld = true;
        }
        else if (!shown) {
            forget();
        }
    }

    private void forget() {
        if (lines == null && open.isEmpty()) {
            return;
        }
        closePick();
        lines = null;
        setup = null;
        isOld = true;
        open = "";
        named = "";
        heard = 0;
        group = null;
        broken.clear();
        scroll.home();
        if (field != null) {
            field.setValue("");
        }
    }

    /** What the server has told of the page's target, null as long as it has told nothing. */
    @Nullable
    private ToldPast look() {
        if (lines != null && !lines.isOn(host.kind(), host.row())) {
            forget();
        }
        if (lines == null) {
            lines = new PageLines(host.session(), host.kind(), host.row(), new PastFacts(true));
        }
        if (lines.lines() != known) {
            known = lines.lines();
            byId = known.stream().collect(Collectors.toMap(TruthLine::id, Function.identity()));
        }
        return host.session().past(host.kind(), host.row(), true);
    }

    private List<FormattedCharSequence> broken(Component text, int width) {
        if (broken.size() >= KEPT_BROKEN) {
            broken.clear();
        }
        return broken.computeIfAbsent(new Broken(text, width), any -> PageText.split(text, width));
    }

    private boolean listed(ToldPast.Line told) {
        String wanted = search.strip().toLowerCase(Locale.ROOT);
        ToldPast.Words words = told.dated();
        return (group == null || told.line().now().kind().group() == group) && (wanted.isEmpty() || holds(words.now(), wanted)
                || words.before() != null && holds(words.before(), wanted));
    }

    private static boolean holds(Component sentence, String wanted) {
        return sentence.getString().toLowerCase(Locale.ROOT).contains(wanted);
    }

    /** What the page changes in another of its groups. */
    private static boolean isElsewhere(ToldPast.Choice choice) {
        return choice.choice().option() == PastOption.POWERS_NEVER_THIS_PATH;
    }

    /** What came of his last press on the line; null when there is nothing to say of it. */
    @Nullable
    private Note said(TruthLine line) {
        LineAnswer answer = line.answer();
        return answer == null || answer.words() == null || answer.serial() <= heard ? null : Note.answer(answer.words(), answer.done());
    }

    private Row row(ToldPast.Line told, int w) {
        String id = PastFacts.id(told);
        TruthLine line = byId.get(id);
        boolean isOpen = id.equals(open);
        LineWay back = line == null ? null : line.ways().stream().filter(LineWay::undo).findFirst().orElse(null);
        LineOffer offer = back == null ? null : lines.offer(id, back.id());
        Component restore = offer != null && offer.souls() > 0
                ? Component.translatable("gui.rotp_twoh.page.restore_price", OwText.price(offer.souls()))
                : Component.translatable("gui.rotp_twoh.page.restore");
        int room = w - INDENT - (back == null ? 0 : PageDraw.buttonWidth(restore, false) + 4);
        ToldPast.Words words = told.dated();
        List<FormattedCharSequence> says = broken(words.now(), room);
        List<FormattedCharSequence> before = words.before() == null ? List.of()
                : broken(words.before().copy().withStyle(ChatFormatting.STRIKETHROUGH), room);
        int headH = Math.max(back == null ? 0 : BUTTON_H + 2, (says.size() + before.size()) * TEXT_H + 4);
        List<ToldPast.Choice> choices = told.choices().stream()
                .filter(choice -> isElsewhere(choice) || line != null && line.way(choice.id()) != null).toList();
        Note note = line == null || setup != null && setup.line() == line ? null : said(line);
        return new Row(told, line, !choices.isEmpty(), back, offer != null && offer.ready(), restore, says, before, headH, note,
                note == null ? 0 : note.height(w - INDENT) + 2,
                isOpen ? choices.stream().map(choice -> choice(line, choice, w - INDENT)).toList() : List.of());
    }

    private Choice choice(@Nullable TruthLine line, ToldPast.Choice told, int w) {
        LineWay way = line == null ? null : line.way(told.id());
        LineOffer offer = way == null ? null : lines.offer(line.id(), way.id());
        int priceW = offer != null && offer.priced() ? PageDraw.width(Component.literal(OwText.price(offer.souls()))) : 0;
        List<FormattedCharSequence> says = broken(told.says(), w - 6 - Math.max(PRICE_W, priceW));
        return new Choice(told, way, offer, says, says.size() * TEXT_H + 4);
    }

    /** Null while nothing is chosen on a line that is listed. */
    @Nullable
    private Setup setup(List<ToldPast.Line> listed, int w) {
        TruthLine line = listed.stream().anyMatch(told -> PastFacts.id(told).equals(open)) ? byId.get(open) : null;
        LineWay way = line == null ? null : line.way(line.chosen());
        if (way == null || way.undo()) {
            return null;
        }
        LineOffer offer = lines.offer(line.id(), way.id());
        return new Setup(line, way, offer, said(line), broken(way.says(), w));
    }

    private void make(int w) {
        ToldPast past = look();
        List<ToldPast.Line> listed = past == null ? List.of() : past.lines().stream().filter(this::listed).toList();
        isTold = past != null;
        // the rows leave to the foot what it says of the open line
        setup = setup(listed, w);
        rows = listed.stream().map(told -> row(told, w - PaperScroll.BAR_W - 3)).toList();
        madeWidth = w;
        isOld = false;
    }

    // ---------------------------------------------------------------------------------------------- frame
    void initFields(Font font, Consumer<PageField> adder) {
        field = PageField.search(font, Component.translatable("gui.rotp_twoh.page.search"));
        field.setMaxLength(80);
        field.setHint(Component.translatable("gui.rotp_twoh.page.search.hint"));
        field.setValue(picks.isEmpty() ? search : pickSearch);
        field.setResponder(value -> {
            if (!value.equals(picks.isEmpty() ? search : pickSearch)) {
                (picks.isEmpty() ? scroll : pickScroll).home();
                isOld = true;
            }
            if (picks.isEmpty()) {
                search = value;
            }
            else {
                pickSearch = value;
            }
        });
        name = PageField.value(font, PastSentences.open(PastOption.Asks.NAME));
        name.setHint(PastSentences.open(PastOption.Asks.NAME));
        name.setResponder(this::type);
        named = "";
        adder.accept(field);
        adder.accept(name);
        beginFrame();
    }

    /** Before the frame: no field shows until the group draws it. */
    void beginFrame() {
        if (field != null && name != null) {
            field.visible = false;
            name.visible = false;
        }
    }

    /** After the frame: a field that was not drawn lets go of the keyboard. */
    void endFrame() {
        if (field != null && name != null) {
            field.setFocused(field.isFocused() && field.visible);
            name.setFocused(name.isFocused() && name.visible);
        }
    }

    boolean typing() {
        return field != null && name != null && (field.visible && field.isFocused() || name.visible && name.isFocused());
    }

    /** Enter and Escape end the typing, and among many things Enter takes the one that the search leaves; false for any other key. */
    boolean endTyping(int key) {
        boolean enters = OnePress.enter(key);
        if (!enters && key != GLFW.GLFW_KEY_ESCAPE) {
            return false;
        }
        field.setFocused(false);
        name.setFocused(false);
        if (enters && !picks.isEmpty()) {
            enter();
        }
        return true;
    }

    private boolean hover(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        click(x, y, w, h, Integer.MIN_VALUE, Integer.MAX_VALUE, action);
    }

    private void click(int x, int y, int w, int h, int top, int bottom, Runnable action) {
        if (y + h > top && y < bottom) {
            boxes.add(new int[] {x, y, w, h, top, bottom});
            clicks.add(action);
        }
    }

    /** Draws the group from {@code top} down to {@code bottom}. */
    void render(GuiGraphics g, int x, int top, int w, int bottom, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        boxes.clear();
        clicks.clear();
        bar = null;
        if (isOld || w != madeWidth || lines == null || !lines.isOn(host.kind(), host.row())) {
            make(w);
        }
        if (!isTold || field == null) {
            return;
        }
        Picker picker = setup != null && setup.way().control(picks) instanceof Picker one ? one : null;
        if (picker == null) {
            closePick();
        }
        int fieldX = x;
        if (picker == null) {
            Component title = PastSentences.title();
            int titleW = Math.min(PageDraw.width(title), w / 2);
            PageDraw.fitText(g, title, x, top + 5, titleW, INK);
            fieldX += titleW + 6;
        }
        field.visible = true;
        field.place(fieldX, top, x + w - fieldX, PaperKit.CONTROL_HEIGHT);
        field.render(g, mouseX, mouseY, partialTick);
        int y = top + 21;
        if (picker != null) {
            entries(g, picker, x, y, w, bottom);
            return;
        }
        y += chips(g, x, y, w) + 3;
        int footTop = setup == null ? bottom + PageLayout.DETAIL_GAP
                : PageLayout.detailTop(y, bottom, setup.height(w) + 2, BUTTON_H + 2);
        if (footTop > y) {
            list(g, x, y, w, footTop - PageLayout.DETAIL_GAP);
        }
        if (setup != null) {
            g.fill(x, footTop - 2, x + w, footTop - 1, LINE_SOFT);
            foot(g, x, footTop + 2, w, bottom, partialTick);
        }
    }

    private int chips(GuiGraphics g, int x, int y, int w) {
        List<PastKind.Group> groups = new ArrayList<>();
        groups.add(null);
        groups.addAll(List.of(PastKind.Group.values()));
        List<Component> labels = groups.stream().map(PastSentences::filter).toList();
        int[][] at = WorldTab.place(labels, labels.stream().map(label -> false).toList(), x, w, 0);
        for (int i = 0; i < groups.size(); i++) {
            PastKind.Group each = groups.get(i);
            int cx = at[i][0];
            int cy = y + at[i][1];
            int cw = at[i][2];
            PageDraw.filter(g, labels.get(i), cx, cy, cw, CHIP_H, each == group, hover(cx, cy, cw, CHIP_H));
            click(cx, cy, cw, CHIP_H, () -> {
                // where the foot has taken the place of the list this leads back to it
                open = "";
                group = each;
                scroll.home();
                host.sound();
            });
        }
        return at[groups.size()][1];
    }

    // ---------------------------------------------------------------------------------------------- the list
    private void list(GuiGraphics g, int x, int top, int w, int bottom) {
        int rowW = w - PaperScroll.BAR_W - 3;
        scroll.layout(top, bottom - top, rows.stream().mapToInt(Row::height).sum());
        showOpen();
        boolean inside = mouseY >= top && mouseY < bottom;
        g.enableScissor(x - PageDraw.POINTER_ROOM, top, x + w, bottom);
        int at = top - scroll.offset();
        for (Row row : rows) {
            if (at + row.height() > top && at < bottom) {
                draw(g, row, x, at, rowW, top, bottom, inside);
            }
            at += row.height();
        }
        g.disableScissor();
        PageDraw.shadows(g, scroll, x - 2, rowW + 1, top, bottom);
        bar(g, scroll, x, w, top, bottom);
    }

    private void bar(GuiGraphics g, PaperScroll of, int x, int w, int top, int bottom) {
        int barX = x + w - PaperScroll.BAR_W;
        PageDraw.scrollbar(g, of, barX, top, bottom, of.scrolls() && hover(barX - 1, top, PaperScroll.BAR_W + 2, bottom - top));
        bar = new int[] {x - 2, top, barX, bottom};
    }

    /** The open line whole in view, or what is chosen on it. */
    private void showOpen() {
        int at = 0;
        for (Row row : rows) {
            if (PastFacts.id(row.told()).equals(open)) {
                int choiceAt = at + row.headH() + row.noteH();
                for (Choice choice : row.choices()) {
                    if (setup != null && choice.way() == setup.way()) {
                        scroll.keepInView(open + "/" + setup.way().id(), choiceAt, choice.height());
                        return;
                    }
                    choiceAt += choice.height();
                }
                scroll.keepInView(open, at, row.height());
                return;
            }
            at += row.height();
        }
        scroll.keepInView(null, -1, 0);
    }

    private void draw(GuiGraphics g, Row row, int x, int at, int w, int top, int bottom, boolean inside) {
        String id = PastFacts.id(row.told());
        State state = row.told().line().state();
        int backW = row.back() == null ? 0 : PageDraw.buttonWidth(row.restore(), false);
        int pressW = w - (backW == 0 ? 0 : backW + 4);
        if (row.opens()) {
            PageDraw.rowBack(g, x - 2, at, pressW + 2, row.headH() - 1, false, inside && hover(x, at, pressW, row.headH() - 1));
            click(x, at, pressW, row.headH() - 1, top, bottom, () -> {
                open = open.equals(id) ? "" : id;
                host.sound();
            });
            PaperKit.glyph(g, open.equals(id) ? PaperKit.Glyph.CHEVRON_DOWN : PaperKit.Glyph.CHEVRON_RIGHT, x, at + 1, INK_SOFT);
        }
        int y = at + 2;
        for (FormattedCharSequence each : row.says()) {
            PageDraw.text(g, each, x + INDENT, y, state == State.REWRITTEN ? ACCENT : state == State.HOLDS ? INK : INK_FAINT);
            y += TEXT_H;
        }
        for (FormattedCharSequence each : row.before()) {
            PageDraw.text(g, each, x + INDENT, y, INK_FAINT);
            y += TEXT_H;
        }
        if (row.back() != null) {
            restore(g, row, x + w - backW, at, backW, top, bottom, inside);
        }
        y = at + row.headH();
        if (row.note() != null) {
            row.note().draw(g, x + INDENT, y, w - INDENT);
            y += row.noteH();
        }
        for (Choice choice : row.choices()) {
            draw(g, row, choice, setup != null && choice.way() == setup.way(), x + INDENT, y, w - INDENT, top, bottom, inside);
            y += choice.height();
        }
    }

    private void restore(GuiGraphics g, Row row, int x, int y, int w, int top, int bottom, boolean inside) {
        boolean takes = row.restores() && !row.line().run().busy();
        PageDraw.button(g, row.restore(), x, y, w, BUTTON_H, takes, takes && inside && hover(x, y, w, BUTTON_H), null);
        if (takes) {
            click(x, y, w, BUTTON_H, top, bottom, () -> write(row.line(), row.back()));
        }
    }

    private void draw(GuiGraphics g, Row row, Choice choice, boolean chosen, int x, int y, int w, int top, int bottom, boolean inside) {
        LineOffer offer = choice.offer();
        boolean shut = offer != null && (offer.state() == LineOffer.State.REFUSED || offer.state() == LineOffer.State.LOCKED);
        PageDraw.rowBack(g, x - 2, y, w + 2, choice.height() - 1, chosen, inside && hover(x, y, w, choice.height() - 1));
        int ty = y + 2;
        for (FormattedCharSequence each : choice.says()) {
            PageDraw.text(g, each, x + 2, ty, shut ? INK_FAINT : INK);
            ty += TEXT_H;
        }
        if (offer == null) {
            PaperKit.glyph(g, PaperKit.Glyph.CHEVRON_RIGHT, x + w - 9, y + 1, INK_SOFT);
        }
        else if (offer.priced()) {
            PageDraw.textRight(g, Component.literal(OwText.price(offer.souls())), x + w - 2, y + 2, offer.ready() ? INK_SOFT : ERROR);
        }
        click(x, y, w, choice.height() - 1, top, bottom, () -> {
            if (choice.way() == null) {
                host.race();
            }
            else {
                lines.choose(row.line().id(), choice.way().id());
                host.sound();
            }
        });
    }

    // ---------------------------------------------------------------------------------------------- the foot
    private static int height(LineControl control) {
        return control instanceof Switch ? SWITCH_H : PaperKit.CONTROL_HEIGHT + 3;
    }

    private void foot(GuiGraphics g, int x, int y, int w, int bottom, float partialTick) {
        for (FormattedCharSequence each : setup.says()) {
            PageDraw.text(g, each, x, y, INK);
            y += TEXT_H;
        }
        y += 3;
        for (LineControl control : setup.way().controls()) {
            switch (control) {
                case Picker picker -> picker(g, picker, x, y, w);
                case Typed typed -> name(g, typed, x, y, w, partialTick);
                case Switch turn -> turn(g, turn, x, y, w);
                // nothing in a past is set by an amount or is one of a few
                case LineControl.Amount amount -> {}
                case LineControl.Choice few -> {}
            }
            y += height(control);
        }
        price(g, setup.offer(), x, y, w);
        y += PRICE_H;
        if (setup.note() != null) {
            setup.note().draw(g, x, y, w);
        }
        Component write = Component.translatable("gui.rotp_twoh.page.inscribe");
        int by = bottom - BUTTON_H;
        int bw = Math.max(44, PageDraw.buttonWidth(write, false));
        boolean takes = takes();
        PageDraw.button(g, write, x, by, bw, BUTTON_H, takes, takes && hover(x, by, bw, BUTTON_H), null);
        if (takes) {
            click(x, by, bw, BUTTON_H, () -> write(setup.line(), setup.way()));
        }
    }

    private void price(GuiGraphics g, LineOffer offer, int x, int y, int w) {
        if (offer.priced()) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.price", OwText.price(offer.souls()),
                    OwText.souls(host.session().page().souls())), x, y, w, offer.ready() ? INK : ERROR);
        }
    }

    /** Not while he speaks another write. */
    private boolean takes() {
        return setup.offer().ready() && !setup.line().run().busy() && lines.busy(setup.line().id(), setup.way().id()) == null;
    }

    private void write(TruthLine line, LineWay way) {
        lines.write(line.id(), way.id());
        host.sound();
    }

    private void picker(GuiGraphics g, Picker picker, int x, int y, int w) {
        int left = x;
        if (picker.icon() != LineIcon.NONE) {
            LineIcons.draw(g, picker.icon(), x, y + 1);
            left += 20;
        }
        Component label = picker.picked() ? picker.word() : PastSentences.pick(picker.id());
        int bw = Math.min(x + w - left, Math.max(60, PageDraw.buttonWidth(label, false)));
        PageDraw.button(g, label, left, y, bw, PaperKit.CONTROL_HEIGHT, true, hover(left, y, bw, PaperKit.CONTROL_HEIGHT), null);
        click(x, y, left + bw - x, PaperKit.CONTROL_HEIGHT, () -> {
            picks = picker.id();
            pickScroll.home();
            field.setValue("");
            host.sound();
        });
    }

    private void turn(GuiGraphics g, Switch turn, int x, int y, int w) {
        boolean over = hover(x, y, w, PageDraw.BOX);
        PageDraw.tickBox(g, x, y, turn.on(), over && turn.lock() == null);
        PageDraw.fitText(g, turn.name(), x + PageDraw.BOX + 4, y + 2, w - PageDraw.BOX - 4, turn.lock() == null ? INK : INK_FAINT);
        if (turn.lock() == null) {
            click(x, y, w, PageDraw.BOX, () -> {
                lines.change(setup.line().id(), setup.way().id(), turn.id(), new LineChange.Pick(turn.id()));
                host.sound();
            });
        }
    }

    private void name(GuiGraphics g, Typed typed, int x, int y, int w, float partialTick) {
        String of = setup.line().id();
        if (!of.equals(named) || !name.isFocused() && !typed.text().equals(name.getValue())) {
            named = of;
            name.setMaxLength(typed.maxLength());
            name.setValue(typed.text());
        }
        name.visible = true;
        name.place(x, y, w, PaperKit.CONTROL_HEIGHT);
        name.render(g, mouseX, mouseY, partialTick);
    }

    private void type(String text) {
        TruthLine line = named.isEmpty() || !named.equals(open) ? null : byId.get(named);
        LineWay way = line == null ? null : line.way(line.chosen());
        if (way != null && way.control(PastOption.NAME) != null) {
            lines.change(line.id(), way.id(), PastOption.NAME, new LineChange.Type(text));
            isOld = true;
        }
    }

    // ---------------------------------------------------------------------------------------------- one of many
    /** The things a word can be, by their pictures, in the place of the past. */
    private void entries(GuiGraphics g, Picker picker, int x, int top, int w, int bottom) {
        int by = bottom - BUTTON_H;
        int under = by - 4;
        int rowW = w - PaperScroll.BAR_W - 3;
        List<LineEntry> found = found(picker);
        pickScroll.layout(top, under - top, found.size() * ENTRY_H);
        g.enableScissor(x - PageDraw.POINTER_ROOM, top, x + w, under);
        for (int i = pickScroll.offset() / ENTRY_H; i < found.size(); i++) {
            LineEntry entry = found.get(i);
            int at = top - pickScroll.offset() + i * ENTRY_H;
            if (at >= under) {
                break;
            }
            boolean over = mouseY >= top && mouseY < under && hover(x, at, rowW, ENTRY_H - 1);
            PageDraw.rowBack(g, x - 2, at, rowW + 2, ENTRY_H - 1, entry.picked(), over);
            LineIcons.draw(g, entry.icon(), x + 1, at);
            PageDraw.name(g, entry.name(), x + 21, at + 5, rowW - 21, entry.picked(), INK);
            click(x, at, rowW, ENTRY_H - 1, top, under, () -> pick(picker, entry));
        }
        g.disableScissor();
        PageDraw.shadows(g, pickScroll, x - 2, rowW + 1, top, under);
        bar(g, pickScroll, x, w, top, under);
        Component back = Component.translatable("gui.rotp_twoh.form.back");
        int bw = Math.max(44, PageDraw.buttonWidth(back, false));
        PageDraw.button(g, back, x, by, bw, BUTTON_H, true, hover(x, by, bw, BUTTON_H), null);
        click(x, by, bw, BUTTON_H, () -> {
            closePick();
            host.sound();
        });
    }

    private List<LineEntry> found(Picker picker) {
        return lines.entries(setup.line().id(), setup.way().id(), picker.id(), pickSearch);
    }

    private void pick(Picker picker, LineEntry entry) {
        lines.change(setup.line().id(), setup.way().id(), picker.id(), new LineChange.Pick(entry.id()));
        closePick();
        host.sound();
    }

    private void closePick() {
        if (!picks.isEmpty()) {
            picks = "";
            pickSearch = "";
            if (field != null) {
                field.setValue(search);
                field.setFocused(false);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- input
    boolean click(double mx, double my) {
        for (PageField each : List.of(field, name)) {
            each.setFocused(each.isFocused() && each.isMouseOver(mx, my));
        }
        PaperScroll shown = picks.isEmpty() ? scroll : pickScroll;
        if (bar != null && shown.scrolls() && mx >= bar[2] - 1 && mx < bar[2] + PaperScroll.BAR_W + 1 && my >= bar[1] && my < bar[3]) {
            shown.press(my, ENTRY_H);
            return true;
        }
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3] && my >= b[4] && my < b[5]) {
                touched();
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    /** What was told of his last press is about something else than what he does from now on. */
    private void touched() {
        heard = byId.values().stream().map(TruthLine::answer).filter(Objects::nonNull).mapToInt(LineAnswer::serial).max()
                .orElse(heard);
        isOld = true;
    }

    boolean drag(double my) {
        for (PaperScroll each : List.of(scroll, pickScroll)) {
            if (each.dragging()) {
                each.drag(my);
                return true;
            }
        }
        return false;
    }

    boolean release() {
        boolean dragged = scroll.dragging() || pickScroll.dragging();
        scroll.release();
        pickScroll.release();
        return dragged;
    }

    boolean scroll(double mx, double my, double amount) {
        if (bar != null && mx >= bar[0] && mx < bar[2] + PaperScroll.BAR_W + 1 && my >= bar[1] && my < bar[3]) {
            (picks.isEmpty() ? scroll : pickScroll).wheel(amount, ENTRY_H);
            return true;
        }
        return false;
    }

    /** Enter writes what is set up, or takes the one thing that his search leaves; Escape leaves those things. */
    boolean key(int key) {
        PaperScroll shown = picks.isEmpty() ? scroll : pickScroll;
        switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> shown.page(-1, ENTRY_H);
            case GLFW.GLFW_KEY_PAGE_DOWN -> shown.page(1, ENTRY_H);
            case GLFW.GLFW_KEY_HOME -> shown.home();
            case GLFW.GLFW_KEY_END -> shown.end();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> enter();
            case GLFW.GLFW_KEY_ESCAPE -> {
                if (picks.isEmpty()) {
                    return false;
                }
                closePick();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void enter() {
        if (setup == null) {
            return;
        }
        touched();
        if (setup.way().control(picks) instanceof Picker picker) {
            List<LineEntry> found = found(picker);
            if (!pickSearch.isBlank() && found.size() == 1) {
                pick(picker, found.getFirst());
            }
        }
        else if (takes()) {
            write(setup.line(), setup.way());
        }
    }
}
