package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.AttrCatalogue;
import rotp.addons.twoh.client.overwrite.AttrText;
import rotp.addons.twoh.client.overwrite.AttrUi;
import rotp.addons.twoh.client.overwrite.BodySize;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.EnchantmentChoice;
import rotp.addons.twoh.client.overwrite.IndividualTime;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.PositionChoice;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.net.AttributeEditorPayloads.AttributeRow;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;

/**
 * One operation on one target as he has set it up so far: its option, its amount, its shape, and whether it ends with his
 * Dark Dimension. Whether that can be written, and for how much, is answered here once ({@link #offer}), by the server's
 * word on exactly this order as soon as it is there: whatever shows the draft goes by it. Draws nothing. Client thread.
 */
public final class PageDraft {
    private final PageSession session;
    private final OpList ops;
    private final WrittenChoice wrote;
    private final RealmAnswer realm;
    private TargetKind kind;
    private int row;
    private OpDef op;
    private int option;
    private double amount;
    private int shape;
    /** What the target has has set the choice and the amount: from then on they are his. */
    private boolean seeded;

    /** Opened as its row in {@code ops} shows it. */
    public PageDraft(PageSession session, OpList ops, OpDef op, TargetKind kind, int row) {
        this(session, ops, new WrittenChoice(session::receiptsAfter), op, kind, row);
    }

    /** With what was written last from the drafts before this one: it still stands while the same is chosen again. */
    PageDraft(PageSession session, OpList ops, WrittenChoice wrote, OpDef op, TargetKind kind, int row) {
        this(session, ops, wrote, new RealmAnswer(), op, kind, row);
    }

    /** {@code realm}: an answer that several drafts have together. */
    PageDraft(PageSession session, OpList ops, RealmAnswer realm, OpDef op, TargetKind kind, int row) {
        this(session, ops, new WrittenChoice(session::receiptsAfter), realm, op, kind, row);
    }

    /** With both. */
    PageDraft(PageSession session, OpList ops, WrittenChoice wrote, RealmAnswer realm, OpDef op, TargetKind kind, int row) {
        this.session = session;
        this.ops = ops;
        this.wrote = wrote;
        this.realm = realm;
        this.kind = kind;
        this.row = row;
        OwPricing.Query shown = ops.row(op, kind, row).query();
        start(op, EnchantmentChoice.is(op) ? EnchantmentChoice.NONE
                : AttrUi.attribute(op) ? Math.max(0, AttrUi.opening(op, session.operations(), session.kept().attribute))
                : shown != null ? Math.max(0, shown.option()) : 0);
    }

    private void start(OpDef next, int chosen) {
        op = next;
        option = chosen;
        seeded = false;
        Magnitude range = range();
        amount = range != null ? range.initial() : initial(op);
        refresh();
    }

    // ---------------------------------------------------------------------------------------------- what it is
    public OpDef op() {
        return op;
    }

    public TargetKind kind() {
        return kind;
    }

    public int row() {
        return row;
    }

    /** What he wrote made another thing of the target: the draft goes on with that as far as it fits. */
    public void became(TargetKind next, int nextRow) {
        boolean stood = stands();
        kind = next;
        row = nextRow;
        seeded = false;
        if (stood) {
            wrote.moved(kind, row, choice());
        }
    }

    public int option() {
        return option;
    }

    public double amount() {
        return amount;
    }

    /** The shape's place in the catalogue's list; 0 where none is offered. */
    public int shape() {
        return BlockShapes.offered(op, kind) ? Math.clamp(shape, 0, op.shapes().size() - 1) : 0;
    }

    /** Whether it is written on all that is around the target. */
    boolean area() {
        return BlockShapes.offered(op, kind) && BlockShapes.radius(op.shapes().get(shape())) > 0;
    }

    /** Whether the change itself is chosen in a window of its own (a form's result, the edit of a stack). */
    public boolean opens() {
        return PageOps.opens(op, kind);
    }

    /** Whether he has yet to name what is written: an enchantment. */
    public boolean unnamed() {
        return EnchantmentChoice.is(op) && option == EnchantmentChoice.NONE;
    }

