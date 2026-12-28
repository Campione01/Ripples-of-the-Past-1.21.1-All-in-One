package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.line.LineChange;
import rotp.addons.twoh.client.overwrite.line.LineClass;
import rotp.addons.twoh.client.overwrite.line.LineControl;
import rotp.addons.twoh.client.overwrite.line.LinePlace;
import rotp.addons.twoh.client.overwrite.line.LineWay;
import rotp.addons.twoh.client.overwrite.line.TruthLine;

import net.minecraft.network.chat.Component;

/**
 * The words beside a target as rows below each other: what is told of it and, once he chooses, what can be rewritten of it.
 * Up to {@link #AT_ONCE} operations stand there together; of more there are their classes first, which he goes into. What
 * needs a value has its values below it. It says what each row is and what a click on it does; where he is among them is up
 * to {@link LinesControl}. Pure, made anew for other lines.
 */
final class LineList {
    enum Kind {
        /** Something that is told of the target. */
        FACT,
        CLASS,
        OPERATION,
        /** What the open row above it can be set to. */
        VALUE,
        /** The way back of what is open. */
        BACK,
        /** What goes for all that he writes here, as far as there is something to ask about it. */
        SWITCH
    }

    /** What a click on a row does. */
    enum Click {
        NOTHING,
        /** Shows what is in it: the operations of a class, the values of an operation, the way back of a fact. */
        OPENS,
        /** Opens the window to pick from by pictures. */
        PICKS,
        WRITES,
        TURNS
    }

    /** What is set on a way for a row. */
    record Setting(String control, LineChange change) {}

    /**
     * @param id      stays the same as long as the row does; that of a fact is the id of its line
     * @param gold    he wrote what it says, or it is on
     * @param line    a click is for this line and
     * @param way     this way of it; {@code ""} for both where it is for none
     * @param set     what that way is set to for it first; null for nothing
     * @param drafted the way is set to it now
     * @param now     the target has this value already
     * @param lock    why a click cannot open anything; null when it can, and for a row that writes: its offer tells that
     */
    record Row(String id, Kind kind, Component words, boolean gold, Click click, String line, String way, @Nullable Setting set,
            boolean drafted, boolean now, @Nullable Component lock) {
        private Row(String id, Kind kind, Component words, boolean gold, Click click, @Nullable Spot to) {
            this(id, kind, words, gold, click, to == null ? "" : to.line().id(), to == null ? "" : to.way().id(), null, false,
                    false, to == null || click == Click.WRITES ? null : to.way().lock());
        }

        /** Its place, with nothing to be read there: no other row moves for it. */
        Row withoutWords() {
            return new Row(id, kind, Component.empty(), gold, click, line, way, set, drafted, now, lock);
        }
    }

    /** A way with the line it is of. */
    record Spot(TruthLine line, LineWay way) {
        private boolean chosen() {
            return line.chosen().equals(way.id());
        }

        private boolean picked() {
            return pictures(way) && ((LineControl.Picker) first(way)).picked();
        }
    }

    private record Operation(LinePlace place, List<Spot> ways) {
        /** Its name is what was, and not what a click would make of it: that stands below it in any case. */
        boolean tells() {
            return place.kind() == LineClass.PAST;
        }
    }

    /** So many operations stand together; the past counts as one of them, for it is always a class. */
    static final int AT_ONCE = 6;
    private static final String CLASS = "/class/", OPERATION = "/operation/", SWITCH = "/switch/", VALUE = ">";

    private final List<TruthLine> lines;
    /** By the ids of their rows. */
    private final Map<String, Operation> operations = new LinkedHashMap<>();

    LineList(List<TruthLine> lines) {
        this.lines = lines;
        Predicate<TruthLine> existence = line -> line.id().equals(TruthLine.EXISTENCE);
        // what it is comes last: of something else nothing of the rest is left
        Stream.concat(lines.stream().filter(existence.negate()), lines.stream().filter(existence)).flatMap(LineList::ways)
                .filter(spot -> spot.way().place() != null && canBeSet(spot.way())).forEach(spot -> {
                    LinePlace at = spot.way().place();
                    operations.computeIfAbsent(OPERATION + at.id(), id -> new Operation(at, new ArrayList<>())).ways().add(spot);
                });
    }

    /** What it was made of. */
    List<TruthLine> lines() {
        return lines;
    }

    private static Stream<Spot> ways(TruthLine line) {
        return line.ways().stream().map(way -> new Spot(line, way));
    }

    @Nullable
    private static LineControl first(LineWay way) {
        return way.controls().isEmpty() ? null : way.controls().getFirst();
    }

    /** What has to be typed, or looked up by a name, is for the book. */
    private static boolean canBeSet(LineWay way) {
        return switch (first(way)) {
            case LineControl.Picker picker -> picker.picked() || picker.window() != null;
            case LineControl.Typed typed -> !typed.text().isEmpty() && typed.problem() == null;
            case null, default -> true;
        };
    }

    /** Whether a way is about something known by its picture, which the window has all of. */
    static boolean pictures(LineWay way) {
        return first(way) instanceof LineControl.Picker picker && picker.window() != null;
    }

