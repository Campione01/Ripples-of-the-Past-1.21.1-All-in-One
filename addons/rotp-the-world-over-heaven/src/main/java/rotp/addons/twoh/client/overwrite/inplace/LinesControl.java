package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.inplace.LineList.Click;
import rotp.addons.twoh.client.overwrite.inplace.LineList.Kind;
import rotp.addons.twoh.client.overwrite.inplace.LineList.Row;
import rotp.addons.twoh.client.overwrite.inplace.LineList.Setting;
import rotp.addons.twoh.client.overwrite.inplace.LineList.Spot;
import rotp.addons.twoh.client.overwrite.inplace.WordsLayout.Said;
import rotp.addons.twoh.client.overwrite.line.LineAnswer;
import rotp.addons.twoh.client.overwrite.line.LineChange;
import rotp.addons.twoh.client.overwrite.line.LineClass;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.line.TruthLine;
import rotp.addons.twoh.client.overwrite.line.TruthLines;

import net.minecraft.network.chat.Component;

/**
 * What scrolling, clicking and the number keys do to the words beside a target. It knows where the player is among the rows
 * of a {@link LineList} and nothing of keys, events or drawing; every method says whether it took what the player did, and
 * what it did not take stays his.
 * <p>
 * Asleep there is only what is told of the target. The right button folds the words then, and the first notch of the scroll
 * shows what can be rewritten. From there on the scroll goes from row to row, a left click goes into the one he is on, or
 * writes it when there is nothing left to choose, after which the words are asleep again, and a right click goes one step
 * back.
 */
final class LinesControl {
    enum Mode {
        /** Shown only: the left button and the number keys are the player's. */
        ASLEEP,
        /** He goes along what can be rewritten. */
        AWAKE,
        /** He is among the values of one of these: the words stand still for it, and a hit does not fold them away. */
        OPENED
    }

    /** What the words cannot do by themselves. */
    interface Host {
        void close();

        /**
         * He is back at the target from a thing in it, {@code byHim} with the right button or by a write that took it away; or
         * the words are closed by that button.
         */
        void steppedBack(boolean byHim);

        /** The window to pick from many by their pictures, for this way of this line. */
        void openWindow(String line, String way);

        /**
         * A press on this row did nothing, for the reason that stands beside it, or else for {@code why}, which is about
         * something else than this row.
         */
        void refused(String row, @Nullable Component why);

        /** What this line says now was just written, or with {@code undone} is nothing he wrote any more. */
        void written(String line, boolean undone);
    }

    /** What a line says since he wrote it, and what it said before he first did. */
    private record Made(Component says, Component before) {}

    /** The most that is told of a target besides its name and what he wrote of it. */
    static final int MOST_FACTS = 5;
    /** A row has to be there for this many ticks before a click writes it: the second click of two meant neither. */
    static final int READ_TICKS = 5;

    private final TruthLines source;
    private final Host host;
    private Mode mode = Mode.ASLEEP;
    private LineList list;
    private List<Row> rows = List.of();
    /** There was too much for one list as he began to choose: its classes come first. */
    private boolean classes;
    /** The class he has gone into; null while he is in none. */
    @Nullable
    private LineClass kind;
    /** The row whose values he is among; "" for none. */
    private String open = "";
    private String lit = "";
    /** The line that is set up for the row he is on, or for the window; "" for none. */
    private String drafted = "";
    /** That was pressed, and there is no answer yet. */
    private boolean pressed;
    /**
     * He has tried to write what he is on in vain. Only then is it said why; until then a row that cannot be written looks like
     * any other, and he is told nothing he has not run into.
     */
    private boolean vain;
    /** Where the rows are those of a thing in the target, the line that led to it. */
    @Nullable
    private String door;
    /** Since the rows came up that he is among. */
    private int readTicks;
    /** Since a write of his has gone through. */
    private int writtenTicks = READ_TICKS;
    /** The last answer that was seen; an older one does nothing. */
    private int answered;
    /** What writes of his have made, by their lines, as long as nothing else has changed it. */
    private final Map<String, Made> made = new HashMap<>();

    LinesControl(TruthLines source, Host host) {
        this.source = source;
        this.host = host;
        list = new LineList(source.lines());
        door = source.door();
        source.lines().forEach(line -> answered = Math.max(answered, serial(line)));
        arrange();
    }

    Mode mode() {
        return mode;
    }

    /** The row he is on; "" while the words sleep. */
    String lit() {
        return mode == Mode.ASLEEP ? "" : lit;
    }

    /** All that can stand in the rows. */
    LineList list() {
        return list;
    }

    /** What the rows say now, from the top, and what the one he is on would cost: that is asked for here. */
    List<Said> said() {
        return rows.stream().map(this::said).toList();
    }

