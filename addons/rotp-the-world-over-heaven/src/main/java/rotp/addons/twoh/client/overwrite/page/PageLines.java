package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.CrosshairKind;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwFeedback;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.CrosshairRow;
import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.RestorableRow;
import rotp.addons.twoh.client.overwrite.OwModel.Result;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.WriteReceipts.Receipt;
import rotp.addons.twoh.client.overwrite.line.LineAnswer;
import rotp.addons.twoh.client.overwrite.line.LineChange;
import rotp.addons.twoh.client.overwrite.line.LineControl;
import rotp.addons.twoh.client.overwrite.line.LineEntry;
import rotp.addons.twoh.client.overwrite.line.LineGate;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.line.LineRun;
import rotp.addons.twoh.client.overwrite.line.LineTarget;
import rotp.addons.twoh.client.overwrite.line.LineWay;
import rotp.addons.twoh.client.overwrite.line.TruthLine;
import rotp.addons.twoh.client.overwrite.line.TruthLines;
import rotp.addons.twoh.client.overwrite.page.LineDraft.Step;
import rotp.addons.twoh.client.overwrite.page.PageFacts.Fact;
import rotp.addons.twoh.client.overwrite.page.PageFacts.Way;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The target of an open page session as {@link TruthLines}, for the words beside it and for the page's list of a past. What
 * there is to tell is up to {@link PageFacts}, what a fact can become and for how much to its {@link LineDraft}s; here is
 * what goes on in time: the session, the drafts he has open, the presses on their way and what came of them.
 */
public final class PageLines implements TruthLines {
    /**
     * How long a write that is done waits for the facts it made, in ticks of this source: the server sends an open page
     * again every ten.
     */
    private static final int FACTS_TICKS = 15;
    /** How long a fact that is gone by his write still has the last word, in ticks of this source. */
    private static final int LAST_WORD_TICKS = 60;

    /** A press on a line, on its way. */
    private static final class Press {
        final String way;
        final Target target;
        /** Where its line stands among the others. */
        final int place;
        final int op;
        final boolean undo;
        /** What the line said as he pressed. */
        final Component before;
        /** When it was sent, in ticks of this source; below 0 while it waits for its price. */
        long sentAt = -1;
        /** Null until it is done; then with the page as it was known at that moment, which may still tell what was before. */
        @Nullable
        Result done;
        @Nullable
        Page known;
        long doneAt;

        Press(String way, Target target, int place, LineDraft draft, TruthLine from) {
            this.way = way;
            this.target = target;
            this.place = place;
            before = from.says();
            op = draft.op();
            undo = draft.undo();
        }

        boolean sent() {
            return sentAt >= 0;
        }
    }

    /** What came of the last press on a line, when that was told, and the press. */
    private record Told(LineAnswer answer, Press press, long at) {}

    /** The session this client has open, as long as it is the one these lines are about. */
    private static final class Opened extends ClientSession {
        private Page page;

        Opened(Page page) {
            this.page = page;
        }

        @Override
        public Page page() {
            return page;
        }

        /** Keeps it alive and takes in what the server has sent, and says whether it goes on; once each client tick. */
        boolean goesOn() {
            Turn turn = turn(page);
            if (turn == Turn.OVER || turn == Turn.ANOTHER) {
                return false;
            }
            page = OwState.page();
            return true;
        }

