package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCells;
import rotp.addons.twoh.client.overwrite.OwCells.Inside;
import rotp.addons.twoh.client.overwrite.OwCells.Row;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwItems.Held;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.line.LineChange;
import rotp.addons.twoh.client.overwrite.line.LineClass;
import rotp.addons.twoh.client.overwrite.line.LineControl;
import rotp.addons.twoh.client.overwrite.line.LineControl.Picker;
import rotp.addons.twoh.client.overwrite.line.LineControl.Window;
import rotp.addons.twoh.client.overwrite.line.LineEntry;
import rotp.addons.twoh.client.overwrite.line.LineIcon;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePlace;
import rotp.addons.twoh.client.overwrite.line.LineWords;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;
import rotp.addons.twoh.client.overwrite.page.WrittenStates.Entry;
import rotp.addons.twoh.overwrite.slots.CellRef;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * What lies in a chest or a cart, what a body wears and holds, what is in his own bag: one line for all of it, whose ways
 * are written on one of its cells. And what can be made of one cell that is a target itself.
 */
final class CellFacts implements FactPart {
    private static final String TAKE = "cell_take", PUT = "cell_put", ERASE = "erase", INSIDE = "inside";
    private static final Component ALL_OF_IT = Component.translatable("gui.rotp_twoh.form.filter.all");

    @Override
    public void tell(PageFacts.Look look) {
        Target target = look.target();
        switch (target.kind()) {
            case CELL -> lies(look, OwCells.cell(target.row()));
            case CROSSHAIR, MARK, SELF -> {
                OwCells.watch(target.kind(), target.row());
                Inside inside = OwCells.of(target.kind(), target.row());
                if (inside != null && inside.state() == StateCode.OK) {
                    holds(look, inside);
                }
                look.inCells().forEach(entry -> written(look, entry));
            }
            default -> OwCells.watch(TargetKind.NONE, -1);
        }
    }

    /** Whether anything lies in this cell of the holder, or in any of its cells where the row stands for all of them. */
    static boolean filled(Target holder, int row) {
        Row cell = OwCells.cell(row);
        Inside inside = OwCells.of(holder.kind(), holder.row());
        return cell != null ? cell.item() != null : inside != null && inside.whole() == row
                && inside.cells().stream().anyMatch(each -> each.item() != null);
    }

    /**
     * What a store holds is told, and is a row of its own that he can go into: nobody sees it from outside. What a body
     * carries is one of its classes. Where nothing lies, there is only what he could put there.
     */
    private static void holds(PageFacts.Look look, Inside inside) {
        boolean body = inside.cells().stream().anyMatch(cell -> cell.part() != CellRef.Part.STORE);
        List<Held> there = inside.cells().stream().map(Row::item).filter(Objects::nonNull).toList();
        long kinds = there.stream().map(Held::item).distinct().count();
        PageFacts.Telling it = look.fact(INSIDE, body || kinds == 0 ? PageFacts.NOTHING : kinds == 1
                ? named(called(there), there.stream().mapToInt(Held::count).sum())
                : PageFacts.text("kinds", LineWords.word(Component.literal(Long.toString(kinds)))));
        LinePlace place = body ? new LinePlace(LineClass.ITEMS, INSIDE, LineClass.ITEMS.words()) : null;
        OpDef take = look.target().kind() == TargetKind.SELF ? null : look.any(TAKE), put = look.any(PUT), erase = look.any(ERASE);
        Held held = put == null || inside.free() < 0 ? null : OwItems.held(false);
        if (kinds == 0) {
            if (held != null) {
                LinePlace row = PageFacts.place(LineClass.ITEMS, put);
                it.elsewhere(row, PUT, () -> new On(look, put, inside.free(), named(held.name(), held.count())));
                if (inside.whole() >= 0) {
                    it.elsewhere(row, PUT + "/all", () -> new On(look, put, inside.whole(), ALL_OF_IT));
                }
            }
            it.tell();
            return;
        }
        it.elsewhere(place, "cells", () -> new Open(look.target()));
        if (take != null) {
            it.elsewhere(place, TAKE, () -> new Pick(look, take, new LineIcon.Stack(new ItemStack(Items.BUNDLE))));
        }
        if (held != null) {
            it.elsewhere(place, PUT, () -> new Put(look, put));
        }
        if (erase != null) {
            it.elsewhere(place, ERASE, () -> new Pick(look, erase, new LineIcon.Sprite(erase.icon())));
        }
        it.tell();
    }

    /** The name that things of one kind share; potions and things with names of their own are one kind and may share none. */
    private static Component called(List<Held> alike) {
        Component name = alike.getFirst().name();
        return alike.stream().allMatch(each -> each.name().equals(name)) ? name
                : BuiltInRegistries.ITEM.get(alike.getFirst().item()).getDescription();
    }

