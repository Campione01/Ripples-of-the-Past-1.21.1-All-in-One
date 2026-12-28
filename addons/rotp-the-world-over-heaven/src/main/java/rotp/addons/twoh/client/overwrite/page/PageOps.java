package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.AttrUi;
import rotp.addons.twoh.client.overwrite.CorpseOps;
import rotp.addons.twoh.client.overwrite.EnchantmentChoice;
import rotp.addons.twoh.client.overwrite.FormVariants;
import rotp.addons.twoh.client.overwrite.OwCells;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.FormKind;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.CrosshairRow;
import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.PositionChoice;
import rotp.addons.twoh.client.overwrite.PositionChoice.Destination;
import rotp.addons.twoh.net.OverwriteWire.HoldDomain;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.addons.twoh.overwrite.conversion.FormTable.Into;
import rotp.addons.twoh.overwrite.past.PastProvider;
import rotp.core.api.overwrite.SubjectRef;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.Blocks;

/**
 * Which operations the page lists on a target: those that can be written on it now, and those that only a missing part
 * of the Saint's Corpse shuts. What the target is comes from its synced facts, the rest from the server's answers. Pure.
 */
public final class PageOps {
    /** The operations the item editor writes; on a stack it can write on their detail opens it. */
    static final Set<String> EDITOR_OPS = Set.of("item_aura", "item_meal", "item_durability", "item_never_consumed");
    /** The operations that move a target to a place he names. */
    private static final Set<String> PLACED = Set.of("pos_banish", "pos_recall", "pos_swap");
    /** The refusals a part of the Saint's Corpse lifts. */
    private static final Set<StateCode> LOCKS = EnumSet.of(StateCode.CORPSE_THRESHOLD, StateCode.CORPSE_LIMIT,
            StateCode.REVIVE_PART, StateCode.REVIVE_ALL, StateCode.FEWER_PARTS);

    /**
     * A listed operation and the selection whose price it shows: none while a field has to be filled in first, or for a
     * change that he has to choose first.
     */
    public record Row(OpDef op, @Nullable OwPricing.Query query, StateCode state) {}

    /** What the page lists on a target; with nothing to list, the reason that shut most of its operations. */
    public record Listing(List<Row> rows, @Nullable StateCode nothing) {
        public Listing {
            rows = List.copyOf(rows);
        }
    }

    /** What the page would send for a row, and what it has been told. */
    public interface Asks {
        /**
         * What to try of an operation on this target, the selection its detail opens with first; a null one needs a
         * field filled in before it can be sent.
         */
        List<OwPricing.Query> selections(OpDef op, TargetKind kind, int row);

        StateCode state(OwPricing.Query query);

        /** The word on {@link PageOps#change}. */
        StateCode change(OpDef op, TargetKind kind, int row);

        boolean switchedOff(OpDef op);
    }

    private PageOps() {}

    /** What his time for an operation is filed under. */
    static HoldKey holdKey(OpDef op) {
        return new HoldKey(HoldDomain.OPERATION, op.id());
    }

    /** Whether only a missing part of the Saint's Corpse shuts it: the one refusal the list shows. */
    public static boolean locked(StateCode state) {
        return LOCKS.contains(state);
    }

    /** Whether an operation in this state is offered: it can be written, or a part of the Saint's Corpse is all it lacks. */
    static boolean offered(StateCode state) {
        return state == StateCode.OK || locked(state);
    }

    /** The state that is met most often among several; of two met as often the one that came first. */
    static final class MostSaid {
        private final Map<StateCode, Integer> met = new EnumMap<>(StateCode.class);
        @Nullable
        private StateCode most;

        void add(StateCode state) {
            if (met.merge(state, 1, Integer::sum) > (most == null ? 0 : met.get(most))) {
                most = state;
            }
        }

        /** Null when none was met. */
        @Nullable
        StateCode get() {
            return most;
        }
    }

    /** A target of the page: what kind it is, and its row. */
    public record Target(TargetKind kind, int row) {
        static final Target NONE = new Target(TargetKind.NONE, -1);
    }

    /** Whether the page goes on with what the target he wrote on became: only while he still looks at that one. */
    static boolean follows(Page page, Target shown, @Nullable Target written) {
        return page.openKind() != TargetKind.NONE && shown.equals(written);
    }

