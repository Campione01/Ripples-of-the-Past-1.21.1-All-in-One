package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.page.PageKeepAlive;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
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

    /** One open page and the client around it; every request that leaves is noted with the game tick it left on. */
    private static final class Rig implements OwQuotes.Wire {
        final SessionNonce nonce = new SessionNonce(7L, 9L);
        long tick;
        boolean wireReady = true;
        /** The ticks of every request the server counts as the page's: its opening, its clicks, its quotes. */
        final List<Long> renewals = new ArrayList<>();
        final List<Long> keepAlives = new ArrayList<>();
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
            OwRequests.inscribeForm(nonce, OwCodes.TargetKind.CROSSHAIR_FRONT, -1, 0, 0, OwCodes.FormKind.ITEM, 1, 1);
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
            public void armForm(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex, int shape,
                    OwCodes.FormKind kind, int registryIndex, int count) {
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
                    boolean permanent) {}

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
            public void pageClose(SessionNonce session) {}

            @Override
            public void prefs(boolean autoOvertime, boolean autoRealmOvertime, boolean realmPermanent) {}

            @Override
            public void armPosition(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex, double magnitude,
                    int option, PositionInput position, int secondRow, int presetSlot) {}

            @Override
            public void pin(SessionNonce session, int opIndex, double magnitude, int option, int slot, boolean onSelf) {}

            @Override
            public void pinPosition(SessionNonce session, int opIndex, double magnitude, int option, PositionInput position,
                    int slot, boolean onSelf) {}

            @Override
            public void armItemEdit(SessionNonce session, OwCodes.TargetKind target, int row, int opIndex,
                    OwRequests.ItemEdit edit) {}

            @Override
            public void armWorld(SessionNonce session, WorldModel.Order order, int presetSlot) {}

            @Override
            public void endZone(SessionNonce session, long zoneId) {}

            @Override
            public void realmSize(int setting) {}

            @Override
            public void race(SessionNonce session, OwCodes.TargetKind target, int row, RaceModel.Action action,
                    RaceModel.Edit edit, ResourceLocation archive) {}
        }
    }
}