    /** A write of his on a cell of the target, with its way back: what was done, and to what. */
    private static void written(PageFacts.Look look, Entry entry) {
        Component thing = entry.record().thing();
        Component says = entry.op() == null ? thing : on(entry.op(), thing);
        look.fact("cell", PageFacts.NOTHING).untold(new LinePlace(LineClass.ITEMS, "cell/" + entry.record().recordIndex(), says))
                .back(entry, says).tell();
    }

    /** What is done, and to what: beside the target nothing else says which of the operations it is. */
    private static Component on(OpDef op, Component thing) {
        return Component.translatable(PageFacts.SET, op.name(), thing);
    }

    /** He has seen the thing where it lies, with all that its own picture and words tell: here is only what he can do with it. */
    private static void lies(PageFacts.Look look, @Nullable Row cell) {
        if (cell == null || cell.item() == null) {
            return;
        }
        look.fact("lies", PageFacts.NOTHING).way(LineClass.ITEMS, TAKE).tell();
        if (cell.item().maxDamage() > 0) {
            look.wear(PageFacts.NOTHING);
        }
        Registry<Enchantment> known = look.session().enchantments();
        if (known != null) {
            look.curse(cell.item().enchantments().stream().flatMap(has -> known.getHolder(has.effect()).stream()),
                    PageFacts.NOTHING);
        }
    }

    private static Component named(Component name, int count) {
        return count == 1 ? name
                : Component.translatable(PageFacts.COUNTED, name, LineWords.word(Component.literal(Integer.toString(count))));
    }

    /** An operation as it stands, on another target than that of its line: a cell of it, or whatever else has a row. */
    static final class On extends LineDraft.Plain {
        private final Target on;

        On(PageFacts.Look look, OpDef op, int cell, Component says) {
            this(look, op, new Target(TargetKind.CELL, cell), says);
        }

        On(PageFacts.Look look, OpDef op, Target on, Component says) {
            this(look.session(), look.realm(), op, on, says);
        }

        private On(PageSession session, RealmAnswer realm, OpDef op, Target on, Component says) {
            this(session, new OpList(session), realm, op, on, says);
        }

        private On(PageSession session, OpList ops, RealmAnswer realm, OpDef op, Target on, Component says) {
            super(ops, new PageDraft(session, ops, realm, op, on.kind(), on.row()), says);
            this.on = on;
        }

        @Override
        Target on() {
            return on;
        }
    }

    /** Something about the one cell, or about all of them at once, that he picks by what lies there. */
    private abstract static class Cells extends LineDraft {
        /** The word for what he picks. */
        private static final String CELL = "cell";
        /** Whether he means all of it. */
        private static final String ALL = "all";
        private static final LineIcon EVERYTHING = new LineIcon.Stack(new ItemStack(Items.CHEST));

        private record Asked(@Nullable Inside inside, String search, int picked) {}

        private final Target holder;
        private final Window window;
        @Nullable
        private Asked asked;
        private List<LineEntry> listed = List.of();

        Cells(Target holder, Window window) {
            this.holder = holder;
            this.window = window;
        }

        /** The row of what he has picked; -1 for nothing yet. */
        abstract int picked();

        /** @param row -1 for nothing any more */
        abstract void pick(int row);

        /** The row that stands for all of it; -1 where there is none. */
        private int whole() {
            Inside inside = OwCells.of(holder.kind(), holder.row());
            return inside == null ? -1 : inside.whole();
        }

        /** What lies where there is room for one thing only; null where he has to say which one he means. */
        @Nullable
        final Row only() {
            Inside inside = OwCells.of(holder.kind(), holder.row());
            Row cell = inside == null || inside.cells().size() != 1 ? null : inside.cells().getFirst();
            return cell == null || cell.item() == null ? null : cell;
        }

        private Picker picker() {
            boolean any = picked() >= 0;
            Row cell = any ? OwCells.cell(picked()) : null;
            Component word = cell != null ? named(cell.item().name(), cell.item().count()) : any ? ALL_OF_IT : window.title();
            return new Picker(CELL, word, any, !any ? LineIcon.NONE : cell == null ? EVERYTHING : icon(cell.item()), window);
        }

        private static LineIcon icon(Held item) {
            return new LineIcon.Stack(item.picture());
        }

        /** In the colour of its rarity, and leaning when somebody gave it this name, as the game shows it in any inventory. */
        private static Component titled(Held item) {
            return Component.empty().append(item.name()).withStyle(item.picture().getRarity().getStyleModifier())
                    .withStyle(style -> item.picture().has(DataComponents.CUSTOM_NAME) ? style.withItalic(true) : style);
        }

        @Override
        Component says() {
            return picker().word();
        }

        @Override
        List<LineControl> controls() {
            int whole = whole();
            return whole < 0 ? List.of(picker())
                    : List.of(picker(), new LineControl.Switch(ALL, ALL_OF_IT, picked() == whole, null));
        }