    /**
     * The target the page goes on with in a renewed session: the one it shows, as long as it is there. If that is gone and the
     * page names a target, it has become that one without a press of his, as when the time of a form is up.
     */
    static Target renewed(Page page, Target shown, @Nullable Target written) {
        boolean gone = switch (shown.kind()) {
            case MARK, DEAD, CROSSHAIR -> !exists(page, shown.kind(), shown.row());
            default -> false;
        };
        return follows(page, shown, written) || gone && page.openKind() != TargetKind.NONE
                ? new Target(page.openKind(), page.openRow())
                : listed(page, shown.kind(), shown.row()) ? shown : Target.NONE;
    }

    /** Whether a renewed page has another thing where he aims than before: that has no row number to tell it by. */
    static boolean replaced(Page page, Target shown) {
        return shown.kind() == TargetKind.CROSSHAIR && page.openKind() == TargetKind.CROSSHAIR;
    }

    /** The target as it is called now: a cell that something else lies in has another row. The same object while it is the same. */
    static Target now(Target target) {
        int row = target.kind() == TargetKind.CELL ? OwCells.now(target.row()) : target.row();
        return row == target.row() ? target : new Target(target.kind(), row);
    }

    private static boolean listed(Page page, TargetKind kind, int row) {
        return switch (kind) {
            case MARK, DEAD, STAND -> exists(page, kind, row);
            default -> true;
        };
    }

    /** Whether the target is there now. */
    static boolean exists(Page page, TargetKind kind, int row) {
        return switch (kind) {
            case MARK -> page.mark(row).isPresent();
            case DEAD -> page.deadRow(row).isPresent() || page.restorableRow(row).isPresent();
            case STAND -> page.stand(row).isPresent();
            case CROSSHAIR -> page.crosshair() != null && page.crosshair().present();
            case CROSSHAIR_FRONT -> hasFront(page.crosshair());
            case SELF -> true;
            case HELD -> OwItems.held(row == 1) != null;
            case CELL -> OwCells.present(row);
            default -> false;
        };
    }

    /** What the target is called; null for one that is not there, and for a world effect. */
    @Nullable
    static Component name(Page page, TargetKind kind, int row) {
        return switch (kind) {
            case MARK -> page.mark(row).map(MarkRow::name).orElse(null);
            case DEAD -> page.deadRow(row).map(OwModel.DeadRow::name)
                    .or(() -> page.restorableRow(row).map(OwModel.RestorableRow::name)).orElse(null);
            case CROSSHAIR -> page.crosshair() != null ? page.crosshair().name() : null;
            case CROSSHAIR_FRONT -> page.crosshair() != null ? Component.translatable(
                    "gui.rotp_twoh.page.crosshair.front_of", page.crosshair().name()) : null;
            case SELF -> Component.translatable("gui.rotp_twoh.page.self");
            case HELD -> OwItems.held(row == 1) != null ? OwItems.held(row == 1).name() : null;
            case CELL -> !OwCells.present(row) ? null : OwCells.cell(row) == null
                    ? Component.translatable("gui.rotp_twoh.form.filter.all") : OwCells.cell(row).item() == null
                    ? Component.translatable("overwrite.rotp_twoh.op.rotp_twoh.block_full.option.empty")
                    : OwCells.cell(row).item().name();
            case STAND -> page.stand(row).map(OwModel.StandRow::standName).orElse(null);
            default -> null;
        };
    }

    /** Whether a detail names its target: only the free space in front of somebody is not what the left page is about. */
    static boolean namesTarget(TargetKind kind) {
        return kind == TargetKind.CROSSHAIR_FRONT;
    }

    /** Whether a race can be written on it (ADDENDUM-57): a marked being that is there, and he himself. */
    static boolean takesRace(Page page, TargetKind kind, int row) {
        return kind == TargetKind.SELF
                || kind == TargetKind.MARK && page.mark(row).filter(m -> !m.erased() && !m.isTrace()).isPresent();
    }

    /** Whether the page has a list of all that the target has lived through; a server that knows of none has no operation for it. */
    static boolean tellsPast(Page page, List<OpDef> ops, TargetKind kind, int row) {
        return takesRace(page, kind, row) && ops.stream().anyMatch(PageOps::isPast);
    }

    /** Written on the lines of that list, and in no group of its own. */
    static boolean isPast(OpDef op) {
        return PastProvider.writes(op.id());
    }

    /** What the page says of a target that is not there. */
    static Component gone(TargetKind kind) {
        return Component.translatable(kind == TargetKind.HELD ? "gui.rotp_twoh.page.hand.empty"
                : "gui.rotp_twoh.page.target.lost");
    }

