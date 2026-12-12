package rotp.addons.twoh.client.overwrite;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.position.PositionInput;

import net.minecraft.resources.ResourceLocation;

/**
 * The client requests of Reality Overwrite (server brief 11.2, and the batch and favourite requests of 17.4), each built
 * only from row indices, flags and bounded numbers. The payload side installs the sender; until it does, requests are
 * dropped and logged once.
 * <p>
 * At most ten requests a second leave this client (the server drops the rest); the controls call these on release,
 * never while dragging. "Clear all" queues one clear per assignment and lets the limit pace them. A batch is one
 * request for 1 to 32 mark rows; a longer selection goes as several.
 */
public final class OwRequests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int PER_SECOND = 10;
    /** The server takes at most this many mark rows in one request (server brief 19.4). */
    public static final int MAX_BATCH_ROWS = 32;

    /** What actually sends; the adapter for the server's payloads implements it. */
    public interface Sender {
        void arm(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int shape, int option,
                boolean permanent, int recordIndex, int presetSlot);

        /** The same assignment (or, with {@code opIndex} -1, a clear) for every listed mark row. */
        void armRows(SessionNonce nonce, List<Integer> rows, int opIndex, double magnitude, int option,
                boolean permanent);

        void forget(SessionNonce nonce, TargetKind target, int row);

        void forgetRows(SessionNonce nonce, List<Integer> rows);

        void favourite(SessionNonce nonce, int row, boolean favourite);

        void presetPick(int slot);

        void endProcess(long id);

        void pageClose(SessionNonce nonce);

        void prefs(boolean autoOvertime, boolean autoRealmOvertime, boolean realmPermanent);

        /**
         * A position operation with its destination (audit C9): the crosshair, coordinates, a return slot, a throw, or
         * the server's default (null), and for a swap the second marked row (-1: none); with a preset slot (and no
         * target) it is pinned to the quick wheel instead.
         */
        void armPosition(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude, int option,
                @Nullable PositionInput position, int secondRow, int presetSlot);

        /** An operation pinned to a wheel slot, acting on him when {@code onSelf}, else on the crosshair's target. */
        void pin(SessionNonce nonce, int opIndex, double magnitude, int option, int slot, boolean onSelf);

        /** A position operation pinned to a wheel slot with its destination, acting on him when {@code onSelf}. */
        void pinPosition(SessionNonce nonce, int opIndex, double magnitude, int option, @Nullable PositionInput position,
                int slot, boolean onSelf);

        /**
         * A form change with its result: kind, raw registry id and, for an item, the count (canon brief 8); a block
         * result's shape by its place in the catalogue's list (0: single).
         */
        void armForm(SessionNonce nonce, TargetKind target, int row, int opIndex, int shape, OwCodes.FormKind kind,
                int registryIndex, int count);

        /** The effect editor's entry on a held stack (canon brief 9); never a price. */
        void armItemEdit(SessionNonce nonce, TargetKind target, int row, int opIndex, ItemEdit edit);

        /**
         * A world rule with target WORLD (frontend brief 5.5; server brief 10.1): the rule's index, its option, scope,
         * radius and form; as an assignment, or pinned to a quick-wheel slot (-1: none).
         */
        void armWorld(SessionNonce nonce, WorldModel.Order order, int presetSlot);

        /** Ends one of the user's held world rules, by its zone's id; the server checks that it is his. */
        void endZone(SessionNonce nonce, long zoneId);

        /** His Heaven size (ADDENDUM-60): {@link RealmSize#MAX} or a radius; no page session. */
        void realmSize(int setting);

        /**
         * A race request (ADDENDUM-57) for the page's target row: VIEW asks for its details, PREVIEW for a quote of
         * {@code edit}, ARM holds that quote for the overwrite input's charge, DISARM lets it go, DISCARD drops one of
         * the reader's own kept-aside trainings ({@code archive}).
         */
        void race(SessionNonce nonce, TargetKind target, int row, RaceModel.Action action,
                @Nullable RaceModel.Edit edit, @Nullable ResourceLocation archive);

        /** Whether his fists leave marks (the fourth preference; it was the mark_toggle skill). */
        default void marks(boolean enabled) {}

        /** Restores one of his own written states at once and for free, by its authored-state id. */
        default void restoreOwn(long id) {}
    }

    /** What the effect editor sends: the mode (HELD, EATEN), the effects, their time, and the stack's traits. */
    public record ItemEdit(String mode, List<OwItems.Effect> effects, int ticks, boolean permanent, boolean removeGrant,
            int extraDurability, boolean unbreakable, boolean neverConsumed) {}

    /**
     * The server's own window: ten requests per twenty of its game ticks, quotes and the time-flow edits included
     * (TwohOverwriteRuntime.acceptRequest); with the client's game clock installed a slot frees only when both a second
     * and twenty ticks have passed, so a lagging server does not drop requests.
     */
    private static final int WINDOW_TICKS = 20;
    /** A quote takes a slot only while this many stay free for the page's own requests. */
    static final int QUOTE_RESERVE = 3;

    private static Sender sender;
    private static boolean warned;
    private static final Deque<Runnable> QUEUE = new ArrayDeque<>();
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

    private static void send(Runnable request) {
        if (sender == null) {
            if (!warned) {
                warned = true;
                LOGGER.warn("Reality Overwrite request dropped: this client has no payload sender for the server yet");
            }
            return;
        }
        QUEUE.add(request);
        drain();
    }

    /** Sends what the limit allows now, then a quote if there is room; the client tick calls this again for the rest. */
    public static void drain() {
        long nowMillis = wallClock.getAsLong();
        long tick = tick();
        while (!QUEUE.isEmpty() && slotFree(sentHead, nowMillis, tick)) {
            takeSlot(nowMillis, tick);
            Runnable request = QUEUE.poll();
            try {
                request.run();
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

    /** The rows in requests of at most {@link #MAX_BATCH_ROWS}, in order. */
    public static List<List<Integer>> chunks(List<Integer> rows) {
        List<List<Integer>> out = new java.util.ArrayList<>();
        for (int i = 0; i < rows.size(); i += MAX_BATCH_ROWS) {
            out.add(List.copyOf(rows.subList(i, Math.min(rows.size(), i + MAX_BATCH_ROWS))));
        }
        return out;
    }

    public static void inscribe(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
            int option, boolean permanent, int recordIndex) {
        inscribe(nonce, target, row, opIndex, magnitude, option, permanent, recordIndex, 0);
    }

    /** As above, with a block shape by its place in the catalogue's list (0: single; ignored without shapes). */
    public static void inscribe(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
            int option, boolean permanent, int recordIndex, int shape) {
        int sent = Math.max(0, shape);
        send(() -> sender.arm(nonce, target, row, opIndex, magnitude, sent, option, permanent, recordIndex, -1));
    }

    /** A position operation with its destination and, for a swap, the second marked row (audit C9). */
    public static void inscribePosition(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
            int option, @Nullable PositionInput position, int secondRow) {
        send(() -> sender.armPosition(nonce, target, row, opIndex, magnitude, option, position, secondRow, -1));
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
     * His own choices (audit C8, design 1105/1146/1210): time stop and Heaven run on into overtime by themselves, and
     * the quick wheel and Over Heaven write Heaven's laws as permanent. All three go together, as the server keeps them.
     */
    public static void prefs(boolean autoOvertime, boolean autoRealmOvertime, boolean realmPermanent) {
        send(() -> sender.prefs(autoOvertime, autoRealmOvertime, realmPermanent));
    }

    public static void inscribeRows(SessionNonce nonce, List<Integer> rows, int opIndex, double magnitude, int option,
            boolean permanent) {
        for (List<Integer> chunk : chunks(rows)) {
            send(() -> sender.armRows(nonce, chunk, opIndex, magnitude, option, permanent));
        }
    }

    public static void clear(SessionNonce nonce, TargetKind target, int row) {
        send(() -> sender.arm(nonce, target, row, -1, 0, 0, -1, false, -1, -1));
    }

    public static void clearRows(SessionNonce nonce, List<Integer> rows) {
        for (List<Integer> chunk : chunks(rows)) {
            send(() -> sender.armRows(nonce, chunk, -1, 0, -1, false));
        }
    }

    /**
     * An operation pinned to a wheel slot (coordinator 12-03): pinned from his own tab ({@code onSelf}) it acts on him,
     * pinned from a target it acts on whatever is under the crosshair when the wheel casts.
     */
    public static void pin(SessionNonce nonce, int opIndex, double magnitude, int option, int slot, boolean onSelf) {
        send(() -> sender.pin(nonce, opIndex, magnitude, option, slot, onSelf));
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

    public static void pageClose(SessionNonce nonce) {
        send(() -> sender.pageClose(nonce));
    }

    public static void inscribeForm(SessionNonce nonce, TargetKind target, int row, int opIndex, int shape,
            OwCodes.FormKind kind, int registryIndex, int count) {
        send(() -> sender.armForm(nonce, target, row, opIndex, Math.max(0, shape), kind, registryIndex,
                Math.max(1, count)));
    }

    public static void inscribeItemEdit(SessionNonce nonce, TargetKind target, int row, int opIndex, ItemEdit edit) {
        send(() -> sender.armItemEdit(nonce, target, row, opIndex, edit));
    }

    public static void inscribeWorld(SessionNonce nonce, WorldModel.Order order) {
        send(() -> sender.armWorld(nonce, order, -1));
    }

    public static void pinWorld(SessionNonce nonce, WorldModel.Order order, int slot) {
        send(() -> sender.armWorld(nonce, order, slot));
    }

    public static void endZone(SessionNonce nonce, long zoneId) {
        send(() -> sender.endZone(nonce, zoneId));
    }

    public static void realmSize(int setting) {
        send(() -> sender.realmSize(setting));
    }

    public static void raceView(SessionNonce nonce, TargetKind target, int row) {
        send(() -> sender.race(nonce, target, row, RaceModel.Action.VIEW, null, null));
    }

    public static void racePreview(SessionNonce nonce, TargetKind target, int row, RaceModel.Edit edit) {
        send(() -> sender.race(nonce, target, row, RaceModel.Action.PREVIEW, edit, null));
    }

    public static void raceArm(SessionNonce nonce, TargetKind target, int row, RaceModel.Edit edit) {
        send(() -> sender.race(nonce, target, row, RaceModel.Action.ARM, edit, null));
    }

    public static void raceDisarm(SessionNonce nonce, TargetKind target, int row) {
        send(() -> sender.race(nonce, target, row, RaceModel.Action.DISARM, null, null));
    }

    public static void raceDiscard(SessionNonce nonce, ResourceLocation archive) {
        send(() -> sender.race(nonce, TargetKind.SELF, -1, RaceModel.Action.DISCARD, null, archive));
    }
}
