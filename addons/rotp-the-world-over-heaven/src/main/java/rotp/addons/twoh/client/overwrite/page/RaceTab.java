package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE_SOFT;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwText;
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

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * The Truth Page's race group (ADDENDUM-57), on the right page under the group icons when the target is a marked
 * creature or the reader himself: the race and its training now, then a section at a time: the training of the race now,
 * a change of race, its weaknesses, its Stands (experience, resolve gauge, each move's training), the reader's own
 * writes he can restore, and on himself the trainings kept aside. A choice is quoted by the server as soon as it settles
 * (a slider when it is let go); "inscribe" holds that quote for the overwrite input's charge, as every other row of the
 * page does. Every number shown is the server's: the details (race-details-2) and its quotes.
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
    private int selected = -1;
    private int slotIndex;
    private boolean fullVampire;
    private int pillarStage = 1;
    private int mode;
    @Nullable
    private RaceModel.Grade grade;
    @Nullable
    private Double standValue;
    private int confirmArchive = -1;
    private long confirmAt;
    @Nullable
    private Edit previewed;
    @Nullable
    private Quote lastQuote;

    // the slider being dragged: its box, range, and where its value goes
    @Nullable
    private int[] slider;
    @Nullable
    private Range sliderRange;
    @Nullable
    private java.util.function.DoubleConsumer sliderSink;
    private boolean sliderDrag;

    private final PageHover hover;
    /** The limits of the section's operation, for the hover window over its chip and its rows. */
    private List<Component> sectionNote = List.of();

    RaceTab(PageHover hover, Host host) {
        this.hover = hover;
        this.host = host;
    }

    // ---------------------------------------------------------------------------------------------- frame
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
        selected = -1;
        slotIndex = 0;
        fullVampire = false;
        pillarStage = 1;
        mode = 0;
        grade = null;
        standValue = null;
        confirmArchive = -1;
        previewed = null;
        lastQuote = null;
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
        Details d = RaceStore.details(host.nonce(), host.kind(), host.row());
        if (d == null) {
            PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.race.waiting"), x, top + 4, w, INK_SOFT, bottom);
            return tip;
        }
        Quote q = RaceStore.quote(host.nonce(), host.kind(), host.row());
        settle(q);
        int y = top;
        PageDraw.bold(g, Component.translatable("gui.rotp_twoh.race.now", RaceText.race(d.current(), host.has())), x, y,
                w, INK);
        y += 11;
        if (!d.training().isEmpty()) {
            PageDraw.fitText(g, RaceText.summary(d.training()), x, y, w, INK_SOFT);
            y += 10;
        }
        y += 3;
        List<Section> sections = RaceChoices.sections(d, host.self());
        if (sections.isEmpty()) {
            PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.race.nothing"), x, y, w, INK_SOFT, bottom);
            return tip;
        }
        if (!sections.contains(section)) {
            section = sections.get(0);
        }
        Edit edit = edit(d);
        sectionNote = limits(sectionOp(section, d, edit));
        y += sectionChips(g, d, edit, sections, x, y, w) + 4;
        preview(edit);
        int detailH = section == Section.ARCHIVE ? 0 : detailHeight(d, edit, q, w);
        int listBottom = bottom - detailH - (detailH > 0 ? 4 : 0);
        switch (section) {
            case TRAINING -> trainingControls(g, d, x, y, w);
            case RACE -> list(g, raceRows(d), x, y, w, listBottom);
            case WEAKNESS -> list(g, weaknessRows(d), x, y, w, listBottom);
            case STAND -> {
                int sy = y + standChips(g, d, x, y, w);
                list(g, standRows(d), x, sy, w, listBottom);
            }
            case RESTORE -> list(g, restoreRows(d), x, y, w, listBottom);
            case ARCHIVE -> archives(g, d, x, y, w, bottom);
        }
        if (detailH > 0) {
            int dy = bottom - detailH;
            g.fill(x, dy - 2, x + w, dy - 1, LINE_SOFT);
            detail(g, d, edit, q, x, dy + 2, w, bottom);
        }
        return tip;
    }

    /** The operation a section writes, for its limits: the race's own training, the change, the weakness, a slot's. */
    @Nullable
    private ResourceLocation sectionOp(Section s, Details d, @Nullable Edit edit) {
        return switch (s) {
            case TRAINING -> d.trainingOperation() != null ? d.trainingOperation().id() : null;
            case RACE -> ResourceLocation.fromNamespaceAndPath("rotp_twoh", "race_change");
            case WEAKNESS -> ResourceLocation.fromNamespaceAndPath("rotp_twoh", "race_trait/weakness");
            case STAND -> s == section ? opId(edit) : null;
            default -> null;
        };
    }

    /** Every limit the Saint's Corpse sets on the operation, with all its steps. */
    private static List<Component> limits(@Nullable ResourceLocation op) {
        List<Component> out = new ArrayList<>();
        if (op != null) {
            for (CorpseCaps.Cap cap : CorpseCaps.of(op).caps()) {
                out.add(Component.translatable("gui.rotp_twoh.cap.limit", CorpseCaps.line(cap, CorpsePower.mask(),
                        CorpseCaps.ALL_STEPS)));
            }
        }
        return out;
    }

    private int sectionChips(GuiGraphics g, Details d, @Nullable Edit edit, List<Section> sections, int x, int y,
            int w) {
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
            hover.zone(g, cx, cy, cw, CHIP_H, s == section ? sectionNote : limits(sectionOp(s, d, edit)));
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

    /** A row of the section's list: its words, a second line, faded with a reason, what choosing it does. */
    private record Row(Component name, @Nullable Component line, @Nullable Component locked, Runnable pick,
            boolean chosen, @Nullable ResourceLocation stand) {}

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
                PageDraw.name(g, r.name(), tx, two ? at + 1 : at + 6, rowW - (tx - x), r.chosen() && r.locked() == null,
                        r.locked() != null ? INK_FAINT : INK);
                if (r.locked() != null) {
                    PaperKit.glyph(g, PaperKit.Glyph.LOCK, tx, at + 10, INK_SOFT);
                    PageDraw.fitText(g, r.locked(), tx + 11, at + 10, rowW - (tx - x) - 11, INK_SOFT);
                }
                else if (r.line() != null) {
                    PageDraw.fitText(g, r.line(), tx, at + 10, rowW - (tx - x), INK_SOFT);
                }
                hover.zone(g, x, at, rowW, ROW_H - 1, sectionNote);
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
        PageDraw.shadows(g, listScroll, x - 2, rowW + 1, top, bottom);
        int barX = x + w - PaperScroll.BAR_W;
        boolean onBar = listScroll.scrolls() && mouseX >= barX - 1 && mouseX < barX + PaperScroll.BAR_W + 1
                && mouseY >= top && mouseY < bottom;
        PageDraw.scrollbar(g, listScroll, barX, top, bottom, onBar);
        bar = new int[] {x - 2, top, barX, bottom};
    }

    // ---------------------------------------------------------------------------------------------- sections
    /** The training of the race now: Hamon's three values, a Spin lesson, a vampire's power, a Pillar Man's stage. */
    private void trainingControls(GuiGraphics g, Details d, int x, int y, int w) {
        Operation op = d.trainingOperation();
        if (op == null) {
            return;
        }
        int headW = 0;
        for (Field f : op.fields) {
            headW = Math.max(headW, PageDraw.width(Component.translatable(f.key())) + 6);
        }
        switch (op) {
            case HAMON, SPIN -> {
                for (Field f : List.of(Field.STRENGTH, Field.CONTROL, Field.BREATHING, Field.LESSON)) {
                    if (!op.fields.contains(f)) {
                        continue;
                    }
                    double now = d.training().getOrDefault(f, (double) f.min);
                    double v = training.getOrDefault(f, now);
                    PageDraw.text(g, Component.translatable(f.key()), x, y + 4, INK_SOFT);
                    slider(g, x + headW, y, w - headW, RaceChoices.range(f, now), v, RaceText.value(f, v),
                            value -> training.put(f, value));
                    y += SLIDER_H + 3;
                }
            }
            case VAMPIRE -> {
                double now = d.training().getOrDefault(Field.FULL_POWER, 0.0);
                double v = training.getOrDefault(Field.FULL_POWER, now);
                chipRow(g, Component.translatable(Field.FULL_POWER.key()), List.of(
                        new Chip(RaceText.value(Field.FULL_POWER, 0), v < 1, null,
                                () -> training.put(Field.FULL_POWER, 0.0)),
                        new Chip(RaceText.value(Field.FULL_POWER, 1), v >= 1, null,
                                () -> training.put(Field.FULL_POWER, 1.0))), x, y, w);
            }
            default -> {
                double stageNow = d.training().getOrDefault(Field.STAGE, 1.0);
                double stage = training.getOrDefault(Field.STAGE, stageNow);
                double modeNow = d.training().getOrDefault(Field.MODE, 0.0);
                int modeChosen = (int) Math.round(training.getOrDefault(Field.MODE, modeNow));
                y += chipRow(g, Component.translatable(Field.STAGE.key()), stageChips((int) stage,
                        s -> training.put(Field.STAGE, (double) s)), x, y, w) + 2;
                chipRow(g, Component.translatable(Field.MODE.key()), modeChips(modeChosen, stage >= 3,
                        m -> training.put(Field.MODE, (double) m)), x, y, w);
            }
        }
    }

    private List<Row> raceRows(Details d) {
        List<Row> rows = new ArrayList<>();
        List<ResourceLocation> races = others(d);
        for (int i = 0; i < races.size(); i++) {
            ResourceLocation r = races.get(i);
            int index = i;
            rows.add(new Row(RaceText.race(r, host.has()), d.archived(r) ? Component.translatable(
                    "gui.rotp_twoh.race.returns") : null, null, () -> {
                        selected = index;
                        fullVampire = false;
                        pillarStage = 1;
                        mode = 0;
                    }, selected == i, null));
        }
        return rows;
    }

    private static List<ResourceLocation> others(Details d) {
        return d.destinations().stream().filter(r -> !r.equals(d.current())).toList();
    }

    private List<Row> weaknessRows(Details d) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < d.weaknesses().size(); i++) {
            RaceModel.Weakness wk = d.weaknesses().get(i);
            int index = i;
            Component line = null;
            if (wk.current() != null) {
                Component taken = wk.grades().stream().filter(gr -> gr.id().equals(wk.current())).findFirst()
                        .map(RaceModel.Grade::name).orElse(Component.literal(wk.current().toString()));
                line = Component.translatable("gui.rotp_twoh.race.weakness.taken", taken);
            }
            rows.add(new Row(wk.name(), line, null, () -> {
                selected = index;
                grade = null;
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
                    .findFirst().map(RaceModel.Weakness::name).orElse(Component.literal(wk.weakness().toString()));
            default -> Component.literal("?");
        };
    }

    /** The reader's own trainings kept aside: each with its values and a discard that asks twice. */
    private void archives(GuiGraphics g, Details d, int x, int y, int w, int bottom) {
        if (d.archives().isEmpty()) {
            PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.race.archives.none"), x, y + 2, w, INK_SOFT, bottom);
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
            case TRAINING -> RaceModel.trainingOrder(d, training);
            case RACE -> {
                List<ResourceLocation> races = others(d);
                yield selected >= 0 && selected < races.size() ? RaceModel.swap(d, races.get(selected), fullVampire,
                        pillarStage, mode) : null;
            }
            case WEAKNESS -> {
                if (selected < 0 || selected >= d.weaknesses().size()) {
                    yield null;
                }
                RaceModel.Weakness wk = d.weaknesses().get(selected);
                RaceModel.Grade gr = grade != null && wk.grades().contains(grade) ? grade : firstOpen(wk);
                yield gr != null ? new RaceModel.Suppress(wk.id(), gr.id()) : null;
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
        if (sliderDrag || Objects.equals(edit, previewed)) {
            return;
        }
        previewed = edit;
        if (edit != null) {
            RaceStore.previewSent(host.nonce(), host.kind(), host.row());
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
                // A refusal stays on show until the next choice: asking again at once would put a fresh quote over it.
                if (!RaceFeedback.refusal(q.phase(), q.code())) {
                    viewed = null;
                    previewed = null;
                }
            }
            default -> {}
        }
    }

    // ---------------------------------------------------------------------------------------------- detail
    @Nullable
    private static ResourceLocation opId(@Nullable Edit edit) {
        return switch (edit) {
            case RaceModel.Train t -> t.operation().id();
            case RaceModel.Swap s -> ResourceLocation.fromNamespaceAndPath("rotp_twoh", "race_change");
            case RaceModel.Suppress s -> ResourceLocation.fromNamespaceAndPath("rotp_twoh", "race_trait/weakness");
            case null, default -> null;
        };
    }

    private static boolean oneTime(@Nullable Edit edit) {
        return edit instanceof RaceModel.Train t && t.operation().stand();
    }

    private int controlsHeight(Details d, int w) {
        return switch (section) {
            case RACE -> {
                List<ResourceLocation> races = others(d);
                if (selected < 0 || selected >= races.size()) {
                    yield 0;
                }
                ResourceLocation r = races.get(selected);
                int h = 0;
                if (RaceModel.VAMPIRE.equals(r)) {
                    h += chipsHeight(List.of(new Chip(RaceText.value(Field.FULL_POWER, 0), false, null, () -> {}),
                            new Chip(RaceText.value(Field.FULL_POWER, 1), false, null, () -> {})), 0, w,
                            PageDraw.width(Component.translatable(Field.FULL_POWER.key())) + 6) + 2;
                }
                if (RaceModel.PILLAR.equals(r)) {
                    h += chipsHeight(stageChips(1, s -> {}), 0, w, PageDraw.width(Component.translatable(
                            Field.STAGE.key())) + 6) + 2;
                }
                if (RaceModel.PILLAR.equals(r) || RaceModel.ULTIMATE.equals(r)) {
                    h += chipsHeight(modeChips(0, true, m -> {}), 0, w, PageDraw.width(Component.translatable(
                            Field.MODE.key())) + 6) + 2;
                }
                yield h + 3 * 10 + 2;
            }
            case WEAKNESS -> selected >= 0 && selected < d.weaknesses().size()
                    ? chipsHeight(gradeChips(d.weaknesses().get(selected)), 0, w, 0) + 3 : 0;
            case STAND -> selected >= 0 ? SLIDER_H + 3 : 0;
            default -> 0;
        };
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
        if (oneTime(edit)) {
            h += PageDraw.wrapHeight(Component.translatable("gui.rotp_twoh.race.one_time"), w);
        }
        Component why = q != null ? RaceText.code(q.code()) : null;
        if (why != null) {
            h += PageDraw.bandHeight(why, w) + 2;
        }
        return h + 4 + 18;
    }

    private void detail(GuiGraphics g, Details d, @Nullable Edit edit, @Nullable Quote q, int x, int y, int w,
            int bottom) {
        y += controls(g, d, x, y, w);
        // the limits wait over the price line
        hover.zone(g, x, y, w, 10, limits(opId(edit)));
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
                PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.charge", OwText.oneDecimal(
                        q.ticks() / 20.0)), x, y + 11, INK_SOFT);
            }
            y += 21;
        }
        if (oneTime(edit)) {
            y += PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.race.one_time"), x, y, w, INK_SOFT, bottom);
        }
        Component why = q != null ? RaceText.code(q.code()) : null;
        if (why != null) {
            PageDraw.band(g, x, y, w, why, PaperKit.Glyph.LOCK, INK_SOFT, null);
        }
        int by = bottom - 18;
        boolean armed = q != null && q.phase() == RaceModel.Phase.ARMED;
        if (armed) {
            Component cancel = Component.translatable("gui.rotp_twoh.page.cancel");
            int cw = Math.max(44, PageDraw.buttonWidth(cancel, false));
            PageDraw.button(g, cancel, x, by, cw, 18, true, hover(x, by, cw, 18), null);
            click(x, by, cw, 18, () -> choose(() -> OwRequests.raceDisarm(host.nonce(), host.kind(), host.row())));
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.race.armed"), x + cw + 4, by + 5,
                    w - cw - 4, INK);
            return;
        }
        Component label = Component.translatable(section == Section.RESTORE ? "gui.rotp_twoh.race.restore"
                : "gui.rotp_twoh.page.inscribe");
        int bw = Math.max(44, PageDraw.buttonWidth(label, false));
        boolean can = edit != null && ok && q.affordable();
        PageDraw.button(g, label, x, by, bw, 18, can, can && hover(x, by, bw, 18), null);
        if (can) {
            Edit armedEdit = edit;
            click(x, by, bw, 18, () -> choose(() -> OwRequests.raceArm(host.nonce(), host.kind(), host.row(),
                    armedEdit)));
        }
    }

    /** The section's own controls above the price: a race's start, a weakness's grade, a Stand row's slider. */
    private int controls(GuiGraphics g, Details d, int x, int y, int w) {
        int top = y;
        switch (section) {
            case RACE -> {
                List<ResourceLocation> races = others(d);
                if (selected < 0 || selected >= races.size()) {
                    return 0;
                }
                ResourceLocation r = races.get(selected);
                if (RaceModel.VAMPIRE.equals(r)) {
                    y += chipRow(g, Component.translatable(Field.FULL_POWER.key()), List.of(
                            new Chip(RaceText.value(Field.FULL_POWER, 0), !fullVampire, null, () -> fullVampire = false),
                            new Chip(RaceText.value(Field.FULL_POWER, 1), fullVampire, null, () -> fullVampire = true)),
                            x, y, w) + 2;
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
                Component now = RaceText.race(d.current(), host.has());
                PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.race.now", now), x, y, w, INK_SOFT);
                PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.race.after", after(r)), x, y + 10, w, INK);
                Component third = d.archived(r) ? Component.translatable("gui.rotp_twoh.race.returns")
                        : RaceModel.HUMAN.equals(d.current()) ? null : Component.translatable("gui.rotp_twoh.race.keeps",
                                now);
                if (third != null) {
                    PageDraw.fitText(g, third, x, y + 20, w, INK_SOFT);
                }
                y += 3 * 10 + 2;
            }
            case WEAKNESS -> {
                if (selected >= 0 && selected < d.weaknesses().size()) {
                    y += chipRow(g, Component.empty(), gradeChips(d.weaknesses().get(selected)), x, y, w) + 3;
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

    /** What the race would be after the change, with how it starts. */
    private Component after(ResourceLocation r) {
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