    /** What the target is, as {@link OwModel}'s target bits; 0 when the page has no such row. */
    public static int bits(Page page, TargetKind kind, int row) {
        return switch (kind) {
            case MARK -> page.mark(row).map(m -> m.player() ? OwModel.T_PLAYER | OwModel.T_LIVING
                    : OwModel.T_LIVING).orElse(0);
            case DEAD -> OwModel.T_DEAD;
            case SELF -> OwModel.T_SELF;
            case HELD -> OwModel.T_ITEM;
            case CELL -> OwCells.present(row) ? OwModel.T_CELL : 0;
            case CROSSHAIR -> page.crosshair() == null ? 0 : switch (page.crosshair().kind()) {
                case BLOCK -> OwModel.T_BLOCK;
                case FLUID -> OwModel.T_FLUID;
                case ENTITY -> OwModel.T_OBJECT;
            };
            case CROSSHAIR_FRONT -> hasFront(page.crosshair()) ? OwModel.T_FRONT : 0;
            case STAND -> page.stand(row).isPresent() ? OwModel.T_STAND : 0;
            default -> 0;
        };
    }

    /** A block or fluid the page locked has a face, and the empty space in front of it is a target too (brief 5.1a). */
    public static boolean hasFront(@Nullable CrosshairRow row) {
        return row != null && row.present() && row.pos() != null && row.kind() != OwCodes.CrosshairKind.ENTITY;
    }

    static boolean isForm(OpDef op) {
        return "form".equals(op.id().getPath());
    }

    static boolean isRestore(OpDef op) {
        return "restore_truth".equals(op.id().getPath());
    }

    /** Whether the change itself is chosen in a window of its own: a form's result, the edit of a stack. */
    static boolean opens(OpDef op, TargetKind kind) {
        return !op.external() && (isForm(op) || OwItems.followed(kind) && EDITOR_OPS.contains(op.id().getPath()));
    }

    /** The stack an item operation writes on: in that hand, in that cell, or the dropped one as the page found it. */
    @Nullable
    public static OwItems.Held stack(Page page, TargetKind kind, int row) {
        return kind == TargetKind.HELD ? OwItems.held(row == 1)
                : kind == TargetKind.CELL ? OwCells.cell(row) == null ? null : OwCells.cell(row).item()
                : kind == TargetKind.CROSSHAIR && page.crosshair() != null ? page.crosshair().stack() : null;
    }

    /** What a form change on this target starts from; null for a target it cannot change. */
    @Nullable
    public static FormTable.Source source(Page page, TargetKind kind, int row) {
        if (kind == TargetKind.CROSSHAIR && OwRows.subject(kind, row) == SubjectRef.Kind.ITEM_ENTITY) {
            return FormTable.Source.ITEM;
        }
        if (kind == TargetKind.CELL && OwCells.cell(row) == null) {
            // all that lies in a chest does not turn into one thing
            return null;
        }
        boolean player = kind == TargetKind.MARK && page.mark(row).map(MarkRow::player).orElse(false);
        CrosshairRow cross = page.crosshair();
        return FormVariants.source(kind, player, cross != null ? cross.kind() : null);
    }

    /** Whether this server has the operation switched on and the target can take it at all. */
    static boolean takes(Page page, List<OpDef> ops, OpDef op, TargetKind kind, int row, Asks asks) {
        return !asks.switchedOff(op) && fits(page, ops, op, kind, row);
    }

    /**
     * Whether the target can take the operation at all. Restore Truth is for what an overwrite took away; what is
     * written on someone who is still there goes back entry by entry.
     */
    private static boolean fits(Page page, List<OpDef> ops, OpDef op, TargetKind kind, int row) {
        if (op.source() != null && !page.allowsOperation(kind, row, op.source().handler()) || !AttrUi.listed(op, ops)) {
            return false;
        }
        int bits = bits(page, kind, row);
        if (op.external()) {
            // a provider's modes name their own subjects (players, mobs, held items...), checked on the row's facts
            return CorpseOps.listed(op, false, bits, kind, row);
        }
        if (!CorpseOps.listed(op.group(), false, bits)) {
            return false;
        }
        if (kind == TargetKind.CROSSHAIR_FRONT && isForm(op)) {
            // an item or a block made in the empty space (Arm v5, CROSSHAIR_FRONT)
            return bits != 0;
        }
        if (!op.fits(bits) || !OwRows.fits(op, kind, row)
                || kind == TargetKind.CELL && isForm(op) && source(page, kind, row) == null) {
            return false;
        }
        String path = op.id().getPath();
        if (isRestore(op)) {
            return kind != TargetKind.STAND && page.restoreStatus(kind, row).isPresent();
        }
        if (EDITOR_OPS.contains(path)) {
            return OwItems.followed(kind) && smallest(path, stack(page, kind, row)) != null;
        }
        boolean trace = kind == TargetKind.MARK && page.mark(row).map(MarkRow::isTrace).orElse(false);
        return (!trace || TraceRows.allows(path))
                && (kind != TargetKind.STAND || page.stand(row).map(s -> StandOps.offers(op, s,
                        index -> ops.stream().filter(o -> o.index() == index).findFirst())).orElse(true));
    }