    // ---------------------------------------------------------------------------------------------- how it is set
    /** Its options, for the few that have more than one to go through; the others have a list of their own or no choice. */
    public List<OwModel.Option> options() {
        return OwRows.cycles(op, kind, row) ? OwRows.choices(op, kind, row) : List.of();
    }

    /** Sets the option by its place in the order it is written with. */
    void option(int place) {
        option = place;
    }

    /** The option that many places on; after the last comes the first. */
    public void turn(int places) {
        int count = options().size();
        if (count > 0) {
            option = Math.floorMod(option + places, count);
        }
    }

    public void shape(int place) {
        shape = place;
    }

    /** What is so by itself or not and he can turn over, beside all that he chooses. */
    public List<Switch> switches() {
        return realm.switches(op, option);
    }

    /** Turns one of the {@link #switches} over by its id, and says whether there is one. */
    public boolean turn(String id) {
        return realm.turn(id, op, option);
    }

    /** Whether what he writes with this in his own Dark Dimension lasts. */
    boolean lasts() {
        return realm.lasts(op, option);
    }

    /** The amount, held to what may be written. */
    public void amount(double value) {
        AmountScale scale = scale();
        amount = scale != null ? scale.hold(value) : value;
    }

    public void nudge(int steps) {
        AmountScale scale = scale();
        if (scale != null) {
            amount = scale.nudge(amount, steps);
        }
    }

    /** The amount at a place of its scale, 0 to 1. */
    public void slide(double fraction) {
        AmountScale scale = scale();
        if (scale != null) {
            amount = scale.at(fraction);
        }
    }

    /**
     * Takes an entry of the list this operation chooses from: an attribute, a kind of slot or an enchantment, by its id.
     * An attribute may belong to another operation, which this draft is then for. An id that is not there changes nothing
     * of an attribute and leaves an enchantment unnamed.
     */
    public void choose(String id) {
        if (EnchantmentChoice.is(op)) {
            option = enchantments().stream().filter(e -> e.id().toString().equals(id)).findFirst()
                    .map(EnchantmentChoice.Entry::raw).orElse(EnchantmentChoice.NONE);
            Magnitude levels = range();
            if (levels != null) {
                amount = levels.initial();
            }
            return;
        }
        if (AttrUi.slots(op)) {
            AttrCatalogue.View catalogue = catalogue();
            session.kept().slot = id;
            start(op, catalogue != null ? Math.max(0, catalogue.slotIds().indexOf(id)) : 0);
            return;
        }
        ResourceLocation attribute = ResourceLocation.tryParse(id);
        OpDef to = attribute != null ? AttrUi.opFor(session.operations(), op, attribute) : null;
        if (to != null) {
            session.kept().attribute = attribute;
            start(to, AttrUi.optionOf(to, attribute));
        }
    }

    /** The id of what is chosen from that list; "" for nothing yet. */
    public String chosen() {
        if (EnchantmentChoice.is(op)) {
            EnchantmentChoice.Entry named = enchantment();
            return named != null ? named.id().toString() : "";
        }
        if (AttrUi.slots(op)) {
            return session.kept().slot;
        }
        ResourceLocation attribute = attribute();
        return attribute != null ? attribute.toString() : "";
    }

    /** Writes the same attribute the other way, by its value or by a percent; nothing where there is no other. */
    public void takeOtherWay() {
        OpDef other = AttrUi.otherWay(session.operations(), op);
        if (other != null) {
            start(other, Math.max(0, AttrUi.optionOf(other, attribute())));
        }
    }

    /**
     * Takes in what the server has sent of the target since: the first time it sets the choice (the first kind of slot the
     * target has, the way growth can go) and the amount (the value now, the other state, one slot), after that it only
     * holds both to what may be written. Once before each look at the draft.
     */
    public void refresh() {
        AttrCatalogue.View catalogue = AttrUi.family(op) ? catalogue() : null;
        if (catalogue != null && !seeded) {
            seeded = true;
            if (AttrUi.slots(op)) {
                int at = catalogue.slotIds().indexOf(session.kept().slot);
                option = at >= 0 ? at : AttrUi.firstSlot(catalogue);
                String slot = AttrUi.slotAt(catalogue, option);
                session.kept().slot = slot != null ? slot : "";
            }
            else if (AttrUi.growth(op)) {
                option = AttrUi.growthOption(catalogue);
            }
            Magnitude first = range();
            if (first != null) {
                amount = first.initial();
            }
        }
        // a Stand row's range can move under a kept choice (its level or maximum changed by a write)
        amount(amount);
        int options = options().size();
        if (options > 0) {
            option = Math.clamp(option, 0, options - 1);
        }
    }

