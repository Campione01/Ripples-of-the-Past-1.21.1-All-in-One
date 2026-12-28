package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.api.overwrite.WriteRequest;

/**
 * The server's own prices for the page's rows: a row that
 * shows a price asks for it here; what nobody has answered yet goes out in requests of at most 32 rows, one request
 * at a time, inside the shared request limit (OwRequests). A reply counts only for this page session, the request in
 * flight and, entry by entry, the very selection that was sent; everything else is stale and dropped. Without the
 * channel nothing is asked and the page keeps what it showed before. A price already answered stays shown while the
 * page changes and is asked again at most every {@link #REFRESH_TICKS}.
 */
public final class OwQuotes {
    /** The server takes at most this many rows in one quote request. */
    public static final int MAX_ROWS = 32;
    /** After the page changed, an answer this old is asked again (game ticks). */
    static final int REFRESH_TICKS = 40;
    /** A request without a reply is given up after this, so a lost reply cannot stall the prices (game ticks). */
    static final int TIMEOUT_TICKS = 60;

    /**
     * What one quote is for: the page row and the operation's settings, exactly as the request sends them; a form's
     * result (its kind, raw registry id and count; no kind for anything else), what he asks of it, and the shape's place
     * in the catalogue's list (0 for an operation without shapes, which sends none); a position operation's destination
     * and second marked row (audit C9: the server prices the very destination that will be written).
     */
    public record Key(TargetKind target, int row, int opIndex, double magnitude, int option, int recordIndex, int shape,
            @Nullable OwCodes.FormKind result, int resultIndex, int resultCount, FormAnswers answers,
            @Nullable PositionInput position, int secondRow, boolean permanent, Map<String, WriteRequest.Input> inputs,
            boolean domain, @Nullable OwModel.OpDef external, @Nullable OwRequests.ItemEdit edit) {
        public Key {
            inputs = Map.copyOf(inputs);
        }

        public Key(TargetKind target, int row, int opIndex, double magnitude, int option, int recordIndex, int shape,
                @Nullable OwCodes.FormKind result, int resultIndex, int resultCount, @Nullable PositionInput position,
                int secondRow) {
            this(target, row, opIndex, magnitude, option, recordIndex, shape, result, resultIndex, resultCount,
                    FormAnswers.NONE, position, secondRow, false, Map.of(), false, null, null);
        }

        public Key(TargetKind target, int row, int opIndex, double magnitude, int option, int recordIndex) {
            this(target, row, opIndex, magnitude, option, recordIndex, 0, null, -1, 0, null, -1);
        }

        public static Key of(OwPricing.Query q) {
            boolean external = q.op().external();
            int option = external && q.op().options().isEmpty() ? -1 : q.option();
            int shape = external && q.op().shapes().isEmpty() ? -1 : q.shape();
            return new Key(q.target(), q.row(), q.op().index(), q.magnitude(), option, q.recordIndex(), shape,
                    null, -1, 0, FormAnswers.NONE, q.position(), q.secondRow(), q.permanent(), q.inputs(), q.domain(),
                    external ? q.op() : null, null);
        }

        /** Every change the item editor makes on a stack, for one price; {@code permanent}: also after his Dark Dimension. */
        public static Key itemEdit(TargetKind target, int row, int opIndex, OwRequests.ItemEdit edit, boolean permanent) {
            return new Key(target, row, opIndex, 0, -1, -1, 0, null, -1, 0, FormAnswers.NONE, null, -1,
                    permanent, Map.of(), false, null, edit);
        }

        /** Preview, inscription and the quick wheel share this exact selection. */
        public OverwriteQuotes.Selection externalSelection() {
            if (external == null || !external.external() || external.index() != opIndex || !sendable()
                    || result != null || position != null || recordIndex != -1 || secondRow != -1) {
                throw new IllegalArgumentException("Invalid external selection");
            }
            var kind = switch (target) {
                case HELD -> row == 1 ? OverwriteWire.TargetKind.HELD_OFF : OverwriteWire.TargetKind.HELD_MAIN;
                case MARK, STAND, CROSSHAIR, SELF, WORLD -> OverwriteWire.TargetKind.valueOf(target.name());
                default -> throw new IllegalArgumentException("Unsupported external target");
            };
            var mode = switch (kind) {
                case HELD_MAIN -> OverwriteWire.TargetMode.HELD_MAIN;
                case HELD_OFF -> OverwriteWire.TargetMode.HELD_OFF;
                case SELF -> OverwriteWire.TargetMode.SELF;
                case WORLD -> OverwriteWire.TargetMode.WORLD;
                case MARK -> domain ? OverwriteWire.TargetMode.WORLD : OverwriteWire.TargetMode.CROSSHAIR;
                default -> OverwriteWire.TargetMode.CROSSHAIR;
            };
            var ref = new OverwriteWire.TargetRef(kind, target == TargetKind.HELD ? -1 : row);
            var operation = new OverwriteWire.Operation(opIndex, mode, magnitude, shape, option, permanent,
                    null, -1, null, -1, inputs);
            return new OverwriteQuotes.Selection(ref, operation);
        }

        /**
         * A form's result and what he asks of it, as {@link OwRequests#inscribeForm} sends them (magnitude 0, no option,
         * no record). {@link rotp.addons.twoh.overwrite.conversion.FormTable#natural} has the answers of one who asks for
         * nothing.
         */
        public static Key form(TargetKind target, int row, int opIndex, int shape, OwCodes.FormKind kind, int raw,
                int count, FormAnswers answers, boolean permanent) {
            return new Key(target, row, opIndex, 0, -1, -1, shape, kind, raw, count, answers, null, -1, permanent, Map.of(),
                    false, null, null);
        }

        /** A row the wire's TargetRef can name: a listed row by its index, a hand by 0 or 1, the rest by none. */
        boolean sendable() {
            boolean rowOk = switch (target) {
                case MARK, DEAD, STAND, CELL -> row >= 0;
                case WORLD -> row >= -1;
                case HELD -> row == 0 || row == 1;
                case CROSSHAIR, CROSSHAIR_FRONT, SELF -> true;
                default -> false;
            };
            boolean resultOk = result == null || resultIndex >= 0 && resultCount >= 1
                    && (result == OwCodes.FormKind.ITEM || resultCount == 1);
            return rowOk && resultOk && opIndex >= 0 && option >= -1 && recordIndex >= -1
                    && shape >= (external == null ? 0 : -1)
                    && secondRow >= -1 && Double.isFinite(magnitude);
        }
    }