    /**
     * What to try of a built-in operation: {@code first} as its detail opens, then its other options, else both ends of
     * {@code range}; a position operation is tried at each of {@code ways}, which are none when he has nowhere to name.
     */
    public static List<OwPricing.Query> selections(OwPricing.Query first, @Nullable OwModel.Magnitude range,
            List<Destination> ways) {
        OpDef op = first.op();
        List<OwPricing.Query> out = new ArrayList<>();
        if (PositionChoice.takesDestination(op.id().getPath())) {
            for (Destination way : ways) {
                out.add(new OwPricing.Query(op, first.target(), first.row(), first.magnitude(), first.option(),
                        first.permanent(), first.recordIndex(), first.shape(), way.input(), way.secondRow()));
            }
            return out;
        }
        out.add(first);
        int options = AttrUi.attribute(op) ? 1 : OwRows.choices(op, first.target(), first.row()).size();
        if (options > 1) {
            for (int option = 0; option < options; option++) {
                if (option != first.option()) {
                    out.add(with(first, first.magnitude(), option));
                }
            }
        }
        else if (range != null && !AttrUi.attribute(op)) {
            for (double amount : new double[] {range.min(), range.max()}) {
                if (Double.isFinite(amount) && amount != first.magnitude()) {
                    out.add(with(first, amount, first.option()));
                }
            }
        }
        return out;
    }

    private static OwPricing.Query with(OwPricing.Query q, double magnitude, int option) {
        return new OwPricing.Query(q.op(), q.target(), q.row(), magnitude, option, q.permanent(), q.recordIndex(),
                q.shape(), q.position(), q.secondRow());
    }

    /**
     * For a change he has to choose first, one that any target of its kind takes, so that a refusal can only mean this
     * target: himself into a portal, another being into a pig, anything else into the commonest thing he can make, a
     * stack by the smallest edit, an enchantment that this item takes. Null when there is nothing to try.
     */
    @Nullable
    public static OwQuotes.Key change(Page page, OpDef op, TargetKind kind, int row,
            @Nullable Registry<Enchantment> enchantments) {
        if (EnchantmentChoice.is(op)) {
            return EnchantmentChoice.probe(op, kind, row, enchantments, stack(page, kind, row));
        }
        if (!isForm(op)) {
            OwRequests.ItemEdit edit = smallest(op.id().getPath(), stack(page, kind, row));
            return edit == null ? null : OwQuotes.Key.itemEdit(kind, row, op.index(), edit, false);
        }
        FormTable.Source source = source(page, kind, row);
        if (source == null) {
            return null;
        }
        return switch (source) {
            case SELF -> OwQuotes.Key.form(kind, row, op.index(), 0, FormKind.BLOCK,
                    BuiltInRegistries.BLOCK.getId(Blocks.NETHER_PORTAL), 1, FormTable.natural(source, Into.PORTAL), false);
            case LIVING, PLAYER -> OwQuotes.Key.form(kind, row, op.index(), 0, FormKind.ENTITY,
                    BuiltInRegistries.ENTITY_TYPE.getId(EntityType.PIG), 1, FormTable.natural(source, Into.CREATURE), false);
            case EMPTY, BLOCK, FLUID, OBJECT, ITEM, HELD, CELL -> OwItems.commonest().map(raw -> OwQuotes.Key.form(kind, row,
                    op.index(), 0, FormKind.ITEM, raw, 1, FormTable.natural(source, Into.ITEM), false)).orElse(null);
        };
    }

