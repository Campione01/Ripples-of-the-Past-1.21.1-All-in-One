package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE_SOFT;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.client.overwrite.race.RaceChoices;
import rotp.addons.twoh.client.overwrite.race.RaceChoices.Range;
import rotp.addons.twoh.client.overwrite.race.RaceChoices.Section;
import rotp.addons.twoh.client.overwrite.race.RaceFeedback;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Details;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Edit;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Field;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Operation;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Quote;
import rotp.addons.twoh.client.overwrite.race.RaceStore;
import rotp.addons.twoh.client.overwrite.race.RaceText;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * The Truth Page's race group (ADDENDUM-57), on the right page under the group icons when the target is a marked
 * creature or the reader himself: the powers it holds, then a section at a time: their trainings, one of them open; a
 * change of race, with every power it holds to be taken by itself; its weaknesses, its Stands (experience, resolve gauge,
 * each move's training), the reader's own writes he can restore, and on himself the trainings kept aside. A choice is
 * quoted by the server as soon as it settles (a slider when it is let go); "inscribe" writes it for the price shown, on
 * himself after he has said his line. Every number shown is the server's: the details (race-details-4) and its quotes.
 */
final class RaceTab {
    /** What the page gives the group: its session and target, the reader's souls, a sound, the language. */
    interface Host {
        SessionNonce nonce();

        TargetKind kind();

        int row();

        boolean self();

        long souls();

        void sound();

        Predicate<String> has();
    }

    private static final int ROW_H = 20;
    private static final int CHIP_H = 16;
    private static final int SLIDER_H = 16;
    private static final int FOLD_H = 14;
    private static final int LINE_H = 10;
    private static final int LESSON_NAME_H = LINE_H + 1;
    /** Under what it is after a change: the row for the trainings that are kept, and the gap below. */
    private static final int KEPT_H = LINE_H + 2;
    private static final String BETWEEN_NAMES = " · ";
    /** From the end of a row to its cross, which is 8 wide. */
    private static final int CROSS_ROOM = 12;
    private static final long CONFIRM_MILLIS = 4000;

    private final Host host;
    private final PaperScroll listScroll = new PaperScroll();
    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> clicks = new ArrayList<>();
    @Nullable
    private int[] bar;
    @Nullable
    private PaperScroll dragging;
    private int mouseX;
    private int mouseY;
    @Nullable
    private List<FormattedCharSequence> tip;

    // the target the choices below belong to, and whether its details were asked for
    @Nullable
    private Object viewed;
    private Section section = Section.TRAINING;
    private final Map<Field, Double> training = new EnumMap<>(Field.class);
    /** The power whose training he has opened; null before he opens one. */
    @Nullable
    private ResourceLocation opened;
    private int selected = -1;
    private int slotIndex;
    private boolean fullVampire;
    private int pillarStage = 1;
    private int mode;
    @Nullable
    private RaceModel.Grade grade;
    private RealmAnswer realm = new RealmAnswer();
    @Nullable
    private Double standValue;
    private int confirmArchive = -1;
    private long confirmAt;
    @Nullable
    private Edit previewed;
    @Nullable
    private Quote lastQuote;
    /** That his last write here was not done because its price had changed: it stands beside the new one until he presses anything. */
    @Nullable
    private Component repriced;

    // the slider being dragged: its box, range, and where its value goes
    @Nullable
    private int[] slider;
    @Nullable
    private Range sliderRange;
    @Nullable
    private java.util.function.DoubleConsumer sliderSink;
    private boolean sliderDrag;

    // what is drawn now lies in a list between these: nothing outside of it is touched
    private int clipTop = Integer.MIN_VALUE;
    private int clipBottom = Integer.MAX_VALUE;

    private final PageHover hover;

    RaceTab(PageHover hover, Host host) {
        this.hover = hover;
        this.host = host;
    }

    // ---------------------------------------------------------------------------------------------- frame
    private boolean hover(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h && mouseY >= clipTop && mouseY < clipBottom;
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        click(x, y, w, h, clipTop, clipBottom, action);
    }

    private void click(int x, int y, int w, int h, int top, int bottom, Runnable action) {
        if (y + h > top && y < bottom) {
            boxes.add(new int[] {x, y, w, h, top, bottom});
            clicks.add(action);
        }
    }

    /** Asks for the target's details once per target and page session, and forgets the choices of another. */
    private void view() {
        Object key = List.of(host.nonce(), host.kind(), host.row());
        if (!key.equals(viewed)) {
            viewed = key;
            clearChoices();
            OwRequests.raceView(host.nonce(), host.kind(), host.row());
        }
    }

    private void clearChoices() {
        training.clear();
        opened = null;
        selected = -1;
        slotIndex = 0;
        fullVampire = false;
        pillarStage = 1;
        mode = 0;
        grade = null;
        realm = new RealmAnswer();
        standValue = null;
        confirmArchive = -1;
        previewed = null;
        repriced = null;
        listScroll.home();
    }

    private void choose(Runnable change) {
        change.run();
        host.sound();
    }

    // ---------------------------------------------------------------------------------------------- render
    /** Draws the group from {@code top} down to {@code bottom}; returns the tooltip, if any. */
    @Nullable
    List<FormattedCharSequence> render(GuiGraphics g, int x, int top, int w, int bottom, int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        boxes.clear();
        clicks.clear();
        bar = null;
        tip = null;
        view();
        Quote q = RaceStore.quote(host.nonce(), host.kind(), host.row());
        settle(q);
        Details d = RaceStore.details(host.nonce(), host.kind(), host.row());
        if (d == null) {
            PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.race.waiting"), x, top + 4, w, INK_SOFT, bottom);
            return tip;
        }
        int y = top;
        for (Component line : named("gui.rotp_twoh.race.now", names(d.held().isEmpty() ? List.of(d.current()) : d.held()),
                w, true)) {
            PageDraw.bold(g, line, x, y, w, INK);
            y += LINE_H;
        }
        y += 1;
        // of several, each says its training in its own section
        if (d.held().size() <= 1 && !d.training(d.current()).isEmpty()) {
            PageDraw.fitText(g, RaceText.summary(d.training(d.current())), x, y, w, INK_SOFT);
            y += LINE_H;
        }
        y += 3;
        List<Section> sections = RaceChoices.sections(d, host.self());
        if (sections.isEmpty()) {
            return tip;
        }
        if (!sections.contains(section)) {
            section = sections.get(0);
        }
        Edit edit = edit(d);
        y += sectionChips(g, sections, x, y, w) + 4;
        preview(edit);
        int detailH = section == Section.ARCHIVE ? 0 : detailHeight(d, edit, q, w);
        int dy = detailH > 0 ? PageLayout.detailTop(y, bottom, detailH, ROW_H) : bottom + PageLayout.DETAIL_GAP;
        int listBottom = Math.max(y, dy - PageLayout.DETAIL_GAP);
        switch (section) {
            case TRAINING -> trainings(g, d, x, y, w, listBottom);
            case RACE -> list(g, raceRows(d), x, y, w, listBottom);
            case WEAKNESS -> list(g, weaknessRows(d), x, y, w, listBottom);
            case STAND -> {
                int sy = y + standChips(g, d, x, y, w);
                list(g, standRows(d), x, sy, w, listBottom);
            }
            case RESTORE -> list(g, restoreRows(d), x, y, w, listBottom);
            case ARCHIVE -> archives(g, d, x, y, w, listBottom);
        }
        if (detailH > 0) {
            g.fill(x, dy - 2, x + w, dy - 1, LINE_SOFT);
            detail(g, d, edit, q, x, dy + 2, w, bottom);
        }
        return tip;
    }

    private List<Component> names(List<ResourceLocation> powers) {
        return powers.stream().map(power -> RaceText.race(power, host.has())).toList();
    }

    /** A sentence that ends in names, broken only between two of them: as many on a line as {@code w} has room for. */
    private static List<Component> named(String key, List<Component> names, int w, boolean bold) {
        List<Component> lines = new ArrayList<>();
        MutableComponent line = null;
        for (Component name : names) {
            MutableComponent longer = line == null ? name.copy() : line.copy().append(BETWEEN_NAMES).append(name);
            Component shown = lines.isEmpty() ? Component.translatable(key, longer) : longer;
            if (line != null && PageDraw.width(bold ? shown.copy().withStyle(ChatFormatting.BOLD) : shown) > w) {
                lines.add(lines.isEmpty() ? Component.translatable(key, line) : line);
                longer = name.copy();
            }
            line = longer;
        }
        if (line != null) {
            lines.add(lines.isEmpty() ? Component.translatable(key, line) : line);
        }
        return lines;
    }

    private int sectionChips(GuiGraphics g, List<Section> sections, int x, int y, int w) {
        List<Component> labels = new ArrayList<>();
        List<Boolean> locked = new ArrayList<>();
        for (Section s : sections) {
            labels.add(s.label());
            locked.add(false);
        }
        int[][] at = WorldTab.place(labels, locked, x, w, 0);
        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            int cx = at[i][0];
            int cy = y + at[i][1];
            int cw = at[i][2];
            PageDraw.filter(g, labels.get(i), cx, cy, cw, CHIP_H, s == section, hover(cx, cy, cw, CHIP_H));
            if (s != section) {
                click(cx, cy, cw, CHIP_H, () -> choose(() -> {
                    section = s;
                    selected = -1;
                    grade = null;
                    standValue = null;
                    confirmArchive = -1;
                    listScroll.home();
                }));
            }
        }
        return at[sections.size()][1];
    }

    /**
     * A row of the section's list: its words, a second line, faded with a reason, what choosing it does. One that takes
     * something away has the page's cross at its end; {@code apart} draws a dotted line over the row.
     */
    private record Row(Component name, @Nullable Component line, @Nullable Component locked, Runnable pick,
            boolean chosen, @Nullable ResourceLocation stand, boolean cross, boolean apart) {
        Row(Component name, @Nullable Component line, @Nullable Component locked, Runnable pick, boolean chosen,
                @Nullable ResourceLocation stand) {
            this(name, line, locked, pick, chosen, stand, false, false);
        }
    }

    private void list(GuiGraphics g, List<Row> rows, int x, int top, int w, int bottom) {
        int rowW = w - PaperScroll.BAR_W - 3;
        listScroll.layout(top, bottom - top, rows.size() * ROW_H);
        // the chosen row whole in view, also when its detail grows and the list's room shrinks under it
        int chosen = -1;
        for (int i = 0; i < rows.size() && chosen < 0; i++) {
            chosen = rows.get(i).chosen() ? i : -1;
        }
        listScroll.keepInView(chosen >= 0 ? section + ":" + chosen : null, chosen * ROW_H, ROW_H);
        g.enableScissor(x - PageDraw.POINTER_ROOM, top, x + w, bottom);
        int at = top - listScroll.offset();
        for (Row r : rows) {
            if (at + ROW_H > top && at < bottom) {
                boolean over = hover(x, at, rowW, ROW_H - 1) && mouseY >= top && mouseY < bottom;
                PageDraw.rowBack(g, x - 2, at, rowW + 2, ROW_H - 1, r.chosen(), over);
                int tx = x + 2;
                if (r.stand() != null && StandIcons.draw(g, r.stand(), x + 1, at + 3, 12)) {
                    tx = x + 16;
                }
                boolean two = r.line() != null || r.locked() != null;
                if (r.apart()) {
                    PageDraw.dotted(g, x - 1, x + rowW, at - 1, LINE);
                }
                if (r.cross()) {
                    PageDraw.cross(g, x + rowW - CROSS_ROOM, at + 6, over);
                }
                PageDraw.name(g, r.name(), tx, two ? at + 1 : at + 6, rowW - (tx - x) - (r.cross() ? CROSS_ROOM + 2 : 0),
                        r.chosen() && r.locked() == null, r.locked() != null ? INK_FAINT : INK);
                if (r.locked() != null) {
                    PaperKit.glyph(g, PaperKit.Glyph.LOCK, tx, at + 10, INK_SOFT);
                    PageDraw.fitText(g, r.locked(), tx + 11, at + 10, rowW - (tx - x) - 11, INK_SOFT);
                }
                else if (r.line() != null) {
                    PageDraw.fitText(g, r.line(), tx, at + 10, rowW - (tx - x), INK_SOFT);
                }
                if (r.locked() == null) {
                    click(x, at, rowW, ROW_H - 1, top, bottom, () -> {
                        listScroll.showChosenAgain();
                        choose(r.pick());
                    });
                }
            }
            at += ROW_H;
        }
        g.disableScissor();
        listEdges(g, x, top, w, bottom);
    }

    /** The shadows where the list goes on, and its bar. */
    private void listEdges(GuiGraphics g, int x, int top, int w, int bottom) {
        PageDraw.shadows(g, listScroll, x - 2, w - PaperScroll.BAR_W - 2, top, bottom);
        int barX = x + w - PaperScroll.BAR_W;
        boolean onBar = listScroll.scrolls() && mouseX >= barX - 1 && mouseX < barX + PaperScroll.BAR_W + 1
                && mouseY >= top && mouseY < bottom;
        PageDraw.scrollbar(g, listScroll, barX, top, bottom, onBar);
        bar = new int[] {x - 2, top, barX, bottom};
    }

    // ---------------------------------------------------------------------------------------------- sections
    /** The power whose training is open: the one he opened, else its main one, else the first that has any. */
    @Nullable
    private ResourceLocation open(Details d) {
        List<ResourceLocation> trained = d.trained();
        if (opened != null && trained.contains(opened)) {
            return opened;
        }
        return trained.contains(d.current()) ? d.current() : trained.isEmpty() ? null : trained.get(0);
    }

    /**
     * One section for every power with a training: the open one is what gets written, the others say in one line what they
     * have. A power held alone has its controls without a heading.
     */
    private void trainings(GuiGraphics g, Details d, int x, int top, int w, int bottom) {
        ResourceLocation open = open(d);
        if (open == null) {
            return;
        }
        boolean headed = d.held().size() > 1;
        int heads = headed ? d.trained().size() * FOLD_H + 1 : 0;
        int inner = heads + trainingHeight(d.training(open), w) > bottom - top ? w - PaperScroll.BAR_W - 3 : w;
        int openH = trainingHeight(d.training(open), inner);
        listScroll.layout(top, bottom - top, heads + openH);
        if (headed) {
            listScroll.keepInView(section + ":" + open, d.trained().indexOf(open) * FOLD_H, FOLD_H + openH);
        }
        g.enableScissor(x, top, x + w, bottom);
        clipTop = top;
        clipBottom = bottom;
        int y = top - listScroll.offset();
        for (ResourceLocation power : d.trained()) {
            boolean on = power.equals(open);
            Component name = RaceText.race(power, host.has());
            if (headed && on) {
                PageDraw.fold(g, x, y + 2, inner, name, -1, true);
                y += FOLD_H;
            }
            else if (headed) {
                PageDraw.closedFold(g, x, y + 2, inner, name, RaceText.summary(d.training(power)));
                click(x, y, inner, FOLD_H, () -> choose(() -> {
                    opened = power;
                    training.clear();
                }));
                y += FOLD_H;
            }
            if (on) {
                y += trainingControls(g, d.training(power), x, y, inner) + 1;
            }
        }
        clipTop = Integer.MIN_VALUE;
        clipBottom = Integer.MAX_VALUE;
        g.disableScissor();
        listEdges(g, x, top, w, bottom);
    }

    /**
     * The controls of one training: Hamon's three values, a Spin lesson, a vampire's power, a Pillar Man's stage. Returns
     * their height, as {@link #trainingHeight} says it.
     */
    private int trainingControls(GuiGraphics g, Map<Field, Double> values, int x, int y, int w) {
        Operation op = RaceModel.trainingOperation(values);
        if (op == null) {
            return 0;
        }
        int top = y;
        switch (op) {
            case HAMON, SPIN -> {
                int headW = 0;
                for (Field f : op.fields) {
                    headW = Math.max(headW, headWidth(f));
                }
                for (Field f : List.of(Field.STRENGTH, Field.CONTROL, Field.BREATHING, Field.LESSON)) {
                    if (!op.fields.contains(f)) {
                        continue;
                    }
                    double now = values.getOrDefault(f, (double) f.min);
                    double v = training.getOrDefault(f, now);
                    boolean lesson = f == Field.LESSON;
                    PageDraw.text(g, Component.translatable(f.key()), x, y + 4, INK_SOFT);
                    slider(g, x + headW, y, w - headW, RaceChoices.range(f, now), v,
                            lesson ? Component.literal(Long.toString(Math.round(v))) : RaceText.value(f, v),
                            value -> training.put(f, value));
                    y += SLIDER_H + 3;
                    if (lesson) {
                        // in the slider the handle would stand in the middle of the lesson's name
                        PageDraw.fitText(g, RaceText.value(f, v), x + headW, y - 1, w - headW, INK_SOFT);
                        y += LESSON_NAME_H;
                    }
                }
            }
            case VAMPIRE -> y += chipRow(g, Component.translatable(Field.FULL_POWER.key()), powerChips(
                    training.getOrDefault(Field.FULL_POWER, values.getOrDefault(Field.FULL_POWER, 0.0)) >= 1,
                    full -> training.put(Field.FULL_POWER, full ? 1.0 : 0.0)), x, y, w) + 2;
            default -> {
                double stage = training.getOrDefault(Field.STAGE, values.getOrDefault(Field.STAGE, 1.0));
                int modeChosen = (int) Math.round(training.getOrDefault(Field.MODE, values.getOrDefault(Field.MODE, 0.0)));
                y += chipRow(g, Component.translatable(Field.STAGE.key()), stageChips((int) stage,
                        s -> training.put(Field.STAGE, (double) s)), x, y, w) + 2;
                y += chipRow(g, Component.translatable(Field.MODE.key()), modeChips(modeChosen, stage >= 3,
                        m -> training.put(Field.MODE, (double) m)), x, y, w) + 2;
            }
        }
        return y - top;
    }

    private int trainingHeight(Map<Field, Double> values, int w) {
        Operation op = RaceModel.trainingOperation(values);
        if (op == null) {
            return 0;
        }
        return switch (op) {
            case HAMON -> 3 * (SLIDER_H + 3);
            case SPIN -> SLIDER_H + 3 + LESSON_NAME_H;
            case VAMPIRE -> chipsHeight(powerChips(false, full -> {}), 0, w, headWidth(Field.FULL_POWER)) + 2;
            default -> {
                boolean modes = training.getOrDefault(Field.STAGE, values.getOrDefault(Field.STAGE, 1.0)) >= 3;
                yield chipsHeight(stageChips(1, s -> {}), 0, w, headWidth(Field.STAGE)) + 2
                        + chipsHeight(modeChips(0, modes, m -> {}), 0, w, headWidth(Field.MODE)) + 2;
            }
        };
    }

    private static int headWidth(Field f) {
        return PageDraw.width(Component.translatable(f.key())) + 6;
    }

    /** What it holds first, each to be taken by itself, then what it could become. */
    private List<Row> raceRows(Details d) {
        List<Row> rows = new ArrayList<>();
        List<RaceChoices.Choice> races = RaceChoices.races(d);
        for (int i = 0; i < races.size(); i++) {
            RaceChoices.Choice c = races.get(i);
            int index = i;
            rows.add(new Row(RaceText.race(c.power(), host.has()), null, null, () -> {
                selected = index;
                fullVampire = false;
                pillarStage = 1;
                mode = 0;
                realm = new RealmAnswer();
            }, selected == i, null, c.taken(), i > 0 && !c.taken() && races.get(i - 1).taken()));
        }
        return rows;
    }

    @Nullable
    private RaceChoices.Choice chosenRace(Details d) {
        List<RaceChoices.Choice> races = RaceChoices.races(d);
        return selected >= 0 && selected < races.size() ? races.get(selected) : null;
    }

    private List<Row> weaknessRows(Details d) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < d.weaknesses().size(); i++) {
            RaceModel.Weakness wk = d.weaknesses().get(i);
            int index = i;
            Component line = null;
            if (wk.current() != null) {
                Component taken = wk.grades().stream().filter(gr -> gr.id().equals(wk.current())).findFirst()
                        .map(RaceModel.Grade::name)
                        .orElseGet(() -> Component.literal(OwText.words(wk.current().toString())));
                line = Component.translatable("gui.rotp_twoh.race.weakness.taken", taken);
            }
            rows.add(new Row(wk.name(), line, null, () -> {
                selected = index;
                grade = null;
                realm = new RealmAnswer();
            }, selected == i, null));
        }
        return rows;
    }

    private int standChips(GuiGraphics g, Details d, int x, int y, int w) {
        if (d.stands().size() <= 1) {
            slotIndex = 0;
            return 0;
        }
        slotIndex = Math.min(slotIndex, d.stands().size() - 1);
        List<Chip> chips = new ArrayList<>();
        for (int i = 0; i < d.stands().size(); i++) {
            int index = i;
            chips.add(new Chip(StandIcons.name(d.stands().get(i).power()), i == slotIndex, null, () -> {
                slotIndex = index;
                selected = -1;
                standValue = null;
            }));
        }
        return chipRow(g, Component.empty(), chips, x, y, w) + 3;
    }

    /** The slot's rows: its experience, its resolve gauge when it has one, then each move with a training cap. */
    private List<Row> standRows(Details d) {
        List<Row> rows = new ArrayList<>();
        if (d.stands().isEmpty()) {
            return rows;
        }
        RaceModel.StandSlot slot = d.stands().get(Math.min(slotIndex, d.stands().size() - 1));
        rows.add(new Row(Component.translatable(Field.XP.key()), RaceText.value(Field.XP, slot.xp()), null,
                () -> pickStand(0), selected == 0, slot.power()));
        int index = 1;
        if (slot.resolve() != null) {
            int at = index++;
            rows.add(new Row(Component.translatable(Field.RESOLVE.key()), Component.translatable(
                    "gui.rotp_twoh.race.resolve_line", RaceText.value(Field.RESOLVE, slot.resolve().gaugePercent()),
                    slot.resolve().level()), null, () -> pickStand(at), selected == at, null));
        }
        for (RaceModel.Skill skill : slot.skills()) {
            int at = index++;
            rows.add(new Row(skill.name(), skill.writable() ? RaceText.value(Field.TRAINING, skill.percent()) : null,
                    skill.writable() ? null : Component.translatable("gui.rotp_twoh.race.skill.locked"),
                    () -> pickStand(at), selected == at, null));
        }
        return rows;
    }

    private void pickStand(int index) {
        selected = index;
        standValue = null;
    }

    private List<Row> restoreRows(Details d) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < d.restores().size(); i++) {
            int index = i;
            rows.add(new Row(restoreName(d, d.restores().get(i)), null, null, () -> selected = index, selected == i,
                    null));
        }
        return rows;
    }

    private static Component restoreName(Details d, Edit restore) {
        return switch (restore) {
            case RaceModel.RestoreTraining t -> RaceText.op(t.operation().path);
            case RaceModel.RestoreRace r -> RaceText.op("race_change");
            case RaceModel.RestoreWeakness wk -> d.weaknesses().stream().filter(e -> e.id().equals(wk.weakness()))
                    .findFirst().map(RaceModel.Weakness::name)
                    .orElseGet(() -> Component.literal(OwText.words(wk.weakness().toString())));
            default -> Component.literal("?");
        };
    }

    /** The reader's own trainings kept aside: each with its values and a discard that asks twice. */
    private void archives(GuiGraphics g, Details d, int x, int y, int w, int bottom) {
        if (d.archives().isEmpty()) {
            return;
        }
        if (confirmArchive >= 0 && System.currentTimeMillis() - confirmAt > CONFIRM_MILLIS) {
            confirmArchive = -1;
        }
        Component drop = Component.translatable("gui.rotp_twoh.race.archives.drop");
        int bw = PageDraw.buttonWidth(drop, false);
        for (int i = 0; i < d.archives().size() && y + ROW_H + 2 <= bottom; i++) {
            RaceModel.Archive a = d.archives().get(i);
            int index = i;
            PageDraw.rowBack(g, x - 2, y, w + 2, ROW_H + 1, false, hover(x, y, w, ROW_H + 1));
            PageDraw.fitText(g, RaceText.race(a.power(), host.has()), x + 2, y + 1, w - bw - 6, INK);
            boolean confirm = confirmArchive == i;
            PageDraw.fitText(g, confirm ? Component.translatable("gui.rotp_twoh.race.archives.drop.confirm")
                    : RaceText.summary(a.values()), x + 2, y + 11, w - bw - 6, confirm ? ERROR : INK_SOFT);
            int bx = x + w - bw;
            boolean over = hover(bx, y + 2, bw, 16);
            PageDraw.button(g, drop, bx, y + 2, bw, 16, true, over, null);
            click(bx, y + 2, bw, 16, () -> choose(() -> {
                if (confirmArchive == index) {
                    OwRequests.raceDiscard(host.nonce(), a.power());
                    confirmArchive = -1;
                }
                else {
                    confirmArchive = index;
                    confirmAt = System.currentTimeMillis();
                }
            }));
            y += ROW_H + 3;
        }
    }

    // ---------------------------------------------------------------------------------------------- chips, sliders
    private record Chip(Component label, boolean on, @Nullable Component reason, Runnable pick) {}

    private static List<Chip> powerChips(boolean full, java.util.function.Consumer<Boolean> set) {
        return List.of(new Chip(RaceText.value(Field.FULL_POWER, 0), !full, null, () -> set.accept(false)),
                new Chip(RaceText.value(Field.FULL_POWER, 1), full, null, () -> set.accept(true)));
    }

    private List<Chip> stageChips(int stage, java.util.function.IntConsumer set) {
        List<Chip> out = new ArrayList<>();
        for (int s = 1; s <= 4; s++) {
            int value = s;
            out.add(new Chip(RaceText.value(Field.STAGE, s), stage == s, null, () -> set.accept(value)));
        }
        return out;
    }

    private List<Chip> modeChips(int chosen, boolean open, java.util.function.IntConsumer set) {
        List<Chip> out = new ArrayList<>();
        for (int m = 0; m <= 3; m++) {
            int value = m;
            out.add(new Chip(RaceText.mode(m), open && chosen == m, open ? null : Component.translatable(
                    "gui.rotp_twoh.race.mode.needs_stage"), () -> set.accept(value)));
        }
        return out;
    }

    /** A heading and its chips, wrapping; returns the rows' height. */
    private int chipRow(GuiGraphics g, Component heading, List<Chip> chips, int x, int y, int w) {
        int headW = heading.getString().isEmpty() ? 0 : PageDraw.width(heading) + 6;
        if (headW > 0) {
            PageDraw.text(g, heading, x, y + 4, INK_SOFT);
        }
        List<Component> labels = new ArrayList<>();
        List<Boolean> locked = new ArrayList<>();
        for (Chip c : chips) {
            labels.add(c.label());
            locked.add(c.reason() != null);
        }
        int[][] at = WorldTab.place(labels, locked, x, w, headW);
        for (int i = 0; i < chips.size(); i++) {
            Chip c = chips.get(i);
            int cx = at[i][0];
            int cy = y + at[i][1];
            int cw = at[i][2];
            boolean over = hover(cx, cy, cw, CHIP_H);
            if (c.reason() != null) {
                PageDraw.notch(g, cx, cy, cw, CHIP_H, LINE_SOFT);
                PaperKit.glyph(g, PaperKit.Glyph.LOCK, cx + 2, cy + 3, INK_FAINT);
                PageDraw.text(g, c.label(), cx + 12, cy + 4, INK_FAINT);
                hover.zone(g, cx, cy, cw, CHIP_H, c.reason());
            }
            else {
                PageDraw.filter(g, c.label(), cx, cy, cw, CHIP_H, c.on(), over);
                if (!c.on()) {
                    click(cx, cy, cw, CHIP_H, () -> choose(c.pick()));
                }
            }
        }
        return chipsHeight(chips, x, w, headW);
    }

    private static int chipsHeight(List<Chip> chips, int x, int w, int headW) {
        List<Component> labels = new ArrayList<>();
        List<Boolean> locked = new ArrayList<>();
        for (Chip c : chips) {
            labels.add(c.label());
            locked.add(c.reason() != null);
        }
        return WorldTab.place(labels, locked, x, w, headW)[chips.size()][1];
    }

    private void slider(GuiGraphics g, int x, int y, int w, Range range, double value, Component label,
            java.util.function.DoubleConsumer sink) {
        boolean hot = hover(x, y, w, SLIDER_H) || sliderDrag && Objects.equals(sliderSink, sink);
        PageDraw.slider(g, x, y, w, SLIDER_H, range.frac(value), label.getString(), hot);
        click(x, y, w, SLIDER_H, () -> {
            slider = new int[] {x, y, w, SLIDER_H};
            sliderRange = range;
            sliderSink = sink;
            sliderDrag = true;
            slideTo(mouseX);
        });
    }

    private void slideTo(double mx) {
        int[] s = slider;
        if (s == null || sliderRange == null || sliderSink == null) {
            return;
        }
        sliderSink.accept(sliderRange.at((mx - s[0] - 1) / Math.max(1, s[2] - 4)));
    }

    // ---------------------------------------------------------------------------------------------- the choice
    /** The edit the section's choices make now; null when nothing is chosen or nothing would change. */
    @Nullable
    Edit edit(Details d) {
        return switch (section) {
            case TRAINING -> {
                ResourceLocation open = open(d);
                yield open == null ? null : RaceModel.trainingOrder(d, open, training);
            }
            case RACE -> {
                RaceChoices.Choice c = chosenRace(d);
                yield c == null ? null : c.taken() ? RaceModel.taking(c.power(), realm.lasts())
                        : RaceModel.swap(d, c.power(), fullVampire, pillarStage, mode, realm.lasts());
            }
            case WEAKNESS -> {
                if (selected < 0 || selected >= d.weaknesses().size()) {
                    yield null;
                }
                RaceModel.Weakness wk = d.weaknesses().get(selected);
                RaceModel.Grade gr = grade != null && wk.grades().contains(grade) ? grade : firstOpen(wk);
                yield gr != null ? new RaceModel.Suppress(wk.id(), gr.id(), realm.lasts()) : null;
            }
            case STAND -> standEdit(d);
            case RESTORE -> selected >= 0 && selected < d.restores().size() ? d.restores().get(selected) : null;
            case ARCHIVE -> null;
        };
    }

    @Nullable
    private static RaceModel.Grade firstOpen(RaceModel.Weakness wk) {
        return wk.grades().stream().filter(gr -> !gr.id().equals(wk.current())).findFirst().orElse(null);
    }

    /** The slot's row chosen and the value set on its slider (unchanged values make no edit). */
    @Nullable
    private Edit standEdit(Details d) {
        if (d.stands().isEmpty() || selected < 0 || standValue == null) {
            return null;
        }
        RaceModel.StandSlot slot = d.stands().get(Math.min(slotIndex, d.stands().size() - 1));
        StandChoice c = standChoice(slot);
        if (c == null || standValue == c.now()) {
            return null;
        }
        return RaceModel.standOrder(slot, c.op(), c.skill(), standValue);
    }

    /** What the chosen row of a slot writes: its operation, the move (for a move's training), the value it has. */
    private record StandChoice(Operation op, @Nullable RaceModel.Skill skill, double now, Field field) {}

    @Nullable
    private StandChoice standChoice(RaceModel.StandSlot slot) {
        if (selected == 0) {
            return new StandChoice(Operation.STAND_XP, null, slot.xp(), Field.XP);
        }
        int index = 1;
        if (slot.resolve() != null) {
            if (selected == index) {
                return new StandChoice(Operation.STAND_RESOLVE, null, slot.resolve().gaugePercent(), Field.RESOLVE);
            }
            index++;
        }
        int skill = selected - index;
        if (skill >= 0 && skill < slot.skills().size() && slot.skills().get(skill).writable()) {
            RaceModel.Skill s = slot.skills().get(skill);
            return new StandChoice(Operation.STAND_ABILITY, s, s.percent(), Field.TRAINING);
        }
        return null;
    }

    /** A new choice is quoted once it settles (never mid-drag); a charge that ended asks for the details again. */
    private void preview(@Nullable Edit edit) {
        long now = OwState.now();
        if (sliderDrag || Objects.equals(edit, previewed) && (edit == null || !RaceStore.lost(now))) {
            return;
        }
        previewed = edit;
        if (edit != null) {
            RaceStore.previewSent(host.nonce(), host.kind(), host.row(), now);
            OwRequests.racePreview(host.nonce(), host.kind(), host.row(), edit);
        }
    }

    private void settle(@Nullable Quote q) {
        if (q == null || q == lastQuote) {
            return;
        }
        lastQuote = q;
        switch (q.phase()) {
            case END, CANCELLED, INTERRUPTED -> {
                if (q.code() == RaceModel.Code.QUOTE_CHANGED) {
                    // the price he pressed for is gone: the page asks for the new one, and the reason stands beside it
                    repriced = RaceText.code(q.code());
                    previewed = null;
                }
                // A refusal stays on show until the next choice: asking again at once would put a fresh quote over it.
                else if (!RaceFeedback.refusal(q.phase(), q.code())) {
                    viewed = null;
                    previewed = null;
                }
            }
            default -> {}
        }
    }

    // ---------------------------------------------------------------------------------------------- detail

    private int controlsHeight(Details d, int w) {
        return switch (section) {
            case RACE -> {
                RaceChoices.Choice c = chosenRace(d);
                if (c == null) {
                    yield 0;
                }
                ResourceLocation r = c.taken() ? null : c.power();
                int h = 0;
                if (RaceModel.VAMPIRE.equals(r)) {
                    h += chipsHeight(powerChips(false, full -> {}), 0, w, headWidth(Field.FULL_POWER)) + 2;
                }
                if (RaceModel.PILLAR.equals(r)) {
                    h += chipsHeight(stageChips(1, s -> {}), 0, w, headWidth(Field.STAGE)) + 2;
                }
                if (RaceModel.PILLAR.equals(r) || RaceModel.ULTIMATE.equals(r)) {
                    h += chipsHeight(modeChips(0, true, m -> {}), 0, w, headWidth(Field.MODE)) + 2;
                }
                yield h + switchesHeight() + after(d, c, w).size() * LINE_H + KEPT_H;
            }
            case WEAKNESS -> selected >= 0 && selected < d.weaknesses().size()
                    ? chipsHeight(gradeChips(d.weaknesses().get(selected)), 0, w, 0) + 3 + switchesHeight() : 0;
            case STAND -> selected >= 0 ? SLIDER_H + 3 : 0;
            default -> 0;
        };
    }

    private int switchesHeight() {
        return realm.switches().size() * (CHIP_H + 2);
    }

    /** What he can turn over beside a change, as beside any other write; returns their height. */
    private int switches(GuiGraphics g, int x, int y) {
        for (Switch each : realm.switches()) {
            int cw = PageDraw.chipWidth(each.name(), false);
            PageDraw.filter(g, each.name(), x, y, cw, CHIP_H, each.on(), hover(x, y, cw, CHIP_H));
            click(x, y, cw, CHIP_H, () -> choose(realm::turn));
            y += CHIP_H + 2;
        }
        return switchesHeight();
    }

    private List<Chip> gradeChips(RaceModel.Weakness wk) {
        RaceModel.Grade chosen = grade != null && wk.grades().contains(grade) ? grade : firstOpen(wk);
        List<Chip> out = new ArrayList<>();
        for (RaceModel.Grade gr : wk.grades()) {
            boolean taken = gr.id().equals(wk.current());
            out.add(new Chip(gr.name(), gr.equals(chosen), taken ? Component.translatable(
                    "gui.rotp_twoh.race.weakness.taken", gr.name()) : null, () -> grade = gr));
        }
        return out;
    }

    /** Controls, the price, the notes, a refusal and the buttons, from the bottom up. */
    private int detailHeight(Details d, @Nullable Edit edit, @Nullable Quote q, int w) {
        int h = controlsHeight(d, w);
        if (edit == null && h == 0) {
            return 0;
        }
        h += 11 + 10;
        Component why = reason(q);
        if (why != null) {
            h += PageDraw.bandHeight(why, w) + 2;
        }
        return h + 4 + 18;
    }

    /** Why the choice cannot be written, else why his last write of it was not done. */
    @Nullable
    private Component reason(@Nullable Quote q) {
        Component why = q != null ? RaceText.code(q.code()) : null;
        return why != null ? why : repriced;
    }

    private void detail(GuiGraphics g, Details d, @Nullable Edit edit, @Nullable Quote q, int x, int y, int w,
            int bottom) {
        y += controls(g, d, x, y, w);
        long souls = host.souls();
        boolean ok = q != null && q.code() == RaceModel.Code.OK;
        if (edit == null) {
            y += 21;
        }
        else if (q == null) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.race.pricing"), x, y, INK_SOFT);
            y += 21;
        }
        else {
            if (ok) {
                Component line = q.affordable() ? Component.translatable("gui.rotp_twoh.page.price",
                        OwText.price(q.souls()), OwText.souls(souls)) : Component.translatable(
                                "gui.rotp_twoh.page.price_short", OwText.price(q.souls()),
                                OwText.souls(Math.max(0, q.souls() - souls)));
                PageDraw.fitText(g, line, x, y, w, q.affordable() ? INK : ERROR);
            }
            y += 21;
        }
        Component why = reason(q);
        if (why != null) {
            boolean lock = why != repriced;
            PageDraw.band(g, x, y, w, why, lock ? PaperKit.Glyph.LOCK : PaperKit.Glyph.WARNING, lock ? INK_SOFT : ERROR,
                    null);
        }
        int by = bottom - 18;
        boolean takes = edit instanceof RaceModel.Swap swap && swap.alone();
        Component label = Component.translatable(section == Section.RESTORE ? "gui.rotp_twoh.race.restore"
                : takes ? "gui.rotp_twoh.item_edit.remove" : "gui.rotp_twoh.page.inscribe");
        int bw = Math.max(44, PageDraw.buttonWidth(label, false));
        // what he makes of himself he speaks first, one at a time
        Component busy = host.self() && section != Section.RESTORE ? OwState.busy() : null;
        boolean can = edit != null && ok && q.affordable() && busy == null && RaceStore.takes(q, OwState.now());
        PageDraw.button(g, label, x, by, bw, 18, can, can && hover(x, by, bw, 18), null);
        hover.zone(g, x, by, bw, 18, busy);
        if (can) {
            Edit pressed = edit;
            click(x, by, bw, 18, () -> choose(() -> {
                long now = OwState.now();
                if (RaceStore.takes(q, now)) {
                    RaceStore.pressed(q, now);
                    OwRequests.raceArm(host.nonce(), host.kind(), host.row(), pressed, q.souls());
                }
            }));
        }
    }

    /** The section's own controls above the price: a race's start, a weakness's grade, a Stand row's slider. */
    private int controls(GuiGraphics g, Details d, int x, int y, int w) {
        int top = y;
        switch (section) {
            case RACE -> {
                RaceChoices.Choice c = chosenRace(d);
                if (c == null) {
                    return 0;
                }
                ResourceLocation r = c.taken() ? null : c.power();
                if (RaceModel.VAMPIRE.equals(r)) {
                    y += chipRow(g, Component.translatable(Field.FULL_POWER.key()),
                            powerChips(fullVampire, full -> fullVampire = full), x, y, w) + 2;
                }
                if (RaceModel.PILLAR.equals(r)) {
                    y += chipRow(g, Component.translatable(Field.STAGE.key()), stageChips(pillarStage,
                            s -> pillarStage = s), x, y, w) + 2;
                }
                if (RaceModel.PILLAR.equals(r) || RaceModel.ULTIMATE.equals(r)) {
                    boolean open = RaceModel.ULTIMATE.equals(r) || pillarStage >= 3;
                    y += chipRow(g, Component.translatable(Field.MODE.key()), modeChips(mode, open, m -> mode = m), x, y,
                            w) + 2;
                }
                y += switches(g, x, y);
                for (Component line : after(d, c, w)) {
                    PageDraw.fitText(g, line, x, y, w, INK);
                    y += LINE_H;
                }
                List<ResourceLocation> going = RaceChoices.going(d, c);
                if (!going.isEmpty() && (r == null || !d.archived(r))) {
                    MutableComponent kept = Component.empty();
                    for (Component name : names(going)) {
                        kept.append(kept.getSiblings().isEmpty() ? "" : BETWEEN_NAMES).append(name);
                    }
                    PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.race.keeps", kept), x, y, w, INK_SOFT);
                }
                y += KEPT_H;
            }
            case WEAKNESS -> {
                if (selected >= 0 && selected < d.weaknesses().size()) {
                    y += chipRow(g, Component.empty(), gradeChips(d.weaknesses().get(selected)), x, y, w) + 3;
                    y += switches(g, x, y);
                }
            }
            case STAND -> {
                if (d.stands().isEmpty() || selected < 0) {
                    return 0;
                }
                StandChoice c = standChoice(d.stands().get(Math.min(slotIndex, d.stands().size() - 1)));
                if (c != null) {
                    double v = standValue != null ? standValue : c.now();
                    slider(g, x, y, w, RaceChoices.range(c.field(), c.now()), v, RaceText.value(c.field(), v),
                            value -> standValue = value);
                }
                y += SLIDER_H + 3;
            }
            default -> {}
        }
        return y - top;
    }

    /** All it would hold after the choice, a human once nothing is left. */
    private List<Component> after(Details d, RaceChoices.Choice c, int w) {
        List<ResourceLocation> left = RaceChoices.after(d, c);
        List<Component> names = left.isEmpty() ? names(List.of(RaceModel.HUMAN))
                : left.stream().map(r -> r.equals(c.power()) ? started(r) : RaceText.race(r, host.has())).toList();
        return named("gui.rotp_twoh.race.after", names, w, false);
    }

    /** What it could become, with how that starts. */
    private Component started(ResourceLocation r) {
        Component name = RaceText.race(r, host.has());
        if (RaceModel.VAMPIRE.equals(r)) {
            return RaceText.value(Field.FULL_POWER, fullVampire ? 1 : 0);
        }
        if (RaceModel.PILLAR.equals(r)) {
            Component out = Component.translatable("gui.rotp_twoh.race.race_stage", name, RaceText.value(Field.STAGE,
                    pillarStage));
            return pillarStage >= 3 && mode > 0 ? Component.translatable("gui.rotp_twoh.race.race_stage", out,
                    RaceText.mode(mode)) : out;
        }
        if (RaceModel.ULTIMATE.equals(r) && mode > 0) {
            return Component.translatable("gui.rotp_twoh.race.race_stage", name, RaceText.mode(mode));
        }
        return name;
    }

    // ---------------------------------------------------------------------------------------------- input
    boolean click(double mx, double my) {
        if (bar != null && listScroll.scrolls() && mx >= bar[2] - 1 && mx < bar[2] + PaperScroll.BAR_W + 1
                && my >= bar[1] && my < bar[3]) {
            listScroll.press(my, ROW_H);
            dragging = listScroll.dragging() ? listScroll : null;
            return true;
        }
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3] && my >= b[4] && my < b[5]) {
                repriced = null;
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    boolean drag(double mx, double my) {
        if (dragging != null) {
            dragging.drag(my);
            return true;
        }
        if (sliderDrag) {
            slideTo(mx);
            return true;
        }
        return false;
    }

    boolean release() {
        if (dragging != null) {
            dragging.release();
            dragging = null;
            return true;
        }
        if (sliderDrag) {
            sliderDrag = false;
            host.sound();
            return true;
        }
        return false;
    }

    boolean scroll(double mx, double my, double amount) {
        if (bar != null && mx >= bar[0] && mx < bar[2] + 2 && my >= bar[1] && my < bar[3]) {
            listScroll.wheel(amount, ROW_H);
            return true;
        }
        return false;
    }

    boolean key(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> listScroll.page(-1, ROW_H);
            case GLFW.GLFW_KEY_PAGE_DOWN -> listScroll.page(1, ROW_H);
            case GLFW.GLFW_KEY_HOME -> listScroll.home();
            case GLFW.GLFW_KEY_END -> listScroll.end();
            default -> {
                return false;
            }
        }
        return true;
    }

    /** A new page session asks for the details again. */
    void newSession() {
        viewed = null;
    }
}