    private Said said(Row row) {
        boolean on = row.id().equals(lit());
        TruthLine told = row.kind() == Kind.FACT ? source.line(row.id()) : null;
        TruthLine line = on ? source.line(row.line()) : null;
        LineOffer offer = line != null && row.click() == Click.WRITES && !line.run().sent() ? source.offer(row.line(), row.way())
                : null;
        // while others are chosen he cannot turn to it, and where there is little room it is not there
        boolean aside = told != null && !row.id().equals(TruthLine.EXISTENCE) && !row.id().equals(open)
                && (mode == Mode.OPENED || row.click() == Click.NOTHING);
        return new Said(isIdle(row) ? row.withoutWords() : row, mode != Mode.ASLEEP, on || row.id().equals(open), aside,
                told == null ? null : former(told), offer, on && vain ? why(row, line, offer)
                        : told != null && told.answer() != null && told.answer().done() ? told.answer().words() : null);
    }

    /** Whether this is the switch for all that is written there, and he is on something that nothing is asked about. */
    private boolean isIdle(Row row) {
        Row on = row.kind() == Kind.SWITCH ? row(lit) : null;
        return on != null && on.kind() != Kind.FACT && on.kind() != Kind.CLASS && list.asks(on) == null;
    }

    /** Why the press on a row did nothing; null where there are no words for it. {@code line}: what the press was for. */
    @Nullable
    private static Component why(Row row, @Nullable TruthLine line, @Nullable LineOffer offer) {
        if (row.lock() != null) {
            return row.lock();
        }
        if (line == null || offer == null || offer.state() == LineOffer.State.SHORT) {
            // a price that is too high says it by its colour
            return null;
        }
        return line.answer() != null && !line.answer().done() ? line.answer().words() : offer.reason();
    }

    // ---------------------------------------------------------------------------------------------- the player
    /** One notch, {@code up} away from him; {@code fine} asks for single steps. */
    boolean scroll(boolean up, boolean fine) {
        if (mode == Mode.ASLEEP) {
            return begin(LinesControl::isBelow);
        }
        Row on = row(lit);
        if (on == null || busy()) {
            return true;
        }
        String amount = fine ? list.amount(on) : null;
        if (amount != null) {
            vain = false;
            source.change(on.line(), on.way(), amount, new LineChange.Turn(up ? 1 : -1, true));
            arrange();
            toDrafted();
        }
        else {
            goTo(inReach().indexOf(on) + (up ? -1 : 1));
        }
        return true;
    }

    /** Puts him on the row at this place among those he can be on, or on the last one that way. */
    private void goTo(int place) {
        List<Row> there = inReach();
        if (!there.isEmpty()) {
            vain = false;
            go(there.get(Math.clamp(place, 0, there.size() - 1)));
        }
    }

    /** Whether a row stands below what is told of the target. */
    private static boolean isBelow(Row row) {
        return row.kind() != Kind.FACT;
    }

    /**
     * Shows what can be rewritten and puts him on the first row that {@code which} takes, else on the first there is. Where
     * nothing can be rewritten it does nothing and returns false.
     */
    private boolean begin(Predicate<Row> which) {
        renew();
        mode = Mode.AWAKE;
        classes = list.many();
        kind = null;
        open = "";
        vain = false;
        readTicks = 0;
        arrange();
        List<Row> there = inReach();
        if (there.isEmpty()) {
            sleep();
            return false;
        }
        go(there.stream().filter(which).findFirst().orElse(there.getFirst()));
        return true;
    }

    /** The rows he can be on now. */
    private List<Row> inReach() {
        return rows.stream().filter(row -> mode != Mode.OPENED ? row.click() != Click.NOTHING
                : row.kind() == Kind.VALUE || row.kind() == Kind.BACK || row.kind() == Kind.SWITCH).toList();
    }

    @Nullable
    private Row row(String id) {
        return rows.stream().filter(row -> row.id().equals(id)).findFirst().orElse(null);
    }

    /** What he is on is pressed already. */
    private boolean busy() {
        TruthLine line = source.line(drafted);
        return line != null && line.run().busy();
    }

    /**
     * Puts him on this row. What a click there would write is set up, so that it can say its price. On a switch what was set up
     * stays: he turns it for that.
     */
    private void go(Row to) {
        lit = to.id();
        if (to.kind() != Kind.SWITCH) {
            draft(to.click() == Click.WRITES ? to.line() : "", to.way(), to.set());
        }
        arrange();
    }

    /** Sets this way of this line up, and drops what was set up on another one; {@code line} "" for none. */
    private void draft(String line, String way, @Nullable Setting set) {
        if (!drafted.isEmpty() && !drafted.equals(line)) {
            source.choose(drafted, "");
        }
        drafted = line;
        pressed = false;
        if (!line.isEmpty()) {
            source.choose(line, way);
            if (set != null) {
                source.change(line, way, set.control(), set.change());
            }
        }
    }