    // ---------------------------------------------------------------------------------------------- how far it goes
    /** What its amount may be on this target; null for none, and while the server has yet to say it. */
    @Nullable
    public Magnitude range() {
        return range(session, op, kind, row, option);
    }

    /** The amount an operation offers on a target: the awakening's levels on its Stand row, any other operation's own. */
    @Nullable
    static Magnitude range(PageSession session, OpDef op, TargetKind kind, int row, int option) {
        if (AttrUi.family(op)) {
            // an attribute's bounds come with the target's catalogue; the file's own range is no usable slider
            return AttrUi.range(op, option, session.catalogue(kind, row));
        }
        if (EnchantmentChoice.is(op)) {
            EnchantmentChoice.Entry named = enchantment(session, kind, row, option);
            return named == null ? null : EnchantmentChoice.levels(op, named);
        }
        Limits limits = CorpseLimitText.limits(op.id());
        return range(session.page(), op, kind, row, limits != null ? limits.values() : null);
    }

    /** The same of any other operation, by these values of the Saint's Corpse; null values: the server has sent none. */
    @Nullable
    private static Magnitude range(OwModel.Page page, OpDef op, TargetKind kind, int row,
            @Nullable Map<String, Double> corpse) {
        if (IndividualTime.is(op)) {
            IndividualTime.Range time = IndividualTime.range(corpse, who(page, kind, row));
            return time == null ? null : new Magnitude(time.freeze() ? 0 : time.min(), time.max(), IndividualTime.STEP,
                    IndividualTime.snap(time, 1), "multiplier");
        }
        double maxHealth = switch (kind) {
            case MARK -> page.mark(row).map(m -> (double) m.truth().maxHealth()).orElse(Double.NaN);
            case SELF -> page.self().maxHealth();
            default -> Double.NaN;
        };
        return SliderRange.narrow(StandOps.range(op, kind == TargetKind.STAND ? page.stand(row).orElse(null) : null),
                corpse != null ? corpse : Map.of(), maxHealth);
    }

    static double initial(OpDef op) {
        return op.magnitude() != null ? op.magnitude().initial() : 0;
    }

    /** What the individual time's rate may be on this target; null before the limits have come, and for another operation. */
    @Nullable
    IndividualTime.Range time() {
        return IndividualTime.is(op) ? time(session.page(), kind, row) : null;
    }

    @Nullable
    private static IndividualTime.Range time(OwModel.Page page, TargetKind kind, int row) {
        var limits = CorpseLimitText.limits(IndividualTime.ID);
        return limits != null ? IndividualTime.range(limits.values(), who(page, kind, row)) : null;
    }

    /** Whose time it would be. */
    static IndividualTime.Who who(OwModel.Page page, TargetKind kind, int row) {
        return IndividualTime.who(kind, kind == TargetKind.MARK && page.mark(row).map(OwModel.MarkRow::player).orElse(false));
    }

    /** What would let him still this target's time; null when he can. */
    @Nullable
    Component stillLock() {
        IndividualTime.Range time = time();
        if (time != null && time.freeze()) {
            return null;
        }
        CorpseCaps.Need need = IndividualTime.stillNeeds(IndividualTime.ladder(CorpseLimitText.limits(IndividualTime.ID)),
                who(session.page(), kind, row), session.corpseParts());
        return need != null ? need.needs() : Component.translatable("gui.rotp_twoh.cap.beyond");
    }

    /** The way its amount goes; null without one. */
    @Nullable
    AmountScale scale() {
        Magnitude range = range();
        return range == null ? null : new AmountScale(range, time());
    }

