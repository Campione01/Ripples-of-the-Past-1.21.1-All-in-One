package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.line.LineChange;
import rotp.addons.twoh.client.overwrite.line.LineControl;
import rotp.addons.twoh.client.overwrite.line.LineControl.Amount;
import rotp.addons.twoh.client.overwrite.line.LineControl.Choice;
import rotp.addons.twoh.client.overwrite.line.LineControl.Mark;
import rotp.addons.twoh.client.overwrite.line.LineControl.Option;
import rotp.addons.twoh.client.overwrite.line.LineControl.Picker;
import rotp.addons.twoh.client.overwrite.line.LineControl.Stop;
import rotp.addons.twoh.client.overwrite.line.LineControl.Typed;
import rotp.addons.twoh.client.overwrite.line.LineControl.Window;
import rotp.addons.twoh.client.overwrite.line.LineEntry;
import rotp.addons.twoh.client.overwrite.line.LineIcon;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePlace;
import rotp.addons.twoh.client.overwrite.line.LineWay;
import rotp.addons.twoh.client.overwrite.page.FormDraft.Entry;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.addons.twoh.overwrite.conversion.FormTable.Into;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * One thing a fact can become, as he has set it up so far: its short name, what of it can be set, its price and its press.
 * What is allowed and what is sent is up to the page's own drafts ({@link PageDraft}, {@link FormDraft}) and records
 * ({@link WrittenStates}); here they get their words. Draws nothing. Client thread.
 */
abstract class LineDraft {
    /** What became of a change of something about it. */
    enum Step {
        /** There is no such thing, or no such place for it: nothing was done. */
        NONE,
        /** It was set so already. */
        SAME,
        MOVED
    }

    static final LineOffer UNCHOSEN = new LineOffer(LineOffer.State.UNCHOSEN, LineOffer.NO_PRICE, null, List.of());

    /** As {@link LineWay#says} has it. */
    abstract Component says();

    boolean undo() {
        return false;
    }

    /** What can be set, the one that matters most first. */
    List<LineControl> controls() {
        return List.of();
    }

    /** Why it cannot be taken, however it is set; null when it can. */
    @Nullable
    abstract Component lock();

    abstract LineOffer offer();

    /** Why it has to wait now, while he speaks another write; null when it need not. */
    @Nullable
    Component busy() {
        return null;
    }

    /** Whether a press on it counts now: not as a double click. */
    abstract boolean takes();

    /** Sends it as it is set now, and says whether it was sent. */
    abstract boolean write();

    /** The catalogue index of the operation that its answer names. */
    abstract int op();

    Step change(String control, LineChange change) {
        return Step.NONE;
    }

    /** What there is to pick from, the same list as long as the question and the answer stay the same. */
    List<LineEntry> entries(String control, String search) {
        return List.of();
    }

    /** What it is written on: a cell of the target of its line, for one. Null for that target itself. */
    @Nullable
    Target on() {
        return null;
    }

    /** What he goes on to as soon as he has picked it, for a way that writes nothing itself: a thing in the target. Null otherwise. */
    @Nullable
    Target leads() {
        return null;
    }

    /** He turns to it: what goes with the target until he sets it stands as the target does now. */
    void begin() {}

    /** Takes in what the server has sent of the target since; once before each look while he is on it. */
    void refresh() {}

    final LineWay way(String id, @Nullable LinePlace place) {
        return new LineWay(id, place, says(), undo(), lock(), controls());
    }

    /** Why an operation cannot be written however it is set, in the words of its offer; null when it can. */
    @Nullable
    private static Component shut(OpList ops, PageDraft draft) {
        CorpseCaps.Need need = ops.needs(draft.op(), draft.kind(), draft.row(), draft.area());
        OpList.Shut shut = need != null ? null : ops.shut(draft.op(), draft.kind(), draft.row(), draft.area());
        return need != null ? need.needs() : shut != null ? shut.reason() : null;
    }

    // ---------------------------------------------------------------------------------------------- the way back
    /** Takes a record of his back; made anew at each look at the records. */
    static final class Back extends LineDraft {
        private static final Component SAYS = Component.translatable("gui.rotp_twoh.page.restore");
        private final PageSession session;
        private final WrittenStates written;
        private final Target target;
        private final WrittenStates.Entry entry;

        Back(PageSession session, WrittenStates written, Target target, WrittenStates.Entry entry) {
            this.session = session;
            this.written = written;
            this.target = target;
            this.entry = entry;
        }

        @Override
        Component says() {
            return SAYS;
        }

        @Override
        boolean undo() {
            return true;
        }