        /** The side of a block that he looks at; its top while he looks elsewhere. */
        static Direction side(BlockPos pos) {
            return Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)
                    ? hit.getDirection() : Direction.UP;
        }
    }

    private final PageSession session;
    /** The same when it is this source that keeps it; null when someone else does. */
    @Nullable
    private final Opened opened;
    private final OpList ops;
    private final PageAnswers answers;
    private final PageFacts facts;
    private final LineGate gate = new LineGate();
    private Target target;
    /** What the target lies in, once he has gone on to a thing in a cell; null otherwise. */
    @Nullable
    private Target holder;
    /** The line of the holder that led there. */
    private String door = "";
    @Nullable
    private LineTarget place;
    private SessionNonce nonce;
    /** This source's own clock: the world's may be standing still. */
    private long ticks;
    /** The session is not these lines' any more: they stay as they were. */
    private boolean over;
    private List<TruthLine> lines = List.of();
    /** The server refuses most of what can be written because he is too far away. */
    private boolean far;
    /** What he has set up, by its line and its way, and the way each line stands on. */
    private final Map<String, Map<String, LineDraft>> drafts = new HashMap<>();
    private final Map<String, String> chosen = new HashMap<>();
    /** The presses by their lines, the oldest first. */
    private final Map<String, Press> pressed = new LinkedHashMap<>();
    private final Map<String, Told> told = new HashMap<>();
    private int serial;

    /** On the target that the page was opened on; it keeps the session alive, and {@link #close} ends it. */
    public PageLines(Page page) {
        this(new Opened(page), page.openKind(), page.openRow(), null);
    }

    /** On a target of a session that is kept by whoever gives it. */
    public PageLines(PageSession session, TargetKind kind, int row) {
        this(session, kind, row, null);
    }

    /** The same with what one part of the facts has to tell; {@code only}: null for all of them. */
    PageLines(PageSession session, TargetKind kind, int row, @Nullable FactPart only) {
        this.session = session;
        opened = session instanceof Opened own ? own : null;
        ops = new OpList(session);
        answers = new PageAnswers(session);
        facts = new PageFacts(session, ops, answers, only);
        target = new Target(kind, row);
        nonce = session.page().nonce();
        place = place();
        look();
    }

    // ---------------------------------------------------------------------------------------------- the target
    /** Whether they are about this target of the session now. */
    boolean isOn(TargetKind kind, int row) {
        return target.equals(new Target(kind, row));
    }

    @Override
    public LineTarget target() {
        return place;
    }

    /** What stands in the world: the target, or what it lies in. */
    private Target outside() {
        return holder != null ? holder : target;
    }

    private LineTarget place() {
        Page page = session.page();
        Target at = outside();
        CrosshairRow cross = at.kind() == TargetKind.CROSSHAIR ? page.crosshair() : null;
        BlockPos pos = at.kind() == TargetKind.DEAD ? page.restorableRow(at.row()).map(RestorableRow::position)
                .orElse(null) : cross != null && cross.kind() != CrosshairKind.ENTITY ? cross.pos() : null;
        if (pos != null) {
            // on the side he touched it, as long as it is the same block
            Direction side = place instanceof LineTarget.Blocks was && was.pos().equals(pos) ? was.face()
                    : opened != null ? Opened.side(pos) : Direction.UP;
            return new LineTarget.Blocks(pos, side, List.of(pos));
        }
        if (cross != null) {
            return new LineTarget.Being(cross.entityId(), null);
        }
        return switch (at.kind()) {
            case SELF -> new LineTarget.Oneself();
            case MARK -> page.mark(at.row()).<LineTarget>map(mark -> new LineTarget.Being(mark.entityId(), null))
                    .orElseGet(LineTarget.Place::new);
            default -> new LineTarget.Place();
        };
    }

    @Override
    public Presence presence() {
        Page page = session.page();
        Target at = outside();
        MarkRow mark = at.kind() == TargetKind.MARK ? page.mark(at.row()).orElse(null) : null;
        if (!PageOps.exists(page, target.kind(), target.row()) || !PageOps.exists(page, at.kind(), at.row())
                || mark != null && mark.erased()) {
            return Presence.GONE;
        }
        if (over || mark != null && (mark.isTrace() || session.body(at.kind(), at.row()) == null)) {
            return Presence.LEFT;
        }
        return far || at.kind() == TargetKind.CROSSHAIR && !page.crosshair().inReach() ? Presence.FAR : Presence.HERE;
    }

    @Override
    @Nullable
    public Component presenceWords() {
        return switch (presence()) {
            case HERE -> null;
            case FAR -> StateCode.OUT_OF_REACH.label();
            case LEFT, GONE -> gone();
        };
    }

    private Component gone() {
        return PageOps.gone(target.kind());
    }

    /** They are there from the first moment on: what the server has yet to say comes in after them. */
    @Override
    public boolean settled() {
        return true;
    }

    // ---------------------------------------------------------------------------------------------- the lines
    @Override
    public List<TruthLine> lines() {
        return lines;
    }

    /** Takes the facts in as they are now. What the server has not answered yet counts as open until it has. */
    private void look() {
        if (over) {
            return;
        }
        LineTarget stands = place();
        if (!stands.equals(place)) {
            place = stands;
        }
        PageOps.MostSaid said = new PageOps.MostSaid();
        List<TruthLine> now = new ArrayList<>();
        for (Fact fact : facts.of(target)) {
            TruthLine line = line(fact, said);
            // what is not told is here only as long as something can be made of it, or was
            if (line.isTold() || !line.ways().isEmpty() || line.answer() != null) {
                now.add(line);
            }
        }
        far = said.get() == StateCode.OUT_OF_REACH;
        List<String> ids = now.stream().map(TruthLine::id).toList();
        drafts.keySet().retainAll(ids);
        chosen.keySet().retainAll(ids);
        for (Iterator<Map.Entry<String, Told>> it = told.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Told> last = it.next();
            Told word = last.getValue();
            if (ids.contains(last.getKey())) {
                continue;
            }
            if (word.answer().done() && ticks - word.at() < LAST_WORD_TICKS) {
                now.add(Math.min(word.press().place, now.size()), TruthLine.of(last.getKey(), PageFacts.NOTHING, List.of())
                        .withRun(LineRun.IDLE, word.answer()));
            }
            else {
                it.remove();
            }
        }
        if (!now.equals(lines)) {
            lines = List.copyOf(now);
        }
    }

    /** {@code said} takes in what the server says of its ways. */
    private TruthLine line(Fact fact, PageOps.MostSaid said) {
        String id = fact.id();
        Map<String, LineDraft> kept = drafts.computeIfAbsent(id, any -> new HashMap<>());
        List<LineWay> ways = new ArrayList<>();
        for (Way way : fact.ways()) {
            boolean on = way.id().equals(chosen.get(id));
            StateCode state = way.op() == null ? null : ops.row(way.op(), target.kind(), target.row()).state();
            if (state != null) {
                said.add(state);
                // he only has to come nearer; and the one he stands on stays: its offer tells him why
                if (!PageOps.offered(state) && state != StateCode.OUT_OF_REACH && !on) {
                    continue;
                }
            }
            LineDraft draft = way.keeps() ? kept.computeIfAbsent(way.id(), any -> way.draft().get()) : way.draft().get();
            kept.put(way.id(), draft);
            if (on) {
                draft.refresh();
            }
            ways.add(draft.way(way.id(), way.place()));
        }
        kept.keySet().retainAll(ways.stream().map(LineWay::id).toList());
        if (!kept.containsKey(chosen.getOrDefault(id, ""))) {
            chosen.remove(id);
        }
        Press press = pressed.get(id);
        LineRun run = press == null ? LineRun.IDLE : !press.sent() ? LineRun.WAITING
                : press.undo ? LineRun.UNDOING : LineRun.WRITING;
        return new TruthLine(id, fact.says(), fact.usual(), fact.before(), ways, chosen.getOrDefault(id, ""), run,
                told.containsKey(id) ? told.get(id).answer() : null);
    }

    @Nullable
    private LineDraft draft(String line, String way) {
        return drafts.getOrDefault(line, Map.of()).get(way);
    }

    // ---------------------------------------------------------------------------------------------- what he sets
    @Override
    public LineOffer offer(String line, String way) {
        LineDraft draft = draft(line, way);
        return over ? LineOffer.refused(gone()) : draft != null ? draft.offer()
                : way.isEmpty() && line(line) != null ? LineDraft.UNCHOSEN : LineOffer.refused(null);
    }

    /** Why a press on this way has to wait now, while he speaks another write; null when it need not. */
    @Nullable
    Component busy(String line, String way) {
        LineDraft draft = draft(line, way);
        return draft == null ? null : draft.busy();
    }

    @Override
    public List<LineEntry> entries(String line, String way, String control, String search) {
        LineDraft draft = draft(line, way);
        return draft == null ? List.of() : draft.entries(control, search);
    }

    @Override
    public boolean choose(String line, String way) {
        TruthLine at = line(line);
        LineDraft draft = draft(line, way);
        if (over || at == null || at.run().sent() || at.chosen().equals(way) || draft == null && !way.isEmpty()) {
            return false;
        }
        if (gate.withdraw(line)) {
            pressed.remove(line);
        }
        if (draft == null) {
            drafts.remove(line);
            chosen.remove(line);
        }
        else {
            draft.begin();
            chosen.put(line, way);
        }
        touched(line);
        return true;
    }

    @Override
    public boolean change(String line, String way, String control, LineChange change) {
        TruthLine at = line(line);
        LineDraft draft = draft(line, way);
        if (over || at == null || draft == null || at.run().busy()) {
            return false;
        }
        if (at.way(way).control(control) instanceof LineControl.Switch all && all.shared()) {
            // what waits for its price was pressed with the one he saw
            if (pressed.values().stream().allMatch(Press::sent) && draft.change(control, change) == Step.MOVED) {
                look();
                return true;
            }
            return false;
        }
        boolean there = at.chosen().equals(way);
        if (!there) {
            draft.begin();
        }
        Step step = draft.change(control, change);
        if (step == Step.NONE || step == Step.SAME && there) {
            return false;
        }
        if (draft.leads() != null) {
            door = line;
            go(draft.leads(), target);
            return true;
        }
        chosen.put(line, way);
        touched(line);
        return true;
    }

    /** He goes on to a thing in the target, {@code in} what it lies in, or back to that with null. */
    private void go(Target next, @Nullable Target in) {
        // what is on its way there is not told here any more
        pressed.keySet().forEach(gate::answered);
        pressed.clear();
        told.clear();
        holder = in;
        turn(next);
        look();
    }

    @Override
    @Nullable
    public String door() {
        return holder == null ? null : door;
    }

    @Override
    public boolean stepOut() {
        if (over || holder == null) {
            return false;
        }
        go(holder, null);
        return true;
    }

    /** What was told of the line is about something else than what it offers now. */
    private void touched(String line) {
        told.remove(line);
        look();
    }

    // ---------------------------------------------------------------------------------------------- the presses
    @Override
    public LinePress write(String line, String way) {
        TruthLine at = line(line);
        LineDraft draft = draft(line, way);
        LineWay to = at == null ? null : at.way(way);
        if (over || draft == null || to == null) {
            return LinePress.refused(over ? gone() : null);
        }
        if (at.run().busy()) {
            return LinePress.BUSY;
        }
        if (draft.busy() != null) {
            return LinePress.refused(draft.busy());
        }
        if (!draft.takes()) {
            return LinePress.BUSY;
        }
        LineOffer offer = draft.offer();
        LinePress taken = gate.press(line, to, offer, ticks);
        if (taken.taken()) {
            Press press = new Press(way, draft.on() != null ? draft.on() : target, lines.indexOf(at), draft, at);
            pressed.put(line, press);
            chosen.put(line, way);
            if (taken.kind() == LinePress.Kind.SENT && !send(press, draft)) {
                free(line);
                taken = LinePress.refused(offer.reason());
            }
            touched(line);
        }
        return taken;
    }

    private boolean send(Press press, LineDraft draft) {
        if (!draft.write()) {
            return false;
        }
        press.sentAt = ticks;
        return true;
    }

    private Press free(String line) {
        gate.answered(line);
        return pressed.remove(line);
    }

    /** Frees the line and says on it what came of its press; {@code words}: null for a write that needs none. */
    private void tell(String line, boolean done, @Nullable Component words) {
        Press press = free(line);
        told.put(line, new Told(new LineAnswer(++serial, done, press.undo, words, press.before), press, ticks));
    }

    private void refuse(String line, @Nullable Component why) {
        tell(line, false, why != null ? why : Component.translatable("overwrite.rotp_twoh.result.not_applied"));
    }

    /** For a press that was lost on its way. */
    private void askAgain(String line) {
        refuse(line, Component.translatable(ResultCode.TRY_AGAIN.key()));
    }

    /**
     * Whether this answer is to a press on one of the lines, which say themselves what came of it. To be asked before
     * {@link OwState} takes the answer in. An undo that waits for its place has mostly taken the target away by then, and the
     * line with it: that is said elsewhere.
     */
    public boolean awaits(WriteReceipts.Line answer) {
        int op = answer.result().opIndex();
        return !over && answer.result().code() != ResultCode.OCCUPIED
                && pressed.values().stream().anyMatch(press -> press.sent() && press.done == null
                && press.target.equals(new Target(answer.kind(), answer.row())) && (op < 0 || op == press.op));
    }

    // ---------------------------------------------------------------------------------------------- the session
    @Override
    public void tick() {
        over |= opened != null && !over && !opened.goesOn();
        if (over) {
            return;
        }
        ticks++;
        goOn();
        sendWaiting();
        hear();
        follow();
        if (answers.backInReach(outside().kind(), outside().row())) {
            told.values().removeIf(word -> StateCode.OUT_OF_REACH.label().equals(word.answer().words()));
        }
        look();
        if (tellDone()) {
            look();
        }
    }

    /** In a renewed session it goes on with what the target became, or with none when that is gone. */
    private void goOn() {
        Page page = session.page();
        if (OwModel.sameSession(nonce, page.nonce())) {
            return;
        }
        nonce = page.nonce();
        Target became = answers.changed(page, target);
        Target next = became != null ? became : PageOps.renewed(page, target, null);
        if (became != null || !next.equals(target) || PageOps.replaced(page, target)) {
            turn(next);
        }
    }

    /**
     * Goes on with what lies in his cell now. When nothing does any more, or he cannot look there now, he is back at what
     * it lay in, which has the way back of his own write; why a press on it did nothing is told on the line that led there.
     */
    private void follow() {
        Target now = PageOps.now(target);
        if (holder != null && !CellFacts.filled(holder, now.row())) {
            List<Press> open = pressed.values().stream().filter(press -> press.sent() && press.done == null).toList();
            List<Told> refused = told.values().stream().filter(word -> !word.answer().done()).toList();
            go(holder, null);
            open.forEach(press -> pressed.put(door, press));
            refused.forEach(word -> told.put(door, word));
        }
        else if (now != target) {
            turn(now);
        }
    }

    private void turn(Target next) {
        target = next;
        place = place();
        facts.forget();
        drafts.clear();
        chosen.clear();
    }

    /** The presses that wait go out as soon as their price is known, or are given up for the reason that came instead. */
    private void sendWaiting() {
        Map<String, LineGate.Waiting> held = gate.waiting(ticks).stream()
                .collect(Collectors.toMap(LineGate.Waiting::line, waiting -> waiting));
        for (Map.Entry<String, Press> each : List.copyOf(pressed.entrySet())) {
            String line = each.getKey();
            Press press = each.getValue();
            if (press.sent()) {
                continue;
            }
            if (!held.containsKey(line)) {
                askAgain(line);
                continue;
            }
            LineDraft draft = draft(line, press.way);
            LineOffer offer = draft != null ? draft.offer() : LineOffer.refused(null);
            LinePress.Kind now = gate.settle(held.get(line), offer, ticks).kind();
            if (now == LinePress.Kind.REFUSED || now == LinePress.Kind.SENT && !send(press, draft)) {
                refuse(line, offer.reason());
            }
        }
    }

    /** What the server says of the presses it got: an answer is to the oldest press that it can be to. */
    private void hear() {
        for (Receipt receipt : answers.arrived()) {
            for (Map.Entry<String, Press> each : pressed.entrySet()) {
                Press press = each.getValue();
                WriteReceipts.Line answer = !press.sent() || press.done != null ? null
                        : WriteReceipts.lineFor(receipt, press.target.kind(), press.target.row(), press.op);
                if (answer != null) {
                    hear(each.getKey(), press, answer.result());
                    break;
                }
            }
        }
        if (session.speaking() != null) {
            // what he speaks is answered at its end, which a slow server reaches later
            return;
        }
        for (Map.Entry<String, Press> each : List.copyOf(pressed.entrySet())) {
            Press press = each.getValue();
            if (press.sent() && press.done == null && ticks - press.sentAt >= OwRequests.ANSWER_TICKS) {
                askAgain(each.getKey());
            }
        }
    }

    private void hear(String line, Press press, Result result) {
        if (result.succeeded()) {
            press.done = result;
            press.known = session.page();
            press.doneAt = ticks;
        }
        else {
            switch (result.code()) {
                // he stopped it, it goes on before his eyes, or it is not said here
                case CANCELLED, RUNNING, OCCUPIED -> free(line);
                default -> refuse(line, OwFeedback.why(result));
            }
        }
    }

    /** Tells of the writes that are done, each once the facts it made are in, and says whether there was one. */
    private boolean tellDone() {
        List<String> done = pressed.entrySet().stream().filter(each -> each.getValue().done != null
                && hasFacts(each.getKey(), each.getValue())).map(Map.Entry::getKey).toList();
        for (String line : done) {
            tell(line, true, OwFeedback.line(List.of(pressed.get(line).done)));
            chosen.remove(line);
            drafts.remove(line);
        }
        return !done.isEmpty();
    }

    /** What the past says comes by itself, and may come later than the page. */
    private boolean hasFacts(String line, Press press) {
        TruthLine now = line(line);
        boolean isTold = session.page() != press.known && !PastFacts.tells(line);
        return ticks - press.doneAt >= FACTS_TICKS || isTold || now == null || !now.says().equals(press.before);
    }

    /** Ends the session, unless someone else keeps it. */
    @Override
    public void close() {
        if (!over && opened != null) {
            OwRequests.pageClose(nonce);
        }
        over = true;
    }
}