    /** The first of them that can be taken, else the first at all; null for none. */
    @Nullable
    private static Spot first(Stream<Spot> spots) {
        List<Spot> all = spots.toList();
        return all.stream().filter(spot -> spot.way().lock() == null).findFirst().orElse(all.isEmpty() ? null : all.getFirst());
    }

    // ---------------------------------------------------------------------------------------------- the rows
    /** What is told of this line; {@code gold}: he wrote it. */
    static Row fact(TruthLine line, boolean gold) {
        Spot back = first(own(line).filter(spot -> spot.way().undo()));
        Spot window = first(own(line).filter(spot -> pictures(spot.way())));
        return new Row(line.id(), Kind.FACT, line.says(), gold, back != null ? Click.OPENS : window != null ? Click.PICKS
                : Click.NOTHING, back != null ? back : window);
    }

    /** The ways that stand at their line: those in no list, and the way back of what is told. */
    private static Stream<Spot> own(TruthLine line) {
        return ways(line).filter(spot -> spot.way().place() == null || spot.way().undo() && !line.usual());
    }

    /** Whether there are too many operations for one list. */
    boolean many() {
        int past = in(LineClass.PAST).size();
        return operations.size() - past + Math.min(past, 1) > AT_ONCE;
    }

    private List<Operation> in(LineClass kind) {
        return operations.values().stream().filter(each -> each.place().kind() == kind).toList();
    }

    /** The classes that hold something. */
    List<Row> classes() {
        return Stream.of(LineClass.values()).filter(kind -> !in(kind).isEmpty()).map(this::row).toList();
    }

    private Row row(LineClass kind) {
        Row only = only(kind);
        return new Row(CLASS + kind.name(), Kind.CLASS, kind.words(), false, only == null ? Click.OPENS : only.click(),
                only == null ? null : first(in(kind).getFirst().ways().stream()));
    }

    /**
     * The operation that this class leads to at once, for it has no other one; null where it has, and where a click there would
     * write: that has to be read first.
     */
    @Nullable
    Row only(LineClass kind) {
        List<Operation> in = in(kind);
        Row only = in.size() == 1 ? row(in.getFirst()) : null;
        return only == null || only.click() == Click.WRITES ? null : only;
    }

    /** The class whose row this is; null for any other row. */
    @Nullable
    static LineClass kind(Row row) {
        return row.kind() == Kind.CLASS ? LineClass.valueOf(row.id().substring(CLASS.length())) : null;
    }

    /** The class of the operation with this row; null for any other row, and for one that is gone. */
    @Nullable
    LineClass kind(String row) {
        Operation of = operations.get(row);
        return of == null ? null : of.place().kind();
    }

    /** What is in this class, or with null everything in one list. */
    List<Row> operations(@Nullable LineClass kind) {
        List<Operation> in = kind != null ? in(kind) : operations.values().stream()
                .filter(each -> each.place().kind() != LineClass.PAST).toList();
        List<Row> rows = new ArrayList<>(in.stream().map(LineList::row).toList());
        if (kind == null && !in(LineClass.PAST).isEmpty()) {
            rows.add(row(LineClass.PAST));
        }
        withSwitch(rows);
        return rows;
    }

    /** The operation with this row; null when there is none (any more). */
    @Nullable
    Row operation(String row) {
        Operation of = operations.get(row);
        return of == null ? null : row(of);
    }

    private static Row row(Operation of) {
        List<Spot> ways = of.ways();
        boolean gold = ways.stream().anyMatch(spot -> spot.way().undo());
        Click click = gold || of.tells() ? Click.OPENS : windows(ways) ? Click.PICKS
                : ways.size() == 1 && isSet(ways.getFirst().way()) ? Click.WRITES : Click.OPENS;
        return new Row(OPERATION + of.place().id(), Kind.OPERATION, of.place().name(), gold, click, first(ways.stream()));
    }

    /** Whether nothing has to be chosen for it first. */
    private static boolean isSet(LineWay way) {
        return switch (first(way)) {
            case LineControl.Choice choice -> choice.options().isEmpty();
            case LineControl.Amount amount -> false;
            case null, default -> true;
        };
    }

    /** Whether all of them are picked in the window: that has a tab for each, and they need no rows. */
    private static boolean windows(List<Spot> ways) {
        return ways.stream().allMatch(spot -> pictures(spot.way()));
    }

    /** The switch that goes for all that is written there comes last, once, if one of these rows has it. */
    private void withSwitch(List<Row> rows) {
        rows.stream().map(this::asks).filter(Objects::nonNull).findFirst().ifPresent(rows::add);
    }

    /**
     * The switch that goes for what this row writes, as a row of its own; null where nothing is asked about that. Of a row that
     * leads to several ways the first counts that he would come to.
     */
    @Nullable
    Row asks(Row row) {
        Operation of = operations.get(row.id());
        Spot spot = first((of != null ? of.ways().stream() : of(row.line()).filter(each -> each.way().id().equals(row.way())))
                .filter(each -> !each.way().undo()));
        return spot == null ? null : spot.way().controls().stream().filter(LineControl.Switch.class::isInstance)
                .map(LineControl.Switch.class::cast).filter(LineControl.Switch::shared).findFirst()
                .map(one -> new Row(SWITCH + one.id(), Kind.SWITCH, one.name(), one.on(), Click.TURNS, spot.line().id(),
                        spot.way().id(), new Setting(one.id(), new LineChange.Pick(one.id())), false, false, one.lock()))
                .orElse(null);
    }