    /** On the value that is set up. */
    private void toDrafted() {
        inReach().stream().filter(Row::drafted).findFirst().ifPresent(row -> lit = row.id());
    }

    /** A number key, from 1, for the rows he can be on. One without a row stays the player's. */
    boolean digit(int number) {
        if (mode == Mode.ASLEEP || number < 1 || number > inReach().size()) {
            return false;
        }
        if (!busy()) {
            goTo(number - 1);
        }
        return true;
    }

    /** The left button. */
    boolean press() {
        if (mode == Mode.ASLEEP) {
            // the second click of two was for what is written by now, and is no blow
            return writtenTicks < READ_TICKS;
        }
        Row on = row(lit);
        if (on != null && !busy()) {
            press(on);
        }
        return true;
    }

    private void press(Row on) {
        if (on.lock() != null) {
            refused(null);
            return;
        }
        switch (on.click()) {
            case OPENS -> open(on);
            case PICKS -> openWindow(on.line(), on.way());
            case WRITES -> {
                if (readTicks >= READ_TICKS) {
                    write(on);
                }
            }
            case TURNS -> {
                source.change(on.line(), on.way(), on.set().control(), on.set().change());
                arrange();
            }
            case NOTHING -> {}
        }
    }

    /** Goes into a row, onto the first in it that is not so already. */
    private void open(Row on) {
        LineClass in = LineList.kind(on);
        Row only = in == null ? on : list.only(in);
        if (in != null) {
            kind = in;
        }
        open = only == null ? "" : only.id();
        mode = open.isEmpty() ? Mode.AWAKE : Mode.OPENED;
        vain = false;
        readTicks = 0;
        arrange();
        List<Row> there = inReach().stream().filter(LinesControl::isBelow).toList();
        there.stream().filter(row -> !row.now()).findFirst().or(() -> there.stream().findFirst()).ifPresent(this::go);
    }

    private void write(Row row) {
        LineOffer offer = source.offer(row.line(), row.way());
        LinePress press = source.write(row.line(), row.way());
        pressed = press.taken();
        if (press.kind() == LinePress.Kind.REFUSED) {
            refused(press.untold(offer));
        }
    }

    private void refused(@Nullable Component why) {
        vain = true;
        host.refused(lit, why);
    }

    /**
     * The button that picks a block: the window that belongs to what he is on. Where there is none it is taken all the same,
     * so that no hotbar slot changes under his words.
     */
    boolean whole() {
        Row on = mode == Mode.ASLEEP || busy() ? null : row(lit);
        Spot window = on == null ? null : list.window(on, open);
        if (window != null) {
            openWindow(window.line().id(), window.way().id());
        }
        return mode != Mode.ASLEEP;
    }

    private void openWindow(String line, String way) {
        vain = false;
        draft(line, way, null);
        arrange();
        host.openWindow(line, way);
    }

    /** The right button. It is never a blow of the Stand while words stand there, so it is taken in every mode. */
    boolean back() {
        if (mode != Mode.ASLEEP && stepBack()) {
            return true;
        }
        if (source.stepOut()) {
            String led = door;
            door = null;
            drafted = "";
            begin(row -> list.window(row, "") instanceof Spot spot && spot.line().id().equals(led));
        }
        else {
            host.close();
        }
        host.steppedBack(true);
        return true;
    }

    /** From the values to what they are of, and from an operation to its class; false where there is nothing to go back to. */
    private boolean stepBack() {
        return stepBack(this::go);
    }

    /** The same, {@code onto} putting him on the row he comes from. */
    private boolean stepBack(Consumer<Row> onto) {
        if (mode == Mode.AWAKE && kind == null) {
            return false;
        }
        LineClass was = kind;
        String from = open;
        if (mode == Mode.AWAKE || was != null && list.only(was) != null) {
            kind = null;
        }
        open = "";
        mode = Mode.AWAKE;
        vain = false;
        arrange();
        List<Row> there = inReach();
        there.stream().filter(row -> kind != was ? LineList.kind(row) == was : row.id().equals(from)).findFirst()
                .or(() -> there.stream().findFirst()).ifPresent(onto);
        return true;
    }

    /** Nothing is chosen any more, as when the words came up. */
    private void sleep() {
        draft("", "", null);
        mode = Mode.ASLEEP;
        kind = null;
        open = "";
        vain = false;
        arrange();
    }