    /** A value of its amount as it is written: in the attribute's own format, as a change of slots, a level, a rate. */
    public Component word(double value) {
        if (IndividualTime.is(op)) {
            return IndividualTime.rate(value);
        }
        if (AttrUi.slots(op)) {
            return Component.literal((value > 0 ? "+" : "") + Math.round(value));
        }
        if (EnchantmentChoice.is(op)) {
            return EnchantmentChoice.level((int) Math.round(value));
        }
        ResourceLocation attribute = AttrUi.percent(op) ? null : attribute();
        if (attribute != null) {
            return AttrText.value(attribute, value);
        }
        Magnitude range = range();
        return range == null ? Component.empty() : Component.literal(MagnitudeText.slider(range, value));
    }

    /** The longest that what it writes can be set to last on this target, in seconds; -1 where nothing but he ends it. */
    int longestSeconds() {
        return longestSeconds(session, op, kind, row, option);
    }

    private static int longestSeconds(PageSession session, OpDef op, TargetKind kind, int row, int option) {
        String what = option >= 0 && option < op.options().size() ? op.options().get(option).id() : "";
        boolean player = kind == TargetKind.SELF || (PageOps.bits(session.page(), kind, row) & OwModel.T_PLAYER) != 0;
        return StateTimes.longestSeconds(op.id(), what, player, CorpseLimitText.values(op.id()));
    }

    boolean ends() {
        return op.kind() == OwCodes.Kind.STATE && ends(session, op, kind, row, query());
    }

    static boolean ends(PageSession session, OpDef op, TargetKind kind, int row, @Nullable OwPricing.Query query) {
        int option = query == null ? 0 : query.option();
        if (!op.external() && StateTimes.ends(op.id(), kind, session.holdSeconds(op),
                op.timed() ? longestSeconds(session, op, kind, row, option) : -1)) return true;
        if (query == null) return op.external();
        var key = OwQuotes.Key.of(query);
        var answer = session.answer(key);
        return answer == null ? op.external() && session.answers(key) : KindLine.timed(answer);
    }

    // ---------------------------------------------------------------------------------------------- attributes, slots
    @Nullable
    AttrCatalogue.View catalogue() {
        return session.catalogue(kind, row);
    }

    @Nullable
    ResourceLocation attribute() {
        return AttrUi.attributeAt(op, option);
    }

    /** The enchantments for the stack that is written on. */
    List<EnchantmentChoice.Entry> enchantments() {
        return EnchantmentChoice.of(session.enchantments(), PageOps.stack(session.page(), kind, row), OwItems.followed(kind));
    }

    /** The one he named; null before, or when the stack is gone. */
    @Nullable
    EnchantmentChoice.Entry enchantment() {
        return enchantment(session, kind, row, option);
    }

    @Nullable
    private static EnchantmentChoice.Entry enchantment(PageSession session, TargetKind kind, int row, int option) {
        return EnchantmentChoice.entry(session.enchantments(), PageOps.stack(session.page(), kind, row),
                OwItems.followed(kind), option);
    }

    /** What the target has now of the attribute, the slot or the growth this writes; null for no word. */
    @Nullable
    Component now() {
        AttrCatalogue.View catalogue = catalogue();
        if (catalogue == null) {
            return Component.translatable("gui.rotp_twoh.attr.wait");
        }
        if (AttrUi.slots(op)) {
            var slot = AttrUi.slotRow(catalogue, AttrUi.slotAt(catalogue, option));
            return slot == null ? null : Component.translatable("gui.rotp_twoh.slots.now_after", slot.count(),
                    slot.after((int) Math.round(amount)));
        }
        if (AttrUi.growth(op)) {
            return catalogue.adult() ? Component.translatable("gui.rotp_twoh.growth.now.baby")
                    : catalogue.baby() ? Component.translatable("gui.rotp_twoh.growth.now.adult") : null;
        }
        ResourceLocation attribute = attribute();
        AttributeRow has = AttrUi.row(catalogue, attribute);
        return attribute == null || has == null || has.current() == null ? null
                : Component.translatable("gui.rotp_twoh.attr.now", AttrText.value(attribute, has.current().value()));
    }