        @Override
        @Nullable
        Component lock() {
            return entry.open() ? null : Component.translatable("gui.rotp_twoh.page.restore.unquoted");
        }

        @Override
        LineOffer offer() {
            long price = entry.record().restorePrice();
            return entry.open() ? LineOffer.at(price, PagePrices.payable(price, session.page().souls()))
                    : LineOffer.refused(lock());
        }

        /** A press on one that cannot go back is told so by its offer. */
        @Override
        boolean takes() {
            return entry.takes() || !entry.open();
        }

        @Override
        boolean write() {
            return written.takeBack(target.kind(), target.row(), entry);
        }

        @Override
        int op() {
            OpDef restore = written.restore();
            return restore == null ? -1 : restore.index();
        }

        @Override
        Target on() {
            return target;
        }
    }

    // ---------------------------------------------------------------------------------------------- one operation
    /** An operation that is written as it stands. */
    static class Plain extends LineDraft {
        final PageDraft draft;
        private final OpList ops;
        private final Component says;

        Plain(OpList ops, PageDraft draft, Component says) {
            this.ops = ops;
            this.draft = draft;
            this.says = says;
        }

        @Override
        Component says() {
            return says;
        }

        @Override
        @Nullable
        Component lock() {
            return shut(ops, draft);
        }

        @Override
        LineOffer offer() {
            return draft.offer();
        }

        @Override
        @Nullable
        Component busy() {
            return draft.busy();
        }

        @Override
        boolean takes() {
            return draft.takes();
        }

        @Override
        boolean write() {
            return draft.write();
        }

        @Override
        int op() {
            return draft.op().index();
        }

        @Override
        List<LineControl> controls() {
            return List.copyOf(draft.switches());
        }

        /** The same after what is to be set first. */
        final List<LineControl> with(LineControl first) {
            return Stream.concat(Stream.of(first), draft.switches().stream()).toList();
        }

        @Override
        Step change(String control, LineChange change) {
            return change instanceof LineChange.Pick && draft.turn(control) ? Step.MOVED : Step.NONE;
        }

        @Override
        void refresh() {
            draft.refresh();
        }
    }

    /** The one write that gives back what is not there as itself: an erased being, or one that lies in a block or a thing. */
    static final class Whole extends Plain {
        Whole(OpList ops, PageDraft draft) {
            super(ops, draft, Back.SAYS);
        }

        @Override
        boolean undo() {
            return true;
        }
    }

    // ---------------------------------------------------------------------------------------------- one of a few
    /** An operation with one of its options, each by its own name: also where there is only one, for it says what comes of it. */
    static class Options extends Plain {
        static final String OPTION = "option";
        private List<String> open;
        private String chosen;

        /** @param open what can be written now by the options' ids, never empty; {@code first} is one of them */
        Options(OpList ops, PageDraft draft, List<String> open, String first) {
            super(ops, draft, Component.empty());
            open(open, first);
        }

        /** The same for what can be written by now. */
        final void open(List<String> now, String first) {
            open = List.copyOf(now);
            choose(first);
        }

        final String chosen() {
            return chosen;
        }

        private void choose(String option) {
            chosen = option;
            draft.option(draft.op().options().stream().map(OwModel.Option::id).toList().indexOf(option));
        }

        /** What is true of the target with this option written. */
        Component says(String option) {
            return PageFacts.option(draft.op(), option);
        }

        @Override
        final Component says() {
            return says(chosen);
        }

        @Override
        final List<LineControl> controls() {
            return with(new Choice(OPTION, open.stream().map(each -> new Option(each, PageFacts.option(draft.op(), each))).toList(),
                    chosen));
        }

        @Override
        Step change(String control, LineChange change) {
            if (!control.equals(OPTION)) {
                return super.change(control, change);
            }
            int from = open.indexOf(chosen);
            int to = change instanceof LineChange.Pick pick ? open.indexOf(pick.id())
                    : change instanceof LineChange.Turn turn ? from + turn.notches() : -1;
            if (to < 0 || to >= open.size()) {
                return Step.NONE;
            }
            choose(open.get(to));
            return to == from ? Step.SAME : Step.MOVED;
        }
    }

    // ---------------------------------------------------------------------------------------------- an amount
    /** An operation with an amount: how that is told, and the amounts to begin with. */
    abstract static class Measure extends Plain {
        static final String AMOUNT = "amount";
        /** So many notches cross the range, when he does not ask for single steps. */
        private static final int COARSE = 20;

        Measure(OpList ops, PageDraft draft) {
            super(ops, draft, Component.empty());
        }