    /** One change of the item editor's operation, the rest of the stack as it is; null when it has none to choose. */
    @Nullable
    private static OwRequests.ItemEdit smallest(String path, @Nullable OwItems.Held held) {
        if (held == null) {
            return null;
        }
        OwItems.Props is = held.props();
        boolean grant = path.equals("item_aura") || path.equals("item_meal");
        boolean eaten = path.equals("item_meal");
        List<OwItems.Rule> allowed = eaten ? OwItems.rules().meal() : OwItems.rules().aura();
        if (grant && allowed.isEmpty()) {
            return null;
        }
        return new OwRequests.ItemEdit(eaten ? "EATEN" : "HELD",
                grant ? List.of(new OwItems.Effect(allowed.getFirst().effect(), 1)) : List.of(),
                grant ? Math.min(60, OwItems.rules().maxSeconds()) * 20 : 0, false, false,
                is.extraDurability() + (path.equals("item_durability") ? 1 : 0), is.unbreakable(),
                is.neverConsumed() != path.equals("item_never_consumed"));
    }

    /**
     * A refusal that only means a value he has yet to choose (an attribute the target lacks, a place without footing, a
     * result out of his reach) leaves the operation open: its own part of the page says it of that value.
     */
    private static StateCode open(OpDef op, StateCode state) {
        if (op.external()) {
            return state;
        }
        String path = op.id().getPath();
        boolean already = state == StateCode.ALREADY_SO || state == StateCode.ALREADY_EXISTS;
        boolean his;
        if (EDITOR_OPS.contains(path) || EnchantmentChoice.is(op)) {
            his = already;
        }
        else if (AttrUi.attribute(op)) {
            // one that harms may be shut to him where one that helps is open
            his = already || state == StateCode.WRONG_TARGET || state == StateCode.NO_PERMISSION
                    || state == StateCode.PVP_OFF || state == StateCode.POSITION_UNSAFE || state == StateCode.FORM_DECIDES;
        }
        else if (isForm(op)) {
            // it only is already what was asked for
            his = state == StateCode.NOT_OWNED || state == StateCode.TOO_RARE || state == StateCode.NO_ROOM || already;
        }
        else {
            // what stands already can be written again for another time
            his = op.timed() && already || PLACED.contains(path)
                    && (state == StateCode.POSITION_UNSAFE || state == StateCode.POSITION_RETURN_LOCKED);
        }
        return his ? StateCode.OK : state;
    }

    /**
     * What the list shows of an operation on this target: its first selection, or the option that can be written when
     * the first one cannot; an operation that some other amount or place opens keeps its first selection. When nothing
     * of it can be written, what a part of the Saint's Corpse opens stands before any other refusal.
     */
    public static Row row(OpDef op, TargetKind kind, int row, Asks asks) {
        if (opens(op, kind) || EnchantmentChoice.is(op)) {
            return new Row(op, null, open(op, asks.change(op, kind, row)));
        }
        List<OwPricing.Query> selections = asks.selections(op, kind, row);
        if (selections.isEmpty()) {
            return new Row(op, null, StateCode.WRONG_TARGET);
        }
        OwPricing.Query first = selections.getFirst();
        StateCode refused = first == null ? StateCode.OK : open(op, asks.state(first));
        if (refused == StateCode.OK) {
            return new Row(op, first, StateCode.OK);
        }
        // all of them are asked before any is judged, so that they reach the server in one request
        List<StateCode> states = new ArrayList<>(List.of(refused));
        for (OwPricing.Query each : selections.subList(1, selections.size())) {
            states.add(each == null ? StateCode.OK : open(op, asks.state(each)));
        }
        for (int i = 1; i < states.size(); i++) {
            OwPricing.Query each = selections.get(i);
            if (states.get(i) == StateCode.OK && each != null && each.option() != first.option()) {
                return new Row(op, each, StateCode.OK);
            }
        }
        if (states.contains(StateCode.OK)) {
            return new Row(op, first, StateCode.OK);
        }
        for (int i = 0; i < states.size(); i++) {
            if (locked(states.get(i))) {
                return new Row(op, selections.get(i), states.get(i));
            }
        }
        return new Row(op, first, refused);
    }

    /**
     * The operations the page lists on this target, in the catalogue's order. The chosen one stays while it fits, for
     * the answer to what was written with it.
     */
    public static Listing list(Page page, List<OpDef> ops, TargetKind kind, int row, int chosen, Asks asks) {
        List<Row> out = new ArrayList<>();
        MostSaid refused = new MostSaid();
        for (OpDef op : ops) {
            if (!takes(page, ops, op, kind, row, asks)) {
                continue;
            }
            Row each = row(op, kind, row, asks);
            if (offered(each.state()) || op.index() == chosen) {
                out.add(each);
            }
            else {
                refused.add(each.state());
            }
        }
        return new Listing(out, out.isEmpty() ? refused.get() : null);
    }
}