        @Override
        @Nullable
        Component lock() {
            return null;
        }

        @Override
        Step change(String control, LineChange change) {
            if (!(change instanceof LineChange.Pick pick)) {
                return Step.NONE;
            }
            int whole = whole();
            if (control.equals(ALL) && whole >= 0) {
                pick(picked() == whole ? -1 : whole);
                return Step.MOVED;
            }
            LineEntry entry = entries(control, "").stream().filter(each -> !each.isGap() && each.id().equals(pick.id())
                    && each.lock() == null).findFirst().orElse(null);
            if (entry == null) {
                return Step.NONE;
            }
            int row = Integer.parseInt(entry.id());
            if (row == picked()) {
                return Step.SAME;
            }
            pick(row);
            return Step.MOVED;
        }

        @Override
        List<LineEntry> entries(String control, String search) {
            Inside inside = OwCells.of(holder.kind(), holder.row());
            if (!control.equals(CELL) || inside == null) {
                return List.of();
            }
            Asked now = new Asked(inside, search, picked());
            if (!now.equals(asked)) {
                asked = now;
                SearchQuery query = SearchQuery.parse(search);
                listed = query.isEmpty() ? whereTheyLie(inside.cells()) : inside.cells().stream().filter(cell -> cell.item() != null
                        && query.matches(cell.item().name().getString(), cell.item().item().toString(),
                                cell.item().item().getNamespace())).map(this::entry).toList();
            }
            return listed;
        }

        private LineEntry entry(Row cell) {
            return cell.item() == null ? LineEntry.GAP : new LineEntry(Integer.toString(cell.row()), titled(cell.item()),
                    icon(cell.item()), cell.against() == StateCode.OK ? null : cell.against().label(), cell.row() == picked());
        }

        /** The things of a store and of a bag at their places, in rows of their own; what is worn has none and just follows. */
        private List<LineEntry> whereTheyLie(List<Row> cells) {
            List<LineEntry> out = new ArrayList<>();
            int first = -1;
            for (Row cell : cells) {
                int place = place(cell);
                if (place >= 0) {
                    if (first < 0) {
                        first = Mth.roundToward(out.size(), Window.COLUMNS);
                    }
                    while (out.size() <= first + place) {
                        out.add(LineEntry.GAP);
                    }
                    out.set(first + place, entry(cell));
                }
                else if (cell.item() != null) {
                    out.add(entry(cell));
                }
            }
            return List.copyOf(out);
        }

        /** Its place in its own window, counted by rows from the top; -1 for none. */
        private static int place(Row cell) {
            int hotbar = Inventory.getSelectionSize();
            return switch (cell.part()) {
                case STORE -> cell.place();
                // the hotbar is the lowest row there, and what he wears comes after it here
                case BAG -> cell.place() < hotbar ? Inventory.INVENTORY_SIZE - hotbar + cell.place()
                        : cell.place() < Inventory.INVENTORY_SIZE ? cell.place() - hotbar : cell.place();
                case WORN, CURIO -> -1;
            };
        }
    }

    /** Goes on to what he picks: all that can be rewritten of that thing are lines of its own. */
    private static final class Open extends Cells {
        @Nullable
        private Target into;

        Open(Target holder) {
            super(holder, new Window(PageFacts.text("window.cells"), new LineIcon.Stack(new ItemStack(Items.WRITABLE_BOOK))));
        }

        @Override
        int picked() {
            return into == null ? -1 : into.row();
        }

        @Override
        void pick(int row) {
            into = row < 0 ? null : new Target(TargetKind.CELL, row);
        }

        @Override
        @Nullable
        Target leads() {
            return into;
        }

        @Override
        LineOffer offer() {
            return UNCHOSEN;
        }

        @Override
        boolean takes() {
            return true;
        }

        @Override
        boolean write() {
            return false;
        }

        @Override
        int op() {
            return -1;
        }
    }

    /** An operation on what he picks. */
    private static final class Pick extends Cells {
        private final PageSession session;
        private final OpDef op;
        /** Of whatever he picks. */
        private final RealmAnswer realm;
        @Nullable
        private On on;

        Pick(PageFacts.Look look, OpDef op, LineIcon tab) {
            super(look.target(), new Window(PageFacts.text("window." + op.id().getPath()), tab));
            session = look.session();
            realm = look.realm();
            this.op = op;
            refresh();
        }

        @Override
        Component says() {
            return picked() < 0 ? super.says() : CellFacts.on(op, super.says());
        }

        @Override
        int picked() {
            return on == null || !OwCells.present(on.on().row()) ? -1 : on.on().row();
        }

        @Override
        void pick(int row) {
            on = row < 0 ? null : new On(session, realm, op, new Target(TargetKind.CELL, row), Component.empty());
        }

