package rotp.addons.twoh.client.overwrite;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.position.PositionInput;

import net.minecraft.resources.ResourceLocation;

/**
 * The client requests of Reality Overwrite (server brief 11.2, and the batch and favourite requests of 17.4), each built
 * only from row indices, flags and bounded numbers. The payload side installs the sender; until it does, requests are
 * dropped and logged once.
 * <p>
 * At most ten requests a second leave this client (the server drops the rest); the controls call these on release,
 * never while dragging. A batch is one request for 1 to 32 mark rows; a longer selection goes as several.
 */
public final class OwRequests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int PER_SECOND = 10;
    /** The server takes at most this many mark rows in one request (server brief 19.4). */
    public static final int MAX_BATCH_ROWS = 32;
    /** How long the button of a write stays shut for its answer (game ticks): a request over the limit gets none. */
    public static final int ANSWER_TICKS = 60;
    /** The same for the button of one write on one target, which stays under his finger. */
    public static final int PRESS_TICKS = 20;
    /** The second click of a double click comes within this time (game ticks), often after the answer to the first. */
    public static final int DOUBLE_CLICK_TICKS = 10;

    /**
     * What actually sends; the adapter for the server's payloads implements it. {@code shownSouls} is the price the page
     * showed as he pressed (-1: none): when the write costs more by then, the server writes nothing and answers with the
     * new price. {@code permanent}: written in his own Dark Dimension it lasts, at the full price ({@link RealmAnswer}).
     */
    public interface Sender {
        default void external(Arm request) {}

        void arm(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape, int option,
                boolean permanent, int recordIndex, int presetSlot);

        default void arm(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape,
                int option, boolean permanent, int recordIndex, int presetSlot, int holdSeconds, long shownSouls) {
            if (holdSeconds != 0) throw new IllegalStateException("Sender cannot arm a timed process");
            arm(nonce, target, row, opIndex, magnitude, shape, option, permanent, recordIndex, presetSlot);
        }

        /** The same write for every listed mark row, each at the price shown for it ({@code shownSouls} by row). */
        void armRows(SessionNonce nonce, List<Integer> rows, int opIndex, double magnitude, int option,
                boolean permanent, int holdSeconds, Map<Integer, Long> shownSouls);

        void forget(SessionNonce nonce, TargetKind target, int row);

        void forgetRows(SessionNonce nonce, List<Integer> rows);

        void favourite(SessionNonce nonce, int row, boolean favourite);

        void presetPick(int slot);

        void endProcess(long id);

        void pageClose(SessionNonce nonce);

        void prefs(boolean autoOvertime, boolean autoRealmOvertime);

        default void setHold(SessionNonce nonce, HoldKey key, int holdSeconds) {
            throw new IllegalStateException("Sender cannot set hold preferences");
        }

        /**
         * A position operation with its destination (audit C9): the crosshair, coordinates, a return slot, a throw, or
         * the server's default (null), and for a swap the second marked row (-1: none); with a preset slot (and no
         * target) it is pinned to the quick wheel instead.
         */
        void armPosition(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int option,
                @Nullable PositionInput position, int secondRow, int presetSlot, long shownSouls);

        /**
         * An operation pinned to a wheel slot with all he chose for it: its shape by its place in the catalogue's list
         * (0: the one target), a process its seconds. {@code target} says whom it acts on when the wheel casts: himself
         * (SELF), what a hand holds then (HELD, {@code row} 0 the main hand, 1 the other), else (NONE) what the
         * operation itself aims at, for most of them the crosshair's target.
         */
        void pin(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape, int option,
                boolean permanent, int slot, int holdSeconds);

        /** A position operation pinned to a wheel slot with its destination, acting on him when {@code onSelf}. */
        void pinPosition(SessionNonce nonce, int opIndex, double magnitude, int option, @Nullable PositionInput position,
                int slot, boolean onSelf);

        /**
         * A form change with its result: kind, raw registry id and, for an item, the count (canon brief 8); a block
         * result's shape by its place in the catalogue's list (0: single); what he asks of it beside that.
         */
        void armForm(SessionNonce nonce, TargetKind target, int row, int opIndex, int shape, OwCodes.FormKind kind,
                int registryIndex, int count, FormAnswers answers, boolean permanent, long shownSouls);

        /**
         * The effect editor's changes on a held stack (canon brief 9), written together or not at all;
         * {@code shownTotal} is the price he sees, and at another one the server writes nothing (-1: none was shown).
         */
        void armItemEdit(SessionNonce nonce, TargetKind target, int row, int opIndex, ItemEdit edit, boolean permanent,
                long shownTotal);

        /**
         * A world rule with target WORLD (frontend brief 5.5; server brief 10.1): the rule's index, its option, scope,
         * radius and form; written now, or pinned to a quick-wheel slot (-1: none).
         */
        void armWorld(SessionNonce nonce, WorldModel.Order order, int presetSlot, long shownSouls);

        /** Ends one of the user's held world rules, by its zone's id; the server checks that it is his. */
        void endZone(SessionNonce nonce, long zoneId);

        /** His Heaven size (ADDENDUM-60): {@link RealmSize#MAX} or a radius; no page session. */
        void realmSize(int setting);

        /**
         * A race request (ADDENDUM-57) for the page's target row: VIEW asks for its details, PREVIEW for a quote of
         * {@code edit}, ARM writes it, DISCARD drops one of the reader's own kept-aside trainings ({@code archive}).
         */
        void race(SessionNonce nonce, TargetKind target, int row, RaceModel.Action action,
                @Nullable RaceModel.Edit edit, @Nullable ResourceLocation archive, long shownSouls);

        /** Whether his fists leave marks (the fourth preference; it was the mark_toggle skill). */
        default void marks(boolean enabled) {}

        /** Restores one of his own written states at once and for free, by its authored-state id. */
        default void restoreOwn(long id) {}
    }

    /**
     * What the effect editor sends: the mode (HELD, EATEN), the effects, their time ({@code permanent}: they never run out),
     * and the stack's traits.
     */
    public record ItemEdit(String mode, List<OwItems.Effect> effects, int ticks, boolean permanent, boolean removeGrant,
            int extraDurability, boolean unbreakable, boolean neverConsumed) {
        public ItemEdit {
            effects = List.copyOf(effects);
        }
    }

    /**
     * The server's own window: ten requests per twenty of its game ticks, quotes and the time-flow edits included
     * (TwohOverwriteSession.acceptRequest); with the client's game clock installed a slot frees only when both a second
     * and twenty ticks have passed, so a lagging server does not drop requests.
     */
    private static final int WINDOW_TICKS = 20;
    /** A quote takes a slot only while this many stay free for the page's own requests. */
    static final int QUOTE_RESERVE = 3;

    /** One press on a page's button; a long batch is one press and several requests. */
    private static final class Press {
        final SessionNonce page;
        boolean begun;

        Press(SessionNonce page) {
            this.page = page;
        }
    }

    /** A request waiting for room in the window; {@code write} is the press it writes for, null for any other request. */
    private record Waiting(@Nullable Press write, Runnable request) {}

    private static Sender sender;
    private static boolean warned;
    private static final Deque<Waiting> QUEUE = new ArrayDeque<>();
    private static final long[] SENT = new long[PER_SECOND];
    private static final long[] SENT_TICK = new long[PER_SECOND];
    private static int sentHead;
    @Nullable
    private static java.util.function.LongSupplier clock;
    private static java.util.function.LongSupplier wallClock = System::currentTimeMillis;

    static {
        java.util.Arrays.fill(SENT, Long.MIN_VALUE / 4);
        java.util.Arrays.fill(SENT_TICK, Long.MIN_VALUE / 4);
    }

    private OwRequests() {}

    public static void install(Sender installed) {
        sender = installed;
    }

    /** The client's game time, for the server's tick window and the quotes' ages. */
    public static void installClock(java.util.function.LongSupplier gameTime) {
        clock = gameTime;
    }

    /**
     * The clock of the window's seconds, null for the system's. Every stamp in the window and every question asked of
     * it reads this one: the page's keep-alive once brought the game's monotonic milliseconds to a window stamped
     * with the wall clock's, found every slot taken for good and never went (US-D25).
     */
    static void installWallClock(@Nullable java.util.function.LongSupplier millis) {
        wallClock = millis != null ? millis : System::currentTimeMillis;
    }

    private static long tick() {
        return clock != null ? clock.getAsLong() : 0L;
    }

    private static boolean slotFree(int slot, long nowMillis, long tick) {
        return nowMillis - SENT[slot] >= 1000L && (clock == null || tick - SENT_TICK[slot] >= WINDOW_TICKS);
    }

    private static void takeSlot(long nowMillis, long tick) {
        SENT[sentHead] = nowMillis;
        SENT_TICK[sentHead] = tick;
        sentHead = (sentHead + 1) % PER_SECOND;
    }

    /**
     * Whether a quote may go now: nothing of the page's own waits, and more than {@link #QUOTE_RESERVE} slots of the
     * window are free; the slot is taken when it may.
     */
    static boolean takeQuoteSlot() {
        long nowMillis = wallClock.getAsLong();
        long tick = tick();
        if (!QUEUE.isEmpty() || !slotFree(sentHead, nowMillis, tick)) {
            return false;
        }
        int free = 0;
        for (int i = 0; i < PER_SECOND; i++) {
            if (slotFree(i, nowMillis, tick)) {
                free++;
            }
        }
        if (free <= QUOTE_RESERVE) {
            return false;
        }
        takeSlot(nowMillis, tick);
        return true;
    }

    public static boolean ready() {
        return sender != null;
    }

    /**
     * Whether the button of one write takes a press again: not before its answer, for {@link #PRESS_TICKS} at most, nor
     * within a double click. Both times are client game ticks.
     */
    public static boolean takesAgain(long pressedAt, boolean answered, long now) {
        long since = now - pressedAt;
        return since < 0 || since >= (answered ? DOUBLE_CLICK_TICKS : PRESS_TICKS);
    }

    /** {@link #ANSWER_TICKS} for a press that takes so many requests, of which only {@link #PER_SECOND} leave in a second. */
    public static int answerTicks(int requests) {
        return ANSWER_TICKS + requests / PER_SECOND * WINDOW_TICKS;
    }

    private static void send(Runnable request) {
        send(null, request);
    }

    private static void write(SessionNonce page, Runnable request) {
        send(new Press(page), request);
    }

    private static void send(@Nullable Press write, Runnable request) {
        if (sender == null) {
            if (!warned) {
                warned = true;
                LOGGER.warn("Reality Overwrite request dropped: this client has no payload sender for the server yet");
            }
            return;
        }
        QUEUE.add(new Waiting(write, request));
        drain();
    }

    /** Sends what the limit allows now, then a quote if there is room; the client tick calls this again for the rest. */
    public static void drain() {
        long nowMillis = wallClock.getAsLong();
        long tick = tick();
        while (!QUEUE.isEmpty() && slotFree(sentHead, nowMillis, tick)) {
            takeSlot(nowMillis, tick);
            Waiting next = QUEUE.poll();
            if (next.write() != null) {
                next.write().begun = true;
            }
            try {
                next.request().run();
            } catch (IllegalArgumentException | IllegalStateException e) {
                // the wire's records check their own fields: a request they refuse is dropped, never a crash
                LOGGER.warn("Reality Overwrite request dropped: {}", e.getMessage());
            }
        }
        if (clock != null) {
            OwQuotes.pump(tick);
        }
    }

    /**
     * Leaving a server: its queue and its request window go. The next server's clock may start far below the last one,
     * and a window kept from it would hold every request until that clock caught up (US2-D06).
     */
    public static void reset() {
        QUEUE.clear();
        java.util.Arrays.fill(SENT, Long.MIN_VALUE / 4);
        java.util.Arrays.fill(SENT_TICK, Long.MIN_VALUE / 4);
        sentHead = 0;
        OwQuotes.reset();
    }

    /** Send exactly the quoted selection. An unanswered or refused row cannot authorize a write. */
    public static boolean inscribeExternal(SessionNonce nonce, OwPricing.Query query) {
        var key = OwQuotes.Key.of(query);
        if (!ready() || key.external() == null) return false;
        var answer = OwQuotes.answer(nonce, key, tick());
        if (answer == null || !answer.priced() || answer.quoteId() == null) return false;
        var selected = key.externalSelection();
        var arm = new Arm(nonce, selected.target(), selected.operation().withQuoteId(answer.quoteId()), -1);
        OwQuotes.submitted(key);
        write(nonce, () -> {
            if (OwQuotes.current(nonce) && OwQuotes.quotable(key)) sender.external(arm);
        });
        return true;
    }

    /** A batch has one set of edits and an independent server quote per row. */
    public static boolean inscribeExternalRows(SessionNonce nonce, List<OwPricing.Query> queries) {
        if (!ready() || queries.isEmpty() || queries.size() > MAX_BATCH_ROWS) return false;
        var keys = queries.stream().map(OwQuotes.Key::of).toList();
        Map<Integer, UUID> ids = new LinkedHashMap<>();
        OverwriteWire.Operation operation = null;
        for (var key : keys) {
            if (key.external() == null || key.target() != TargetKind.MARK
                    || !key.external().source().batch()) return false;
            var selected = key.externalSelection();
            if (operation != null && !operation.equals(selected.operation())) return false;
            operation = selected.operation();
            var answer = OwQuotes.answer(nonce, key, tick());
            if (answer == null || !answer.priced() || answer.quoteId() == null
                    || ids.put(key.row(), answer.quoteId()) != null) return false;
        }
        var arm = new Arm(nonce, OverwriteWire.TargetRef.NONE, operation, -1, List.copyOf(ids.keySet()), null, null, ids);
        keys.forEach(OwQuotes::submitted);
        write(nonce, () -> {
            if (OwQuotes.current(nonce) && keys.stream().allMatch(OwQuotes::quotable)) sender.external(arm);
        });
        return true;
    }

    /** A preset keeps the chosen mode and fields. The server selects and quotes the actual target on use. */
    public static boolean pinExternal(SessionNonce nonce, OwPricing.Query query, int slot) {
        var key = OwQuotes.Key.of(query);
        if (!ready() || !OwQuotes.current(nonce) || key.external() == null || !OwQuotes.quotable(key)
                || slot < 0 || slot >= OverwriteWire.PRESET_SLOTS) return false;
        var operation = key.externalSelection().operation();
        if (OwModel.ExternalPreset.from(key.external(), operation) == null) return false;
        var arm = new Arm(nonce, OverwriteWire.TargetRef.NONE, operation, slot);
        send(() -> {
            if (OwQuotes.current(nonce) && OwQuotes.quotable(key)) sender.external(arm);
        });
        return true;
    }

    /** The rows in requests of at most {@link #MAX_BATCH_ROWS}, in order. */
    public static List<List<Integer>> chunks(List<Integer> rows) {
        List<List<Integer>> out = new java.util.ArrayList<>();
        for (int i = 0; i < rows.size(); i += MAX_BATCH_ROWS) {
            out.add(List.copyOf(rows.subList(i, Math.min(rows.size(), i + MAX_BATCH_ROWS))));
        }
        return out;
    }

    /** A write that takes no option, shape or time: an undo by its record (else -1), a world effect by its row. */
    public static void inscribe(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
            int recordIndex, long shownSouls) {
        inscribe(nonce, target, row, opIndex, magnitude, -1, false, recordIndex, 0, 0, shownSouls);
    }

    /** With a block shape by its place in the catalogue's list (0: single; ignored without shapes). */
    public static void inscribe(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
            int option, boolean permanent, int recordIndex, int shape, int holdSeconds, long shownSouls) {
        int sent = Math.max(0, shape);
        write(nonce, () -> sender.arm(nonce, target, row, opIndex, magnitude, sent, option, permanent, recordIndex, -1,
                holdSeconds, shownSouls));
    }

    /** A position operation with its destination and, for a swap, the second marked row (audit C9). */
    public static void inscribePosition(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
            int option, @Nullable PositionInput position, int secondRow, long shownSouls) {
        write(nonce, () -> sender.armPosition(nonce, target, row, opIndex, magnitude, option, position, secondRow, -1,
                shownSouls));
    }

    /**
     * A position operation pinned to the quick wheel with the destination chosen on the page (a return slot, a throw,
     * coordinates). The server keeps it with the wheel slot (TWOH-LIMITS 12-03); a throw takes his look when the wheel
     * starts charging, not the one sent here. Pinned from his own tab ({@code onSelf}) it acts on him; pinned from a
     * target it acts on whatever is under the crosshair when the wheel casts.
     */
    public static void pinPosition(SessionNonce nonce, int opIndex, double magnitude, int option, int slot,
            @Nullable PositionInput position, boolean onSelf) {
        send(() -> sender.pinPosition(nonce, opIndex, magnitude, option, position, slot, onSelf));
    }

    /**
     * His own choices (audit C8, design 1105/1146/1210): time stop and Heaven run on into overtime by themselves. Both go
     * together, as the server keeps them.
     */
    public static void prefs(boolean autoOvertime, boolean autoRealmOvertime) {
        send(() -> sender.prefs(autoOvertime, autoRealmOvertime));
    }

    public static void setHold(SessionNonce nonce, HoldKey key, int holdSeconds) {
        send(() -> sender.setHold(nonce, key, holdSeconds));
    }

    /**
     * One write for every listed mark row, each at the price shown for it. Returns how many requests that takes, 0
     * without a sender: the server answers each of them by itself.
     */
    public static int inscribeRows(SessionNonce nonce, List<Integer> rows, int opIndex, double magnitude, int option,
            boolean permanent, int holdSeconds, Map<Integer, Long> shownSouls) {
        Press press = new Press(nonce);
        List<List<Integer>> requests = chunks(rows);
        for (List<Integer> chunk : requests) {
            Map<Integer, Long> shown = new LinkedHashMap<>(shownSouls);
            shown.keySet().retainAll(chunk);
            send(press, () -> sender.armRows(nonce, chunk, opIndex, magnitude, option, permanent, holdSeconds, shown));
        }
        return ready() ? requests.size() : 0;
    }

    /**
     * An operation pinned to a wheel slot (coordinator 12-03) from the page's target: pinned from his own tab it acts on
     * him, from the Held tab on what that hand ({@code row} 0 main, 1 other) holds when the wheel casts; pinned from any
     * other target it acts on whatever is under the crosshair then, over the pinned shape.
     */
    public static void pin(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape,
            int option, boolean permanent, int slot, int holdSeconds) {
        boolean his = target == TargetKind.SELF || target == TargetKind.HELD;
        send(() -> sender.pin(nonce, his ? target : TargetKind.NONE, his ? row : -1, opIndex, magnitude, shape, option,
                permanent, slot, holdSeconds));
    }

    public static void unpin(SessionNonce nonce, int slot) {
        send(() -> sender.arm(nonce, TargetKind.NONE, -1, -1, 0, 0, -1, false, -1, slot));
    }

    public static void forget(SessionNonce nonce, TargetKind target, int row) {
        send(() -> sender.forget(nonce, target, row));
    }

    public static void forgetRows(SessionNonce nonce, List<Integer> rows) {
        for (List<Integer> chunk : chunks(rows)) {
            send(() -> sender.forgetRows(nonce, chunk));
        }
    }

    public static void favourite(SessionNonce nonce, int row, boolean favourite) {
        send(() -> sender.favourite(nonce, row, favourite));
    }

    public static void presetPick(int slot) {
        send(() -> sender.presetPick(slot));
    }

    public static void endProcess(long id) {
        send(() -> sender.endProcess(id));
    }

    public static void marks(boolean enabled) {
        send(() -> sender.marks(enabled));
    }

    public static void restoreOwn(long id) {
        send(() -> sender.restoreOwn(id));
    }

    /** Also drops what he pressed for on that page and has not left yet, but for the rest of a batch that has begun. */
    public static void pageClose(SessionNonce nonce) {
        // Sending the close also pumps pending quotes in the same drain.
        if (OwQuotes.current(nonce)) OwQuotes.reset();
        int waiting = QUEUE.size();
        if (QUEUE.removeIf(next -> next.write() != null && !next.write().begun
                && OwModel.sameSession(next.write().page, nonce))) {
            LOGGER.debug("{} writes of the closed page had not left yet and are dropped", waiting - QUEUE.size());
        }
        send(() -> sender.pageClose(nonce));
    }

    public static void inscribeForm(SessionNonce nonce, TargetKind target, int row, int opIndex, int shape,
            OwCodes.FormKind kind, int registryIndex, int count, FormAnswers answers, boolean permanent, long shownSouls) {
        write(nonce, () -> sender.armForm(nonce, target, row, opIndex, Math.max(0, shape), kind, registryIndex,
                Math.max(1, count), answers, permanent, shownSouls));
    }

    public static void inscribeItemEdit(SessionNonce nonce, TargetKind target, int row, int opIndex, ItemEdit edit,
            boolean permanent, long shownTotal) {
        write(nonce, () -> sender.armItemEdit(nonce, target, row, opIndex, edit, permanent, shownTotal));
    }

    public static void inscribeWorld(SessionNonce nonce, WorldModel.Order order, long shownSouls) {
        write(nonce, () -> sender.armWorld(nonce, order, -1, shownSouls));
    }

    public static void pinWorld(SessionNonce nonce, WorldModel.Order order, int slot) {
        send(() -> sender.armWorld(nonce, order, slot, -1));
    }

    public static void endZone(SessionNonce nonce, long zoneId) {
        send(() -> sender.endZone(nonce, zoneId));
    }

    public static void realmSize(int setting) {
        send(() -> sender.realmSize(setting));
    }

    public static void raceView(SessionNonce nonce, TargetKind target, int row) {
        send(() -> sender.race(nonce, target, row, RaceModel.Action.VIEW, null, null, -1));
    }

    public static void racePreview(SessionNonce nonce, TargetKind target, int row, RaceModel.Edit edit) {
        send(() -> sender.race(nonce, target, row, RaceModel.Action.PREVIEW, edit, null, -1));
    }

    public static void raceArm(SessionNonce nonce, TargetKind target, int row, RaceModel.Edit edit, long shownSouls) {
        write(nonce, () -> sender.race(nonce, target, row, RaceModel.Action.ARM, edit, null, shownSouls));
    }

    public static void raceDiscard(SessionNonce nonce, ResourceLocation archive) {
        send(() -> sender.race(nonce, TargetKind.SELF, -1, RaceModel.Action.DISCARD, null, archive, -1));
    }
}