        /** An amount as short as it can be said: its number, for most. */
        Component word(double amount) {
            return Component.literal(MagnitudeText.whole(amount));
        }

        /** What is told of the target with this amount written. */
        abstract Component says(double amount);

        /** What the target has now; NaN where nobody can say it. */
        abstract double now();

        /** The amounts to begin with, from the most to the least. What cannot be written is left out of them. */
        abstract List<Double> named();

        @Override
        final Component says() {
            return says(draft.amount());
        }

        @Override
        List<LineControl> controls() {
            AmountScale scale = draft.scale();
            if (scale == null) {
                return List.of();
            }
            double now = now();
            return with(new Amount(AMOUNT, mark(scale, draft.amount()), Double.isNaN(now) ? null : mark(scale, now),
                    word(scale.range().min()), word(scale.range().max()), stops(scale).stream().map(stop -> new Stop(
                            stop.toString(), word(stop), scale.fraction(stop), stop == draft.amount())).toList()));
        }

        private Mark mark(AmountScale scale, double amount) {
            return new Mark(scale.fraction(amount), word(amount));
        }

        private List<Double> stops(AmountScale scale) {
            return named().stream().filter(amount -> scale.hold(amount) == amount).distinct().toList();
        }

        @Override
        Step change(String control, LineChange change) {
            AmountScale scale = draft.scale();
            if (!control.equals(AMOUNT) || scale == null) {
                return super.change(control, change);
            }
            double before = draft.amount();
            switch (change) {
                case LineChange.Pick pick -> {
                    Double stop = stops(scale).stream().filter(each -> each.toString().equals(pick.id())).findFirst().orElse(null);
                    if (stop == null) {
                        return Step.NONE;
                    }
                    draft.amount(stop);
                    return stop == before ? Step.SAME : Step.MOVED;
                }
                case LineChange.Turn turn -> {
                    if (turn.fine()) {
                        draft.nudge(turn.notches());
                    }
                    else if (scale.marks().isEmpty()) {
                        draft.nudge(turn.notches() * Math.max(1, scale.range().steps() / COARSE));
                    }
                    else {
                        draft.amount(along(Stream.concat(Stream.of(scale.range().min()), scale.marks().stream()).toList(),
                                before, turn.notches()));
                    }
                }
                case LineChange.Slide slide -> draft.slide(slide.fraction());
                case LineChange.Type type -> {}
            }
            return draft.amount() == before ? Step.NONE : Step.MOVED;
        }

        /** The place that many marks on, or the last one on the way there. */
        private static double along(List<Double> marks, double from, int places) {
            double at = from;
            for (int i = 0; i < Math.abs(places); i++) {
                double here = at;
                at = (places > 0 ? marks.stream().filter(mark -> mark > here).min(Comparator.naturalOrder())
                        : marks.stream().filter(mark -> mark < here).max(Comparator.naturalOrder())).orElse(here);
            }
            return at;
        }
    }

    // ---------------------------------------------------------------------------------------------- another form
    /** A change of form into one group of what can come of the target: picked in a window, by its picture. */
    static final class Become extends LineDraft {
        /** The groups, each a tab of the window. */
        enum Tab {
            CREATURE(Items.ZOMBIE_SPAWN_EGG, Into.CREATURE),
            BLOCK(Items.GRASS_BLOCK, Into.BLOCK, Into.FLUID, Into.FIRE),
            ITEM(Items.DIAMOND, Into.ITEM),
            OBJECT(Items.MINECART, Into.OBJECT),
            PORTAL(Items.OBSIDIAN, Into.PORTAL);

            private final LineIcon icon;
            private final List<Into> results;

            Tab(Item picture, Into... results) {
                icon = new LineIcon.Stack(new ItemStack(picture));
                this.results = List.of(results);
            }

            String id() {
                return name().toLowerCase(Locale.ROOT);
            }

            /** Whether a change from this source can end in one of them. */
            boolean open(FormTable.Source source) {
                return results.stream().anyMatch(into -> FormTable.makes(source, into));
            }

            private boolean holds(Entry e) {
                return results.contains(FormDraft.into(e));
            }
        }

        /** What the entries were listed for. The draft gives the same list and the same locks as long as nothing about them changes. */
        private record Asked(List<Entry> all, Map<Entry, Component> locks, String search, @Nullable Entry picked) {}

        static final String RESULT = "result";
        private static final LineIcon END_PORTAL = new LineIcon.Stack(new ItemStack(Items.END_PORTAL_FRAME));

        private final OpList ops;
        private final PageDraft of;
        private final FormDraft form;
        private final Tab tab;
        @Nullable
        private Asked asked;
        private List<LineEntry> listed = List.of();