    /**
     * The server's word on a key: OK with its price, or why not (no price); {@code at} is when it came,
     * {@code refusedOp} which change of an item edit it refused (-1: none named), and {@code code} its own reason, which
     * says what parts of the Saint's Corpse a refusal takes.
     */
    public record Answer(StateCode state, long souls, long at, @Nullable OverwriteQuotes.Detail detail,
            @Nullable UUID quoteId, int refusedOp, @Nullable OverwriteAvailability.Code code) {
        public Answer(StateCode state, long souls, long at) {
            this(state, souls, at, null, null, -1, null);
        }

        public boolean priced() {
            return state == StateCode.OK && souls >= 0;
        }
    }

    /** What sends one request; the payload side installs it. */
    public interface Wire {
        /** Both quote channels were negotiated with this server. */
        boolean ready();

        /** The sent prefix fits one packet. The rest stays queued. */
        @Nullable
        List<?> send(SessionNonce nonce, int requestId, List<Key> keys);
    }

    private record Sent(int id, List<Key> keys, List<?> selections, long at) {}

    @Nullable
    private static Wire wire;
    /**
     * The rows the client asks the server to price: until the payload side installs its rule, the marked Stands (round
     * 6); then every row and operation a selection can carry (OVERWRITE-V3 per-row quotes).
     */
    private static Predicate<Key> quotable = key -> key.target() == TargetKind.STAND;
    /** The page session the answers belong to. */
    @Nullable
    private static SessionNonce held;
    private static int nextId;
    @Nullable
    private static Sent inflight;
    private static long changedAt = Long.MIN_VALUE;
    private static final Map<Key, Answer> ANSWERS = new HashMap<>();
    /** The rows asked for and not answered, with when each last asked: one nobody shows any more is not sent. */
    private static final Map<Key, Long> WANTED = new LinkedHashMap<>();
    /** A row not asked for again within this many ticks has left the page (the slider moved on, the tab changed). */
    static final int FRESH_TICKS = 10;

    /**
     * The request id of a page keep-alive: quote ids count from 0 below Integer.MAX_VALUE (the server takes no negative
     * id), so this one is never theirs.
     */
    public static final int KEEP_ALIVE_ID = Integer.MAX_VALUE;
    /** What a keep-alive asks the price of: the first operation on the user himself, a lookup with no effect. */
    static final Key KEEP_ALIVE = new Key(TargetKind.SELF, -1, 0, 0.0, -1, -1);

    private OwQuotes() {}

    /**
     * One quote request on this session (final acceptance H5-D2): the server renews an open page on every request with
     * its nonce; the answer to this one, under {@link #KEEP_ALIVE_ID}, is dropped by {@link #accept}. The server's
     * quote request takes no empty list, so it asks one price. False when it could not go.
     */
    public static boolean keepAlive(SessionNonce session) {
        if (wire == null || !wire.ready() || !OwRequests.takeQuoteSlot()) {
            return false;
        }
        return wire.send(session, KEEP_ALIVE_ID, List.of(KEEP_ALIVE)) != null;
    }