    // ---------------------------------------------------------------------------------------------- the facts
    /** Once a tick: keeps to the facts there are now, and closes what he wrote when that has gone through. */
    void tick() {
        readTicks++;
        writtenTicks++;
        int known = answered;
        boolean done = false;
        for (TruthLine each : source.lines()) {
            Made his = made.get(each.id());
            // while a write of his is on its way, the target may show it before the answer is there
            if (his != null && !each.run().busy() && !each.says().equals(his.says())) {
                made.remove(each.id());
            }
            if (serial(each) > known) {
                answered = Math.max(answered, serial(each));
                boolean on = mode != Mode.ASLEEP && each.id().equals(drafted);
                if (each.answer().done()) {
                    done |= on;
                    make(each, his);
                    host.written(each.id(), !written(each));
                }
                else if (on) {
                    // it waited for its price, or the server would not have it
                    pressed = false;
                    refused(null);
                }
            }
        }
        // what he wrote may take its line away before the answer is there, and one that goes on by itself has none
        TruthLine at = source.line(drafted);
        done |= pressed && (at == null || !at.run().busy() && at.chosen().isEmpty());
        boolean moved = !Objects.equals(door, source.door());
        if (done || moved) {
            sleep();
            writtenTicks = done || door != null ? 0 : writtenTicks;
        }
        if (moved) {
            door = source.door();
            if (door != null) {
                begin(LinesControl::isBelow);
            }
            else {
                host.steppedBack(false);
            }
        }
        settle();
    }

    /** The rows by what there is now. He stays on his or at its place; what he has picked in the window stands open. */
    private void settle() {
        int at = inReach().stream().map(Row::id).toList().indexOf(lit);
        arrange();
        if (mode == Mode.ASLEEP || busy()) {
            return;
        }
        String picked = list.picked(drafted);
        if (picked != null) {
            LineClass its = list.kind(picked);
            kind = classes || its == LineClass.PAST ? its : null;
            open = picked;
            mode = Mode.OPENED;
            arrange();
            Row on = row(lit);
            if (on == null || on.kind() != Kind.SWITCH) {
                toDrafted();
            }
        }
        // in the window he has turned to a tab with nothing picked yet: the line stays set up for what he picks there
        boolean picking = list.picking(drafted);
        while (inReach().isEmpty()) {
            if (!stepBack(picking ? row -> lit = row.id() : this::go)) {
                sleep();
                return;
            }
        }
        if (inReach().stream().noneMatch(row -> row.id().equals(lit))) {
            goTo(at);
        }
    }

    /**
     * Keeps what a write of his has made of a line, and nothing of one he took back.
     *
     * @param last what an earlier write of his had made of it; null for none
     */
    private void make(TruthLine line, @Nullable Made last) {
        LineAnswer answer = line.answer();
        if (answer.undone()) {
            made.remove(line.id());
        }
        else {
            boolean again = last != null && last.says().equals(answer.before());
            made.put(line.id(), new Made(line.says(), again ? last.before() : answer.before()));
        }
    }

    /**
     * What a line said until he first wrote it anew, also where that leaves nothing to take back, as with health; as long as it
     * is still what he wrote and he has not turned to it again. Empty where it had nothing to say. Null for one he has not
     * written, and for one that says the same again.
     */
    @Nullable
    private Component former(TruthLine line) {
        LineAnswer answer = line.answer();
        Made his = made.get(line.id());
        Component before = line.before() != null ? line.before()
                : his != null && answer != null && answer.done() ? his.before() : null;
        return line.says().equals(before) ? null : before;
    }

    /** Whether it says what he wrote, and not again what it said before; that may be something nobody knows any more. */
    private boolean written(TruthLine line) {
        return former(line) != null || line.before() == null && line.rewritten();
    }

    /** What is told now: all that he wrote, and not too much of the rest. */
    private List<Row> facts() {
        List<Row> told = new ArrayList<>();
        int plain = 0;
        for (TruthLine line : source.lines()) {
            boolean his = written(line);
            // what he has only just written he sees also where nobody is told of it otherwise: full health, what is over
            boolean isTold = line.isTold() || his && made.containsKey(line.id()) && !line.says().getString().isEmpty();
            if (isTold && (his || line.id().equals(TruthLine.EXISTENCE) || plain++ < MOST_FACTS)) {
                told.add(LineList.fact(line, his));
            }
        }
        return told;
    }

    private void renew() {
        if (list.lines() != source.lines()) {
            list = new LineList(source.lines());
        }
    }

    /** The rows by the facts there are and by where he is. */
    private void arrange() {
        renew();
        List<Row> now = facts();
        if (mode == Mode.OPENED) {
            Row operation = list.operation(open);
            if (operation != null) {
                now.add(operation);
            }
            int at = now.stream().map(Row::id).toList().indexOf(open);
            if (at >= 0) {
                now.addAll(at + 1, list.values(open));
            }
        }
        else if (mode == Mode.AWAKE) {
            now.addAll(classes && kind == null ? list.classes() : list.operations(kind));
        }
        rows = List.copyOf(now);
    }

    private static int serial(TruthLine line) {
        LineAnswer answer = line.answer();
        return answer == null ? 0 : answer.serial();
    }
}
