package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.AttrCatalogue;
import rotp.addons.twoh.client.overwrite.AttrUi;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.FormVariants;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.StartRefusal;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.core.api.entity.BossLikeEntities;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

/**
 * The operations listed on one target at a time, asked of the server and kept until its answers are in; and why one of
 * them is shut. Draws nothing. Client thread.
 */
public final class OpList {
    /** How long a target's list waits for all of its answers before it is shown as far as it is known (game ticks). */
    private static final int WAIT_TICKS = 15;

    /** What was listed last; {@code whole}: with all that was asked for it answered, or waited for long enough. */
    private record Listed(PageOps.Target target, PageOps.Listing listing, boolean whole) {}

    /** Why an operation cannot be written, in a few words; {@code lock}: something he can still get would open it. */
    public record Shut(Component reason, boolean lock) {}

    private final PageSession session;
    @Nullable
    private Listed listed;
    /** What was just looked up asked something the server has not answered yet. */
    private boolean unanswered;
    /** Since when the list of this target waits for answers, in game time; -1 while it does not. */
    private long waitingSince = -1;

    public OpList(PageSession session) {
        this.session = session;
    }

    /** What the list asks of the session: its orders, the server's answers to them and its settings. */
    private final PageOps.Asks asks = new PageOps.Asks() {
        @Override
        public List<OwPricing.Query> selections(OpDef op, TargetKind kind, int row) {
            if (op.external()) {
                return ExternalDetail.previews(op, kind, row);
            }
            OwModel.Magnitude range = AttrUi.attribute(op) ? null : PageDraft.range(session, op, kind, row, 0);
            double first = range != null ? range.initial() : PageDraft.initial(op);
            AttrCatalogue.View slots = AttrUi.slots(op) ? session.catalogue(kind, row) : null;
            if (slots != null) {
                List<OwPricing.Query> out = new ArrayList<>();
                for (int i = 0; i < slots.slotIds().size(); i++) {
                    out.add(PageDraft.query(session, op, kind, row, first, i, 0, false));
                }
                return out;
            }
            return PageOps.selections(PageDraft.query(session, op, kind, row, first, 0, 0, false), range,
                    session.places().offers(op, kind));
        }

        @Override
        public StateCode state(OwPricing.Query query) {
            OwQuotes.Answer answer = answer(OwQuotes.Key.of(query));
            return OwRows.availability(session.page(), query, answer == null ? null : answer.state());
        }

        @Override
        public StateCode change(OpDef op, TargetKind kind, int row) {
            OwQuotes.Key key = PageOps.change(session.page(), op, kind, row, session.enchantments());
            OwQuotes.Answer answer = key == null ? null : answer(key);
            return OwRows.availability(session.page(), PageDraft.query(session, op, kind, row, 0, -1, 0, false),
                    answer == null ? null : answer.state());
        }

        @Nullable
        private OwQuotes.Answer answer(OwQuotes.Key key) {
            OwQuotes.Answer answer = session.answer(key);
            unanswered |= answer == null && session.answers(key);
            return answer;
        }

        @Override
        public boolean switchedOff(OpDef op) {
            return OwPricing.switchedOff(op.index());
        }
    };

    /** The target became another thing under the same row: its list is made anew. */
    void forget() {
        listed = null;
    }

    /**
     * What is listed on this target now, {@code chosen} (a catalogue index, -1 for none) in any case as long as it fits.
     * Null while a new list waits for its answers, so that what the server is about to refuse does not flash up; one that
     * was shown stays as it is while its prices are asked anew.
     */
    @Nullable
    public PageOps.Listing on(TargetKind kind, int row, int chosen) {
        PageOps.Target target = new PageOps.Target(kind, row);
        Listed before = listed != null && listed.target().equals(target) ? listed : null;
        unanswered = false;
        PageOps.Listing asked = PageOps.list(session.page(), session.operations(), kind, row, chosen, asks);
        if (before == null || waitingSince < 0 && unanswered) {
            waitingSince = session.gameTime();
        }
        boolean waits = unanswered && session.gameTime() - waitingSince < WAIT_TICKS;
        if (!waits) {
            waitingSince = -1;
        }
        boolean whole = !waits || before != null && before.whole();
        listed = new Listed(target, waits && whole ? before.listing() : asked, whole);
        return whole ? listed.listing() : null;
    }