    public static void install(Wire installed) {
        wire = installed;
    }

    /** Which rows are quoted (the payload side's rule, from the synced catalogue). */
    public static void quotable(Predicate<Key> rows) {
        quotable = rows;
    }

    public static boolean quotable(Key key) {
        return quotable.test(key);
    }

    /**
     * Which rows the page asks the server to price (OVERWRITE-V3 per-row quotes): every row a selection names and every
     * operation whose whole order a selection carries. Not the world rules (the World tab prices its own), not a
     * form without its result (the picker asks with one), not an enchantment he has yet to name, not the effect editor's
     * operations without its edit, not an indexed state restore (it carries its own price) and not the time flow (its
     * own channel).
     */
    public static boolean asks(@Nullable OwModel.Page page, OverwriteOperationDefinition definition, Key k) {
        Handler handler = definition.handler();
        if (page != null && !page.allowsOperation(k.target(), k.row(), handler)) return false;
        if (handler == Handler.EXTERNAL) {
            return k.external() != null && k.external().source() == definition
                    && OwRows.offersExternal(k.external(), k.target(), k.row());
        }
        if (k.external() != null || !k.inputs().isEmpty() || k.domain()) return false;
        if (k.edit() != null) {
            return OwItems.followed(k.target()) && switch (handler) {
                case ITEM_AURA, ITEM_MEAL, ITEM_DURABILITY, ITEM_UNBREAKABLE, ITEM_NEVER_CONSUMED -> true;
                default -> false;
            };
        }
        if (k.target() == TargetKind.WORLD) {
            // only a world effect's row is quoted (cancel or alter it); rules and restores have their own prices
            return k.row() >= 0 && (handler == Handler.WORLD_EFFECT_CANCEL || handler == Handler.WORLD_EFFECT_ALTER);
        }
        return switch (handler) {
            case FORM -> k.result() != null;
            case RESTORE_TRUTH -> k.result() == null && k.recordIndex() == -1 && page != null
                    && page.restoreStatus(k.target(), k.row()).isPresent();
            case ITEM_AURA, ITEM_MEAL, ITEM_DURABILITY, ITEM_NEVER_CONSUMED, TIME_FLOW -> false;
            case ITEM_ENCHANT -> k.result() == null && k.option() != EnchantmentChoice.NONE;
            default -> k.result() == null;
        };
    }

    /** A page session: a new one starts with nothing quoted, the same one keeps its answers. */
    public static void session(SessionNonce session) {
        if (!OwModel.sameSession(held, session)) {
            reset();
            held = session;
        }
    }

    /** The open page in a renewed session: its rows keep their numbers, so what it shows stays until it is asked again. */
    public static void renewed(SessionNonce session, long now) {
        held = session;
        inflight = null;
        changedAt = now;
    }

    public static boolean current(SessionNonce session) {
        return OwModel.sameSession(held, session);
    }

    /** Whether the server prices this row itself: it has both quote channels, and the page and the row are quoted. */
    public static boolean answers(SessionNonce session, Key key) {
        return wire != null && wire.ready() && current(session) && key.sendable() && quotable.test(key);
    }

    /** A change of limits invalidates prices and choices even while the page nonce stays valid. */
    public static void invalidate() {
        ANSWERS.clear();
        WANTED.clear();
        inflight = null;
    }

    public static void invalidate(TargetKind target, int row) {
        Predicate<Key> matches = key -> key.target() == target && key.row() == row;
        ANSWERS.keySet().removeIf(matches);
        WANTED.keySet().removeIf(matches);
        if (inflight != null && inflight.keys().stream().anyMatch(matches)) inflight = null;
    }

    /** The page changed under the same session (an update): what is shown stays until asked again. */
    public static void pageChanged(long now) {
        changedAt = now;
    }

    private static boolean expired(Answer answer, long now) {
        return now < answer.at() || now - answer.at() >= REFRESH_TICKS;
    }

    /**
     * The server's answer for {@code key} in this session, or null when it has not given one; a row that asks is
     * quoted next, and asked again when the page changed since its answer and the answer is old enough. A provider's
     * price can change with no change of the page, so it is asked again whenever it is that old. The old answer stands
     * until the new one is there: the server knows the price of every one it gave.
     */
    @Nullable
    public static Answer answer(SessionNonce session, Key key, long now) {
        if (wire == null || !key.sendable() || !quotable.test(key) || !OwModel.sameSession(held, session)) {
            return null;
        }
        Answer answer = ANSWERS.get(key);
        boolean asked = inflight != null && inflight.keys().contains(key) && live(inflight, now);
        if (!asked && (answer == null || key.external() != null && expired(answer, now)
                || changedAt > answer.at() && now - answer.at() >= REFRESH_TICKS)) {
            WANTED.put(key, now);
        }
        return answer;
    }