        /** {@code form}: a draft of its own, of the operation that {@code of} is. */
        Become(OpList ops, PageDraft of, FormDraft form, Tab tab) {
            this.ops = ops;
            this.of = of;
            this.form = form;
            this.tab = tab;
        }

        private Picker picker() {
            Entry picked = form.chosen();
            return new Picker(RESULT, picked != null ? Component.literal(picked.name()) : of.op().name(), picked != null,
                    picked != null ? icon(picked) : LineIcon.NONE, new Window(null, tab.icon));
        }

        private LineIcon icon(Entry e) {
            PortalForm.Kind portal = FormDraft.portal(e);
            ResourceLocation sprite = FormDraft.sprite(e);
            return FormDraft.living(e) ? new LineIcon.Being(e.id()) : portal == PortalForm.Kind.END ? END_PORTAL
                    : portal != null ? tab.icon : sprite != null ? new LineIcon.Sprite(sprite) : new LineIcon.Stack(form.stack(e));
        }

        /** What it ends in as it is set; before anything is picked, what most of the group are. */
        private Into into() {
            return form.chosen() != null ? FormDraft.into(form.chosen()) : tab.results.getFirst();
        }

        @Override
        Component says() {
            return picker().word();
        }

        @Override
        List<LineControl> controls() {
            List<LineControl> out = new ArrayList<>(List.of(picker()));
            out.addAll(form.choices(into()));
            Typed time = form.ownTime(into());
            if (time != null) {
                out.add(time);
            }
            out.addAll(form.switches(into()));
            return out;
        }

        @Override
        @Nullable
        Component lock() {
            Component shut = shut(ops, of);
            return shut != null ? shut : form.shut(tab.results.getFirst());
        }

        /** Where nothing of the group can be picked as it is set, what it takes is told instead of a word to pick something. */
        @Override
        LineOffer offer() {
            LineOffer offer = form.offer();
            Component lock = offer.state() == LineOffer.State.UNCHOSEN ? form.lock(tab.results.getFirst()) : null;
            return lock != null ? LineOffer.locked(lock) : offer;
        }

        @Override
        @Nullable
        Component busy() {
            return form.busy();
        }

        @Override
        boolean takes() {
            return form.takes();
        }

        @Override
        boolean write() {
            return form.write();
        }

        @Override
        int op() {
            return of.op().index();
        }

        @Override
        Step change(String control, LineChange change) {
            if (control.equals(RESULT)) {
                Entry picked = !(change instanceof LineChange.Pick pick) ? null : form.entries().stream()
                        .filter(e -> tab.holds(e) && e.key().equals(pick.id())).findFirst().orElse(null);
                if (picked == null || form.lock(picked) != null) {
                    return Step.NONE;
                }
                if (picked.equals(form.chosen())) {
                    return Step.SAME;
                }
                form.choose(picked);
                return Step.MOVED;
            }
            if (form.switches(into()).stream().anyMatch(each -> each.id().equals(control))) {
                return change instanceof LineChange.Pick && form.turn(into(), control) ? Step.MOVED : Step.NONE;
            }
            if (control.equals(FormDraft.SECONDS)) {
                return change instanceof LineChange.Type typed && form.ownTime(into(), typed.text()) ? Step.MOVED : Step.NONE;
            }
            for (Choice choice : form.choices(into())) {
                if (choice.id().equals(control)) {
                    List<String> options = choice.options().stream().map(Option::id).toList();
                    int from = options.indexOf(choice.chosen());
                    int to = change instanceof LineChange.Pick pick ? options.indexOf(pick.id())
                            : change instanceof LineChange.Turn turn ? from + turn.notches() : -1;
                    if (to < 0 || to >= options.size()) {
                        return Step.NONE;
                    }
                    if (to == from) {
                        return Step.SAME;
                    }
                    form.set(control, options.get(to));
                    return Step.MOVED;
                }
            }
            return Step.NONE;
        }

        @Override
        List<LineEntry> entries(String control, String search) {
            if (!control.equals(RESULT)) {
                return List.of();
            }
            Asked now = new Asked(form.entries(), form.locks(), search, form.chosen());
            if (!now.equals(asked)) {
                asked = now;
                SearchQuery query = SearchQuery.parse(search);
                listed = now.all().stream().filter(e -> tab.holds(e) && e.matches(query)).map(e -> new LineEntry(e.key(),
                        Component.literal(e.name()), icon(e), now.locks().get(e), e.equals(now.picked()))).toList();
            }
            return listed;
        }
    }
}