    // ---------------------------------------------------------------------------------------------- what is in a row
    /** What this operation can be set to, or the way back of this fact; none when it has none (any more). */
    List<Row> values(String row) {
        Operation of = operations.get(row);
        List<Spot> ways = of != null ? of.ways()
                : lines.stream().filter(line -> line.id().equals(row)).flatMap(LineList::own).toList();
        boolean windows = windows(ways) && !(of != null && of.tells());
        Spot back = first(ways.stream().filter(spot -> spot.way().undo()));
        List<Row> out = new ArrayList<>();
        for (Spot spot : ways) {
            if (spot.way().undo() ? spot == back : !windows || spot.picked() && spot.chosen()) {
                values(row + VALUE + spot.way().id(), spot, out);
            }
        }
        withSwitch(out);
        return out;
    }

    private static void values(String id, Spot spot, List<Row> out) {
        LineWay way = spot.way();
        switch (first(way)) {
            case LineControl.Choice choice when !choice.options().isEmpty() -> choice.options().forEach(option -> out.add(value(
                    id + VALUE + option.id(), spot, option.word(), new Setting(choice.id(), new LineChange.Pick(option.id())),
                    option.id().equals(choice.chosen()), false)));
            case LineControl.Amount amount -> {
                int from = out.size();
                amount.stops().forEach(stop -> out.add(value(id + VALUE + stop.id(), spot, stop.word(), new Setting(amount.id(),
                        new LineChange.Pick(stop.id())), stop.chosen(),
                        amount.present() != null && amount.present().fraction() == stop.fraction())));
                if (spot.chosen() && amount.stops().stream().noneMatch(LineControl.Stop::chosen)) {
                    // set by single steps it stands between two of them
                    long more = amount.stops().stream().filter(stop -> stop.fraction() > amount.set().fraction()).count();
                    out.add(from + (int) more, value(id, spot, amount.set().word(), null, true, false));
                }
            }
            case null, default -> out.add(value(id, spot, way.says(), null, true, false));
        }
    }

    private static Row value(String id, Spot spot, Component words, @Nullable Setting set, boolean isSet, boolean now) {
        boolean picks = pictures(spot.way()) && !spot.picked();
        return new Row(id, spot.way().undo() ? Kind.BACK : Kind.VALUE, words, false, picks ? Click.PICKS : Click.WRITES,
                spot.line().id(), spot.way().id(), set, isSet && spot.chosen(), now, picks ? spot.way().lock() : null);
    }

    /** The control that single steps move on this row; null where it is no amount. */
    @Nullable
    String amount(Row row) {
        return row.kind() != Kind.VALUE ? null : of(row.line()).filter(spot -> spot.way().id().equals(row.way()))
                .map(spot -> first(spot.way())).filter(LineControl.Amount.class::isInstance).map(LineControl::id).findFirst()
                .orElse(null);
    }

    private Stream<Spot> of(String line) {
        return lines.stream().filter(each -> each.id().equals(line)).flatMap(LineList::ways);
    }

    /** Every row that can come up, for how wide they get. */
    List<Row> all() {
        List<Row> all = new ArrayList<>(classes());
        operations.forEach((id, of) -> {
            all.add(row(of));
            all.addAll(values(id));
        });
        return all;
    }

    // ---------------------------------------------------------------------------------------------- the window
    /** The row that is open for what he has picked in the window for this line; null while nothing is. */
    @Nullable
    String picked(String line) {
        return of(line).filter(spot -> spot.chosen() && spot.picked()).map(spot -> spot.way().place() == null ? line
                : OPERATION + spot.way().place().id()).findFirst().orElse(null);
    }

    /** Whether this line stands on a way of the window for which he has picked nothing yet. */
    boolean picking(String line) {
        return of(line).anyMatch(spot -> spot.chosen() && pictures(spot.way()) && !spot.picked());
    }

    /**
     * What the window that belongs to this row is for: its own way, or the first there is one for in its class, its operation or
     * its line; null where there is none, or none that can be taken.
     *
     * @param open the row whose value it is, for a value
     */
    @Nullable
    Spot window(Row row, String open) {
        if (row.kind() == Kind.SWITCH) {
            return null;
        }
        LineClass kind = kind(row);
        String around = row.kind() == Kind.VALUE || row.kind() == Kind.BACK ? open : row.id();
        Stream<Spot> all = kind != null ? in(kind).stream().flatMap(each -> each.ways().stream())
                : operations.containsKey(around) ? operations.get(around).ways().stream() : of(around);
        Spot to = first(Stream.concat(of(row.line()).filter(spot -> spot.way().id().equals(row.way())), all)
                .filter(spot -> pictures(spot.way())));
        return to == null || to.way().lock() != null ? null : to;
    }
}