    /** Remove a redeemed quote immediately, even if the write is still queued. */
    static void submitted(Key key) {
        ANSWERS.remove(key);
        WANTED.remove(key);
    }

    /** A request still waiting for its reply: sent less than {@link #TIMEOUT_TICKS} ago. */
    private static boolean live(Sent sent, long now) {
        return now >= sent.at() && now - sent.at() < TIMEOUT_TICKS;
    }

    /**
     * Sends the next request when one may go: the channel is there, none is in flight, the limit has room; only rows
     * asked for within {@link #FRESH_TICKS} go, the rest have left the page.
     */
    public static void pump(long now) {
        WANTED.values().removeIf(at -> now - at > FRESH_TICKS || now < at);
        if (wire == null || held == null || WANTED.isEmpty() || !wire.ready()) {
            return;
        }
        if (inflight != null && live(inflight, now)) {
            return;
        }
        if (!OwRequests.takeQuoteSlot()) {
            return;
        }
        List<Key> batch = new ArrayList<>();
        for (Iterator<Key> it = WANTED.keySet().iterator(); it.hasNext() && batch.size() < MAX_ROWS; ) {
            batch.add(it.next());
        }
        int id = nextId;
        nextId = (nextId + 1) % Integer.MAX_VALUE;
        List<?> sent = wire.send(held, id, List.copyOf(batch));
        if (sent == null || sent.isEmpty() || sent.size() > batch.size()) {
            batch.forEach(WANTED::remove);
            inflight = null;
            return;
        }
        var prefix = List.copyOf(batch.subList(0, sent.size()));
        prefix.forEach(WANTED::remove);
        inflight = new Sent(id, prefix, List.copyOf(sent), now);
    }

    /**
     * A reply: kept only for this session and the request in flight, and only the entries whose echoed selection is
     * the one sent at that place; returns how many were kept.
     */
    public static int accept(SessionNonce session, int requestId, List<?> echoed, List<StateCode> states,
            List<Long> souls, long now) {
        return accept(session, requestId, echoed, states, souls, List.of(), now);
    }

    public static int accept(OverwriteQuotes.Reply reply, List<StateCode> states, long now) {
        return accept(reply.nonce(), reply.requestId(), reply.quotes().stream().map(OverwriteQuotes.Quote::selection).toList(),
                states, reply.quotes().stream().map(OverwriteQuotes.Quote::souls).toList(), reply.quotes(), now);
    }

    private static int accept(SessionNonce session, int requestId, List<?> echoed, List<StateCode> states,
            List<Long> souls, List<OverwriteQuotes.Quote> quotes, long now) {
        if (requestId == KEEP_ALIVE_ID) {
            return 0;
        }
        Sent sent = inflight;
        if (sent == null || !live(sent, now) || !OwModel.sameSession(held, session) || requestId != sent.id()
                || echoed.size() != sent.keys().size() || echoed.size() != states.size() || echoed.size() != souls.size()) {
            return 0;
        }
        inflight = null;
        int kept = 0;
        for (int i = 0; i < echoed.size() && i < sent.selections().size(); i++) {
            if (!sent.selections().get(i).equals(echoed.get(i))) {
                continue;
            }
            StateCode state = states.get(i) != null ? states.get(i) : StateCode.WRONG_TARGET;
            long price = state == StateCode.OK ? Math.max(-1, souls.get(i)) : -1;
            var quote = quotes.isEmpty() ? null : quotes.get(i);
            ANSWERS.put(sent.keys().get(i), new Answer(state, price, now, quote == null ? null : quote.detail(),
                    quote == null ? null : quote.quoteId(), quote == null ? -1 : quote.refusedOperation(),
                    quote == null ? null : quote.status()));
            kept++;
        }
        return kept;
    }

    /**
     * The price shown: the server's quote once it came; none (-1) when the server refused this very order; before
     * any answer, the local estimate. Pure.
     */
    public static long priceOr(@Nullable Answer answer, java.util.function.LongSupplier local) {
        if (answer != null && answer.priced()) {
            return answer.souls();
        }
        if (answer != null) {
            return -1;
        }
        return local.getAsLong();
    }

    /** How many rows wait to be asked (for the checks). */
    static int waiting() {
        return WANTED.size();
    }

    static boolean inFlight() {
        return inflight != null;
    }

    public static void reset() {
        held = null;
        changedAt = Long.MIN_VALUE;
        invalidate();
    }
}