    /** Whether the target can take the operation at all, as far as this client knows by itself. */
    boolean takes(OpDef op, TargetKind kind, int row) {
        return PageOps.takes(session.page(), session.operations(), op, kind, row, asks);
    }

    /** What the server says of the operation on this target; null while it has not answered all that was asked for it. */
    @Nullable
    StateCode word(OpDef op, TargetKind kind, int row) {
        unanswered = false;
        StateCode state = row(op, kind, row).state();
        return unanswered ? null : state;
    }

    /** What the list holds of an operation on this target; one it does not hold is asked for by itself. */
    public PageOps.Row row(OpDef op, TargetKind kind, int row) {
        if (listed != null && listed.target().equals(new PageOps.Target(kind, row))) {
            for (PageOps.Row each : listed.listing().rows()) {
                if (each.op() == op) {
                    return each;
                }
            }
        }
        return PageOps.row(op, kind, row, asks);
    }

    /**
     * Why the operation cannot be written on this target as its row shows it; null when it can. {@code area}: it is
     * written on all that is around the target.
     */
    @Nullable
    public Shut shut(OpDef op, TargetKind kind, int row, boolean area) {
        StateCode state = row(op, kind, row).state();
        if (state == StateCode.ASCENSION_REQUIRED) {
            return new Shut(state.label(), true);
        }
        CorpseCaps.Need need = needs(op, kind, row, area);
        if (need != null) {
            return new Shut(Component.translatable("gui.rotp_twoh.cap.needs_short", need.who()), true);
        }
        return state == StateCode.OK ? null : new Shut(state.label(), PageOps.locked(state));
    }

    /**
     * Why a write on this target has to wait now; null when it need not. What he does to the world or to himself he speaks
     * first, one at a time; every other write goes at once, even meanwhile.
     */
    @Nullable
    public Component busy(TargetKind kind, int row) {
        boolean spoken = kind == TargetKind.WORLD || kind == TargetKind.SELF
                || kind == TargetKind.STAND && session.page().stand(row).filter(StandOps::own).isPresent();
        return spoken ? session.speaking() : null;
    }

    /**
     * What of the Saint's Corpse an operation waits for on this target, written on all around it or not ({@code area}):
     * its own threshold, else what the server's refusal of its row takes; null for nothing.
     */
    @Nullable
    public CorpseCaps.Need needs(OpDef op, TargetKind kind, int row, boolean area) {
        CorpseCaps.Need gate = CorpseCaps.lock(CorpseCaps.of(op.id()), session.corpseParts(), variants(op, kind, row, area));
        PageOps.Row shown = gate != null ? null : row(op, kind, row);
        if (shown == null || !PageOps.locked(shown.state())) {
            return gate;
        }
        OwQuotes.Key key = shown.query() != null ? OwQuotes.Key.of(shown.query())
                : PageOps.change(session.page(), op, kind, row, session.enchantments());
        return key == null ? null : needs(op, kind, session.answer(key));
    }

    /** What of the Saint's Corpse a refusal on this kind of target takes; null for nothing. */
    @Nullable
    CorpseCaps.Need needs(OpDef op, TargetKind kind, @Nullable OwQuotes.Answer refused) {
        return refused == null || refused.code() == null ? null
                : StartRefusal.need(refused.code(), StartRefusal.Op.of(op).on(kind), session.corpseParts());
    }

    /**
     * The variants every use of the operation on this target has: a form change's by its source, erasing's by whom it
     * takes; none otherwise.
     */
    private List<String> variants(OpDef op, TargetKind kind, int row, boolean area) {
        // around a marked being each creature answers for itself
        if (BlockShapes.erases(op) && kind == TargetKind.MARK && !area) {
            return session.page().mark(row).map(m -> List.of(m.player() ? "player"
                    : BossLikeEntities.is(BuiltInRegistries.ENTITY_TYPE.get(m.type())) ? "boss" : "creature"))
                    .orElse(List.of());
        }
        FormTable.Source source = PageOps.isForm(op) ? PageOps.source(session.page(), kind, row) : null;
        return source != null ? FormVariants.mandatory(source) : List.of();
    }
}
