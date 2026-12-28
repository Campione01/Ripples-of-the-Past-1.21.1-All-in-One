package rotp.addons.twoh.client.overwrite.page;

import java.util.List;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.line.LineClass;
import rotp.addons.twoh.client.overwrite.line.LinePlace;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;
import rotp.addons.twoh.client.overwrite.past.ToldPast;
import rotp.addons.twoh.net.PastPayloads;
import rotp.addons.twoh.overwrite.past.PastLine.State;
import rotp.addons.twoh.overwrite.past.PastOption.Write;

import net.minecraft.resources.ResourceLocation;

/**
 * What a being has lived through, as the server tells it: one line for each thing, and what can be said to have happened
 * instead as its ways. Most of those are written by the past's own operations; what another overwrite does as well is
 * written by that one, where it is known.
 */
final class PastFacts implements FactPart {
    private static final String LINE = "past/", PAST = "past", PAST_LIFE = "past_life", ERASE = "erase";
    private static final Target SELF = new Target(TargetKind.SELF, -1);

    private final boolean whole;

    /** {@code whole}: all of it with its times, for a list of its own; otherwise the few things that are told among everything else. */
    PastFacts(boolean whole) {
        this.whole = whole;
    }

    /** The id of the fact that tells this. */
    static String id(ToldPast.Line told) {
        return LINE + told.id();
    }

    /** Whether the fact of this id is one of a past. */
    static boolean tells(String fact) {
        return fact.startsWith(LINE);
    }

    @Override
    public void tell(PageFacts.Look look) {
        ToldPast past = look.session().past(look.target().kind(), look.target().row(), whole);
        List<ToldPast.Line> lines = past == null ? List.of() : whole ? past.lines() : past.foremost();
        lines.forEach(line -> tell(look, line));
        if (!whole) {
            // his records on the rest of it stand beside what they are about, in the list of all of it
            look.each(PAST, entry -> {});
            look.each(PAST_LIFE, entry -> {});
        }
    }

    private void tell(PageFacts.Look look, ToldPast.Line told) {
        // what was asked for the list of all of it is told here until the own answer comes
        ToldPast.Words words = whole ? told.dated() : told.brief();
        LinePlace place = new LinePlace(LineClass.PAST, id(told), words.now());
        PageFacts.Telling it = look.fact(id(told), words.now()).untold(place).was(words.before());
        if (told.line().state() == State.REWRITTEN) {
            it.rewritten();
        }
        if (told.record() != PastPayloads.NO_RECORD) {
            if (on(look, told) == look.target()) {
                it.records(entry -> entry.record().recordIndex() == told.record(), entry -> words.now());
            }
            else {
                it.ownRecord(told.record());
            }
        }
        told.choices().forEach(choice -> way(look, it, place, told, choice));
        it.tell();
    }

    /** In whose past it stands, and whom its rewrites are written on. */
    private static Target on(PageFacts.Look look, ToldPast.Line told) {
        return told.yours() && look.target().kind() != TargetKind.SELF ? SELF : look.target();
    }

    private void way(PageFacts.Look look, PageFacts.Telling it, LinePlace place, ToldPast.Line told, ToldPast.Choice choice) {
        PageSession session = look.session();
        ResourceLocation through = choice.choice().through().orElse(null);
        if (through == null) {
            Target on = on(look, told);
            String path = choice.choice().option().write() == Write.PAST_LIFE ? PAST_LIFE : PAST;
            OpDef op = on == look.target() ? look.listed(path) : look.any(path);
            if (op != null) {
                it.elsewhere(place, choice.id(),
                        () -> new PastDraft(session, look.realm(), op, look.target(), whole, on, told, choice));
            }
        }
        else if (choice.kind() != TargetKind.NONE) {
            OpDef op = look.any(through.getPath());
            // a row that the server has named may reach the page a moment later
            if (op != null && PageOps.exists(session.page(), choice.kind(), choice.row())) {
                it.elsewhere(place, choice.id(), () -> {
                    var draft = new CellFacts.On(look, op, new Target(choice.kind(), choice.row()), choice.says());
                    if (op.magnitude() != null) {
                        draft.draft.amount(op.magnitude().min());
                    }
                    return draft;
                });
            }
        }
        else if (through.getPath().equals(ERASE)) {
            it.way(place, ERASE, choice.id(), op -> new LineDraft.Plain(look.ops(), look.draft(op), choice.says()));
        }
        // that somebody became what they are takes an editor of its own, which the page has
    }
}