    /** Why this target cannot have the chosen attribute, slot or growth changed; null when it can, or nobody knows yet. */
    @Nullable
    private Component absent() {
        AttrCatalogue.View catalogue = AttrUi.family(op) ? catalogue() : null;
        if (catalogue == null) {
            return null;
        }
        if (AttrUi.slots(op)) {
            String slot = AttrUi.slotAt(catalogue, option);
            return slot == null ? Component.translatable("gui.rotp_twoh.slots.no_curios")
                    : AttrUi.slotCount(catalogue, slot) < 0 ? Component.translatable("gui.rotp_twoh.slots.absent") : null;
        }
        if (AttrUi.growth(op)) {
            return AttrUi.growthOpen(catalogue, option) ? null : Component.translatable(
                    catalogue.adult() || catalogue.baby() ? "gui.rotp_twoh.growth.already" : "gui.rotp_twoh.growth.none");
        }
        AttributeRow has = AttrUi.row(catalogue, attribute());
        return has == null || has.current() == null ? Component.translatable("gui.rotp_twoh.attr.absent") : null;
    }

    // ---------------------------------------------------------------------------------------------- whether it can be written
    /** What the server has yet to send before he can set the amount; null for nothing. */
    @Nullable
    public Component waits() {
        if (IndividualTime.is(op) && time() == null) {
            return Component.translatable("gui.rotp_twoh.individual_time.waiting");
        }
        return op.magnitude() != null && !unnamed() && range() == null && absent() == null
                ? Component.translatable("gui.rotp_twoh.attr.wait") : null;
    }

    /** The order as a write would send it now. */
    public OwPricing.Query query() {
        return query(session, op, kind, row, amount, option, shape(), lasts());
    }

    static OwPricing.Query query(PageSession session, OpDef op, TargetKind kind, int row, double amount, int option,
            int shape, boolean lasts) {
        // a position operation is priced with the destination it would be written with (audit C9)
        return new OwPricing.Query(op, kind, row, amount, option, lasts, -1, shape, session.places().input(op, kind),
                session.places().secondRow(op, kind));
    }

    /** What it costs in souls as it is set; -1 while nobody has said it. */
    public long price() {
        return OwPricing.price(query());
    }

    /**
     * Whether it can be written as it is set now, for how much, or why not. While the change itself is still to be chosen
     * it is as open as its row; {@link LineOffer.State#UNCHOSEN} then has no words, as the choice itself asks for it.
     */
    public LineOffer offer() {
        return offer(query());
    }

    private LineOffer offer(OwPricing.Query order) {
        if (!PageOps.exists(session.page(), kind, row)) {
            return LineOffer.refused(PageOps.gone(kind));
        }
        boolean chosen = !opens() && !unnamed();
        StateCode state = chosen ? OwPricing.availability(order) : ops.row(op, kind, row).state();
        if (state == StateCode.ASCENSION_REQUIRED) {
            return LineOffer.refused(state.label());
        }
        OwQuotes.Answer answer = chosen ? session.answer(OwQuotes.Key.of(order)) : null;
        CorpseCaps.Need part = answer != null ? ops.needs(op, kind, answer) : ops.needs(op, kind, row, area());
        Component lock = part != null ? part.needs() : BlockShapes.offered(op, kind)
                ? BlockShapes.lock(op.shapes().get(shape()), CorpseLimitText.limits(op.id())) : null;
        if (lock != null) {
            return LineOffer.locked(lock);
        }
        Component missing = session.places().missing(op, kind, row, session.page());
        if (missing != null) {
            return LineOffer.unchosen(missing);
        }
        lock = session.places().lock(op, kind);
        if (lock != null) {
            return LineOffer.locked(lock);
        }
        Component absent = absent();
        if (absent != null) {
            return LineOffer.refused(absent);
        }
        if (waits() != null) {
            return LineOffer.asking();
        }
        if (state != StateCode.OK) {
            return LineOffer.refused(BodySize.is(op) && state == StateCode.POSITION_UNSAFE
                    ? Component.translatable("gui.rotp_twoh.page.size.no_room") : state.label());
        }
        if (!chosen) {
            return new LineOffer(LineOffer.State.UNCHOSEN, LineOffer.NO_PRICE, null, List.of());
        }
        return PagePrices.offer(OwPricing.price(order), session.page().souls(), answer);
    }