        @Override
        List<LineControl> controls() {
            return Stream.concat(super.controls().stream(), realm.switches(op, -1).stream()).toList();
        }

        @Override
        Step change(String control, LineChange change) {
            return change instanceof LineChange.Pick && realm.turn(control, op, -1) ? Step.MOVED : super.change(control, change);
        }

        @Override
        LineOffer offer() {
            return on == null ? UNCHOSEN : on.offer();
        }

        @Override
        @Nullable
        Component busy() {
            return on == null ? null : on.busy();
        }

        @Override
        boolean takes() {
            return on == null || on.takes();
        }

        @Override
        boolean write() {
            return on != null && on.write();
        }

        @Override
        int op() {
            return op.index();
        }

        @Override
        @Nullable
        Target on() {
            return on == null ? null : on.on();
        }

        /** Something else lies there by now: he has not picked that. The only thing there can be needs no picking. */
        @Override
        void refresh() {
            if (picked() < 0) {
                on = null;
                if (only() != null && only().against() == StateCode.OK) {
                    pick(only().row());
                }
            }
        }
    }

    /** What he holds, put where there is room for it, or with that all that is in his bag. */
    private static final class Put extends LineDraft {
        private static final String HELD = "held", ALL = "all";
        private final PageSession session;
        private final OpDef op;
        private final Target holder;
        private final RealmAnswer realm;
        private final Window window;
        private boolean all;
        @Nullable
        private On on;
        private List<LineEntry> listed = List.of();

        Put(PageFacts.Look look, OpDef op) {
            session = look.session();
            realm = look.realm();
            holder = look.target();
            this.op = op;
            window = new Window(PageFacts.text("window." + PUT), new LineIcon.Sprite(op.icon()));
            refresh();
        }

        private int whole() {
            Inside inside = OwCells.of(holder.kind(), holder.row());
            return inside == null ? -1 : inside.whole();
        }

        /** Null while his hand is empty and he does not mean all of it. */
        @Nullable
        private Component what() {
            Held held = OwItems.held(false);
            return all ? ALL_OF_IT : held == null ? null : named(held.name(), held.count());
        }

        @Override
        Component says() {
            Component what = what();
            return what == null ? window.title() : CellFacts.on(op, what);
        }

        @Override
        List<LineControl> controls() {
            Held held = OwItems.held(false);
            Component what = what();
            List<LineControl> out = new ArrayList<>(List.of(new Picker(HELD, what == null ? window.title() : what, held != null,
                    held == null ? LineIcon.NONE : new LineIcon.Stack(held.picture()), window)));
            if (whole() >= 0) {
                out.add(new LineControl.Switch(ALL, ALL_OF_IT, all, null));
            }
            out.addAll(realm.switches(op, -1));
            return out;
        }

        @Override
        @Nullable
        Component lock() {
            return null;
        }

        @Override
        LineOffer offer() {
            return on == null ? UNCHOSEN : on.offer();
        }

        @Override
        @Nullable
        Component busy() {
            return on == null ? null : on.busy();
        }

        @Override
        boolean takes() {
            return on == null || on.takes();
        }

        @Override
        boolean write() {
            return on != null && on.write();
        }

        @Override
        int op() {
            return op.index();
        }

        @Override
        @Nullable
        Target on() {
            return on == null ? null : on.on();
        }

        @Override
        Step change(String control, LineChange change) {
            if (!(change instanceof LineChange.Pick pick)) {
                return Step.NONE;
            }
            if (control.equals(HELD)) {
                return pick.id().equals(HELD) && OwItems.held(false) != null ? Step.SAME : Step.NONE;
            }
            if (control.equals(ALL) && whole() >= 0) {
                all = !all;
                refresh();
                return Step.MOVED;
            }
            return realm.turn(control, op, -1) ? Step.MOVED : Step.NONE;
        }

        /** The free cell is another one as soon as something lies there. */
        @Override
        void refresh() {
            Inside inside = OwCells.of(holder.kind(), holder.row());
            int row = inside == null ? -1 : all ? inside.whole() : inside.free();
            if (row < 0) {
                on = null;
            }
            else if (on == null || on.on().row() != row) {
                on = new On(session, realm, op, new Target(TargetKind.CELL, row), Component.empty());
            }
        }

        @Override
        List<LineEntry> entries(String control, String search) {
            Held held = control.equals(HELD) ? OwItems.held(false) : null;
            boolean found = held != null && SearchQuery.parse(search).matches(held.name().getString(), held.item().toString(),
                    held.item().getNamespace());
            List<LineEntry> now = !found ? List.of() : List.of(new LineEntry(HELD, named(held.name(), held.count()),
                    new LineIcon.Stack(held.picture()), null, true));
            if (!now.equals(listed)) {
                listed = now;
            }
            return listed;
        }
    }
}
