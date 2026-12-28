package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.page.PageKeepAlive;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.net.OverwriteWire.HoldDomain;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.position.PositionInput;

/**
 * US-D25 (R773f2: a read Truth Page closed by itself about 30 s after opening although its keep-alive was in the jar):
 * the client's side of H5-D2, run as the client runs it, a game tick at a time, with the request window, the quote
 * pump and the page's keep-alive on their real code. The window was stamped with the wall clock while the keep-alive
 * brought the game's monotonic milliseconds; once the window had held ten requests of the page, every slot read as
 * taken and no keep-alive ever left, so the server's 600 idle ticks ran out. The server's side is
 * TwohPageKeepAliveGameTests.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OwKeepAliveGameTests {
    /** TwohOverwritePage.IDLE_TICKS: a session with no request of its page for this long is gone. */
    private static final int SERVER_IDLE_TICKS = 600;
    /** Far from any uptime, as System.currentTimeMillis is. */
    private static final long WALL_BASE = 1_790_000_000_000L;
    private static final long MILLIS_PER_TICK = 50L;

    private OwKeepAliveGameTests() {}

    @GameTest(template = "empty", batch = "twoh_client_keep_alive")
    public static void anIdlePageKeepsItsSessionAfterEarlierRequestsFilledTheWindow(GameTestHelper helper) {
        Rig rig = new Rig();
        try {
            rig.open();
            // forty clicks on the page, one every other tick: the limit paces them over the next seconds
            for (int i = 0; i < 40; i++) {
                rig.click();
                rig.step(2);
            }
            rig.step(3_000);
            long silence = rig.longestSilence();
            helper.assertTrue(silence < SERVER_IDLE_TICKS,
                    "US-D25: the page went " + silence + " ticks without a request the server counts, with the keep-alives at "
                            + rig.keepAlives);
            helper.assertTrue(rig.keepAlives.size() >= 14,
                    "US-D25: 150 s of reading sent only " + rig.keepAlives.size() + " keep-alives");
            int before = rig.clicksSent();
            rig.click();
            rig.step(30);
            helper.assertTrue(rig.clicksSent() == before + 1,
                    "US-D25: a click after the long read did not go out within a second and a half");
            helper.succeed();
        } finally {
            rig.close();
        }
    }

    @GameTest(template = "empty", batch = "twoh_client_keep_alive")
    public static void aKeepAliveThatCouldNotGoIsTriedAgainOnTheNextTick(GameTestHelper helper) {
        Rig rig = new Rig();
        try {
            rig.open();
            rig.step(199);
            helper.assertTrue(rig.keepAlives.isEmpty(), "H5-D2: a keep-alive left before it was due: " + rig.keepAlives);
            rig.wireReady = false;
            rig.step(70);
            helper.assertTrue(rig.keepAlives.isEmpty(), "H5-D2: a keep-alive left on a server without the quote channel");
            rig.wireReady = true;
            rig.step(1);
            helper.assertTrue(rig.keepAlives.equals(List.of(270L)),
                    "H5-D2: the keep-alive that was due since tick 200 did not go on the first tick the channel was there: "
                            + rig.keepAlives);
            rig.step(199);
            helper.assertTrue(rig.keepAlives.size() == 1, "H5-D2: the next keep-alive came before its time: " + rig.keepAlives);
            rig.step(1);
            helper.assertTrue(rig.keepAlives.equals(List.of(270L, 470L)),
                    "H5-D2: the keep-alives are not every 200 ticks after the last that went: " + rig.keepAlives);
            helper.succeed();
        } finally {
            rig.close();
        }
    }

    @GameTest(template = "empty", batch = "twoh_client_keep_alive")
    public static void aClosedPageSendsNoQuoteAfterItsClose(GameTestHelper helper) {
        Rig rig = new Rig();
        try {
            rig.open();
            var key = new OwQuotes.Key(OwCodes.TargetKind.DEAD, 0, 0, 0, -1, -1);
            OwQuotes.quotable(key::equals);
            OwQuotes.answer(rig.nonce, key, rig.tick);
            OwRequests.pageClose(rig.nonce);
            helper.assertTrue(rig.closes.equals(List.of(rig.nonce)), "The page close did not reach the wire exactly once");
            helper.assertTrue(rig.quotes.isEmpty(), "Closing the page sent a pending quote for " + rig.quotes);

            var next = new SessionNonce(7L, 10L);
            OwQuotes.session(next);
            OwQuotes.answer(next, key, rig.tick);
            OwRequests.pageClose(rig.nonce);
            helper.assertTrue(rig.quotes.equals(List.of(next)), "A stale close lost the new page's pending quote");
        } finally {
            OwQuotes.quotable(key -> key.target() == OwCodes.TargetKind.STAND);
            rig.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aClosedPageWritesNothingThatHadNotLeft(GameTestHelper helper) {
        Rig rig = new Rig();
        try {
            rig.open();
            for (int i = 0; i < 14; i++) {
                rig.click();
            }
            OwRequests.pageClose(rig.nonce);
            rig.step(60);
            helper.assertTrue(rig.clicksSent() == 10 && rig.closes.equals(List.of(rig.nonce)),
                    "After the page closed " + (rig.clicksSent() - 10) + " more writes left");
        } finally {
            rig.close();
        }
        helper.succeed();
    }

    /** One press on more marks than a request takes: it is written whole or, before it has begun, not at all. */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aBatchThatHasBegunIsSentWhole(GameTestHelper helper) {
        Rig rig = new Rig();
        try {
            rig.open();
            for (int i = 0; i < 9; i++) {
                rig.click();
            }
            var rows = IntStream.range(0, 33).boxed().toList();
            int answers = OwRequests.inscribeRows(rig.nonce, rows, 0, 0, 0, false, 45, Map.of(3, 7L, 32, 5L));
            helper.assertTrue(rig.batches.size() == 1, "The window let out more than ten requests: " + rig.batches);
            OwRequests.pageClose(rig.nonce);
            rig.step(60);
            helper.assertTrue(answers == 2 && rig.batches.equals(List.of(rows.subList(0, 32), List.of(32))),
                    "The page waits for " + answers + " answers to " + rig.batches);
            helper.assertValueEqual(rig.prices, List.of(Map.of(3, 7L), Map.of(32, 5L)), "The prices each request names");
            helper.assertValueEqual(rig.holds, List.of(45, 45), "The time each request names");
        } finally {
            rig.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_client_keep_alive")
    public static void aRenewedPageKeepsWhatItShowsUntilItIsAskedAgain(GameTestHelper helper) {
        Rig rig = new Rig();
        try {
            rig.open();
            var key = new OwQuotes.Key(OwCodes.TargetKind.SELF, -1, 3, 1, 0, -1);
            OwQuotes.quotable(key::equals);
            OwQuotes.answer(rig.nonce, key, rig.tick);
            OwRequests.drain();
            OwQuotes.accept(rig.nonce, rig.lastQuote, List.of(key), List.of(OwCodes.StateCode.OK), List.of(12L), rig.tick);
            rig.step(5);
            var next = new SessionNonce(7L, 11L);
            OwQuotes.renewed(next, rig.tick);
            var kept = OwQuotes.answer(next, key, rig.tick);
            helper.assertTrue(kept != null && kept.souls() == 12, "The renewed page lost its prices: " + kept);
            helper.assertTrue(OwQuotes.answer(rig.nonce, key, rig.tick) == null, "The session before still answers");
            rig.tick += OwQuotes.REFRESH_TICKS;
            OwQuotes.answer(next, key, rig.tick);
            OwRequests.drain();
            helper.assertTrue(rig.quotes.equals(List.of(rig.nonce, next)), "The renewed page did not ask again: " + rig.quotes);
        } finally {
            OwQuotes.quotable(key -> key.target() == OwCodes.TargetKind.STAND);
            rig.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_client_holds")
    public static void queuedHoldsKeepTheConfirmedSeconds(GameTestHelper helper) {
        Rig rig = new Rig();
        try {
            rig.open();
            for (int i = 0; i < 10; i++) rig.click();
            var key = new HoldKey(HoldDomain.OPERATION, TheWorldOverHeavenAddon.id("fist_erase"));
            OwRequests.setHold(rig.nonce, key, 7);
            OwRequests.inscribe(rig.nonce, OwCodes.TargetKind.SELF, -1, 4, 0, -1, false, -1, 0, 7, -1);
            OwRequests.pin(rig.nonce, OwCodes.TargetKind.SELF, -1, 4, 0, 0, -1, false, 2, 11);
            var rule = new WorldModel.Order(1, 0, WorldModel.Scope.REALM, WorldModel.Form.HELD, 0);
            OwRequests.inscribeWorld(rig.nonce, rule.withHoldSeconds(19), -1);
            OwRequests.pinWorld(rig.nonce, rule.withHoldSeconds(23), 4);
            OwRequests.pin(rig.nonce, OwCodes.TargetKind.SELF, -1, 4, 0, 0, -1, false, 5, 0);
            helper.assertTrue(rig.holds.isEmpty(), "A timed edit bypassed the request window");
            rig.step(20);
            helper.assertTrue(rig.holds.equals(List.of(7, 7, 11, 19, 23, 0)),
                    "Delayed hold requests lost their own selections: " + rig.holds);
        } finally {
            rig.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_client_holds")
    public static void aPinKeepsHimAndHisHandsAndLeavesTheRestToTheCrosshair(GameTestHelper helper) {
        Rig rig = new Rig();
        try {
            rig.open();
            OwRequests.pin(rig.nonce, OwCodes.TargetKind.HELD, 0, 4, 0, 0, -1, false, 1, 0);
            OwRequests.pin(rig.nonce, OwCodes.TargetKind.HELD, 1, 4, 0, 0, -1, false, 2, 0);
            OwRequests.pin(rig.nonce, OwCodes.TargetKind.SELF, -1, 4, 0, 0, -1, false, 3, 0);
            OwRequests.pin(rig.nonce, OwCodes.TargetKind.MARK, 6, 4, 0, 0, -1, false, 4, 0);
            OwRequests.pin(rig.nonce, OwCodes.TargetKind.DEAD, 2, 4, 0, 0, -1, false, 5, 0);
            rig.step(20);
            helper.assertTrue(rig.pins.equals(List.of(new Aim(OwCodes.TargetKind.HELD, 0),
                            new Aim(OwCodes.TargetKind.HELD, 1), new Aim(OwCodes.TargetKind.SELF, -1),
                            new Aim(OwCodes.TargetKind.NONE, -1), new Aim(OwCodes.TargetKind.NONE, -1))),
                    "The pins act on " + rig.pins);
        } finally {
            rig.close();
        }
        helper.succeed();
    }

    /** Whom a pinned slot acts on, as the wire is told. */
    private record Aim(OwCodes.TargetKind target, int row) {}

    /** One open page and the client around it; every request that leaves is noted with the game tick it left on. */
    private static final class Rig implements OwQuotes.Wire {
        final SessionNonce nonce = new SessionNonce(7L, 9L);
        long tick;
        boolean wireReady = true;
        /** The ticks of every request the server counts as the page's: its opening, its clicks, its quotes. */
        final List<Long> renewals = new ArrayList<>();
        final List<Long> keepAlives = new ArrayList<>();
        final List<SessionNonce> closes = new ArrayList<>();
        final List<SessionNonce> quotes = new ArrayList<>();
        final List<Integer> holds = new ArrayList<>();
        final List<Aim> pins = new ArrayList<>();
        final List<List<Integer>> batches = new ArrayList<>();
        final List<Map<Integer, Long>> prices = new ArrayList<>();
        int lastQuote;
        private final List<Long> clicks = new ArrayList<>();

        Rig() {
            OwRequests.reset();
            OwRequests.install(new RecordingSender());
            OwRequests.installClock(() -> tick);
            OwRequests.installWallClock(() -> WALL_BASE + tick * MILLIS_PER_TICK);
            OwQuotes.install(this);
            PageKeepAlive.reset();
        }

        @Override
        public boolean ready() {
            return wireReady;
        }

        @Override
        public List<?> send(SessionNonce session, int requestId, List<OwQuotes.Key> keys) {
            if (nonce.equals(session)) {
                renewals.add(tick);
            }
            if (requestId == OwQuotes.KEEP_ALIVE_ID) {
                keepAlives.add(tick);
            } else {
                quotes.add(session);
                lastQuote = requestId;
            }
            return List.copyOf(keys);
        }

        /** The server opened the session on this tick: its first request. */
        void open() {
            OwQuotes.session(nonce);
            PageKeepAlive.tick(nonce, tick);
            renewals.add(tick);
        }

        void click() {
            OwRequests.inscribeForm(nonce, OwCodes.TargetKind.CROSSHAIR_FRONT, -1, 0, 0, OwCodes.FormKind.ITEM, 1, 1,
                    FormAnswers.NONE, false, -1);
        }

        int clicksSent() {
            return clicks.size();
        }

        /** A client tick as the game runs it: the open screen ticks, then the client tick drains the window. */
        void step(int ticks) {
            for (int i = 0; i < ticks; i++) {
                tick++;
                PageKeepAlive.tick(nonce, tick);
                OwRequests.drain();
            }
        }

        /** The longest stretch with no request of the page, up to now. */
        long longestSilence() {
            long longest = 0;
            for (int i = 1; i < renewals.size(); i++) {
                longest = Math.max(longest, renewals.get(i) - renewals.get(i - 1));
            }
            return Math.max(longest, tick - renewals.get(renewals.size() - 1));
        }

        void close() {
            OwRequests.reset();
            OwRequests.installClock(null);
            OwRequests.installWallClock(null);
            OwRequests.install(null);
            OwQuotes.install(null);
            PageKeepAlive.reset();
        }

        /** The page's rows send form inscriptions; the other requests of the interface do not matter here. */
        private final class RecordingSender implements OwRequests.Sender {
            @Override
            public void setHold(SessionNonce session, HoldKey key, int holdSeconds) {
                if (nonce.equals(session) && key.domain() == HoldDomain.OPERATION
                        && key.id().equals(TheWorldOverHeavenAddon.id("fist_erase"))) holds.add(holdSeconds);
            }

            @Override
            public void arm(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex, double magnitude,
                    int shape, int option, boolean permanent, int recordIndex, int presetSlot, int holdSeconds,
                    long shownSouls) {
                holds.add(holdSeconds);
            }

            @Override
            public void pin(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex, double magnitude,
                    int shape, int option, boolean permanent, int slot, int holdSeconds) {
                holds.add(holdSeconds);
                pins.add(new Aim(target, row));
            }

            @Override
            public void armForm(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex, int shape,
                    OwCodes.FormKind kind, int registryIndex, int count, FormAnswers answers, boolean permanent,
                    long shownSouls) {
                if (nonce.equals(session)) {
                    renewals.add(tick);
                    clicks.add(tick);
                }
            }

            @Override
            public void arm(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex, double magnitude, int shape,
                    int option, boolean permanent, int recordIndex, int presetSlot) {}

            @Override
            public void armRows(SessionNonce session, List<Integer> rows, int opIndex, double magnitude, int option,
                    boolean permanent, int holdSeconds, Map<Integer, Long> shownSouls) {
                batches.add(rows);
                holds.add(holdSeconds);
                prices.add(shownSouls);
            }

            @Override
            public void forget(SessionNonce session, OwCodes.TargetKind target, int row) {}

            @Override
            public void forgetRows(SessionNonce session, List<Integer> rows) {}

            @Override
            public void favourite(SessionNonce session, int row, boolean favourite) {}

            @Override
            public void presetPick(int slot) {}

            @Override
            public void endProcess(long id) {}

            @Override
            public void pageClose(SessionNonce session) {
                closes.add(session);
            }

            @Override
            public void prefs(boolean autoOvertime, boolean autoRealmOvertime) {}

            @Override
            public void armPosition(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex, double magnitude,
                    int option, PositionInput position, int secondRow, int presetSlot, long shownSouls) {}

            @Override
            public void pinPosition(SessionNonce session, int opIndex, double magnitude, int option, PositionInput position,
                    int slot, boolean onSelf) {}

            @Override
            public void armItemEdit(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex,
                    OwRequests.ItemEdit edit, boolean permanent, long shownTotal) {}

            @Override
            public void armWorld(SessionNonce session, WorldModel.Order order, int presetSlot, long shownSouls) {
                holds.add(order.holdSeconds());
            }

            @Override
            public void endZone(SessionNonce session, long zoneId) {}

            @Override
            public void realmSize(int setting) {}

            @Override
            public void race(SessionNonce session, OwCodes.TargetKind target, int row, RaceModel.Action action,
                    RaceModel.Edit edit, ResourceLocation archive, long shownSouls) {}
        }
    }
}