    /** Whom an area takes, as the server counted them. */
    record Taken(int count, List<Component> names) {
        /** "Takes 5: Zombie ×3, Arrow ×2". */
        Component line() {
            return Component.translatable("gui.rotp_twoh.page.erase.taken", count,
                    ComponentUtils.formatList(names, Component.translatable("gui.rotp_twoh.page.batch.failed.sep")));
        }
    }

    /** Null when it takes nobody but its target, and while nobody has said it. */
    @Nullable
    Taken taken() {
        OwQuotes.Answer answer = BlockShapes.erases(op) && BlockShapes.offered(op, kind)
                ? session.answer(OwQuotes.Key.of(query())) : null;
        var detail = answer != null ? answer.detail() : null;
        if (detail == null || detail.affectedCount() == 0) {
            return null;
        }
        List<Component> names = new ArrayList<>();
        detail.choices().getOrDefault("taken", List.of()).forEach(name -> names.add(Component.translatable(
                "gui.rotp_twoh.page.erase.many", name.label().component(), name.label().arguments().getFirst())));
        detail.choices().getOrDefault("more", List.of()).forEach(rest -> names.add(rest.label().component()));
        return new Taken(detail.affectedCount(), names);
    }

    // ---------------------------------------------------------------------------------------------- what goes out
    /** All that is chosen: while it is the same, what he wrote of it stands. */
    private record Choice(OwPricing.Query query, int holdSeconds) {}

    private Choice choice() {
        return new Choice(query(), session.holdSeconds(op));
    }

    /** Why it has to wait now, while he speaks another write; null when it need not. */
    @Nullable
    public Component busy() {
        return ops.busy(kind, row);
    }

    /**
     * Whether its button takes a press now: not while it has to {@linkplain #busy() wait}, not again before the last press
     * is answered, nor as a double click.
     */
    public boolean takes() {
        return busy() == null && wrote.takes(kind, row, op.index(), session.gameTime());
    }

    /**
     * Sends it as it is set now, at the price that is shown, and says whether it was sent: only what is
     * {@linkplain LineOffer.State#READY ready} is, by a button that {@linkplain #takes() takes} a press. What came of it
     * arrives as an answer.
     */
    public boolean write() {
        OwPricing.Query order = query();
        LineOffer offer = offer(order);
        if (!offer.ready() || !takes()) {
            return false;
        }
        wrote();
        if (PositionChoice.takesDestination(op.id().getPath())) {
            OwRequests.inscribePosition(session.page().nonce(), kind, row, op.index(), order.magnitude(), order.option(),
                    order.position(), order.secondRow(), offer.souls());
        }
        else {
            OwRequests.inscribe(session.page().nonce(), kind, row, op.index(), order.magnitude(), order.option(),
                    order.permanent(), -1, order.shape(), session.holdSeconds(op), offer.souls());
        }
        return true;
    }

    /** The window of its own sends what he chose there: from here on it counts as written, once it is answered so. */
    void wrote() {
        wrote.pressed(kind, row, op.index(), choice(), session.lastReceipt(), session.gameTime());
    }

    /**
     * Whether just this is written already, by his own last write: then no reason against it is told until he picks
     * something else, since he sees it done.
     */
    public boolean stands() {
        return wrote.stands(choice());
    }

    /** Whether a quick slot can hold it: one is written on what he aims at, so not what only a marked Stand or a cell takes. */
    boolean pinnable() {
        return !op.standOnly() && !op.cellOnly() && !unnamed();
    }

    /** Keeps it in a quick slot as it is set now. */
    public void pin(int slot) {
        OwPricing.Query order = query();
        if (PositionChoice.takesDestination(op.id().getPath())) {
            OwRequests.pinPosition(session.page().nonce(), op.index(), order.magnitude(), order.option(), slot,
                    order.position(), kind == TargetKind.SELF);
        }
        else {
            OwRequests.pin(session.page().nonce(), kind, row, op.index(), order.magnitude(), order.shape(), order.option(),
                    order.permanent(), slot, session.holdSeconds(op));
        }
    }
}
