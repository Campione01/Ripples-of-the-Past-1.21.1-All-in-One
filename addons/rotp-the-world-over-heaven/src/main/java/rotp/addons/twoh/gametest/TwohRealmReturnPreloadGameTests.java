package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;

/**
 * H1-D25 (12-03): a return never loads its home's chunks on the server thread. A live /twoh realm back into an
 * unloaded home stalled the server for 3.8 s ("Can't keep up"); now every way back holds the home by ticket and goes
 * once it is loaded. Each test puts the home far from the test area, waits until it has unloaded, and watches every
 * load of the home's chunks: none may happen inside a move. Those checks decide; the wall-clock times of back() and
 * of the server's ticks are only logged (a loaded machine stretches them with no load inside a move).
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmReturnPreloadGameTests {
    /** Far enough from the test area that the home unloads once its players have gone. */
    private static final int FAR = 4096;
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final String MOVE_OWNER = "rotp.addons.twoh.realm.RealmService";

    private TwohRealmReturnPreloadGameTests() {}

    @GameTest(template = "empty", batch = "twoh_d25_return_preload", timeoutTicks = 900)
    public static void d25AbruptReturnWaitsForItsHomeLoadedByTicket(GameTestHelper helper) throws IOException {
        var far = new Far(helper, FAR, 0);
        var player = far.player(0);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 60) && player.level() == far.heaven, "D25_SEND");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(far.gone(0), "D25_HOME_STILL_LOADED"))
                .thenExecute(() -> {
                    long start = System.nanoTime();
                    helper.assertTrue(RealmService.back(player), "D25_BACK");
                    long took = System.nanoTime() - start;
                    helper.assertTrue(player.level() == far.heaven, "D25_RETURNED_INTO_AN_UNLOADED_HOME");
                    LOGGER.info("D25 abrupt back() took {} ms (wall clock, logged only)", took / 1_000_000L);
                    far.watch();
                })
                .thenWaitUntil(() -> helper.assertTrue(player.level() == far.source, "D25_NOT_HOME_YET"))
                .thenExecute(() -> far.arrived(player, 0))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_d25_guest_back", timeoutTicks = 900)
    public static void d25GuestBackWaitsForItsHomeLoadedByTicket(GameTestHelper helper) throws IOException {
        var far = new Far(helper, -FAR, 0);
        var caster = far.player(0);
        var guest = far.player(3);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster, guest), 60) && caster.level() == far.heaven
                && guest.level() == far.heaven, "D25_GUEST_SEND");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(far.gone(3), "D25_GUEST_HOME_STILL_LOADED"))
                .thenExecute(() -> {
                    long start = System.nanoTime();
                    helper.assertTrue(RealmService.back(guest), "D25_GUEST_BACK");
                    long took = System.nanoTime() - start;
                    helper.assertTrue(guest.level() == far.heaven, "D25_GUEST_RETURNED_INTO_AN_UNLOADED_HOME");
                    LOGGER.info("D25 guest back() took {} ms (wall clock, logged only)", took / 1_000_000L);
                    far.watch();
                })
                .thenWaitUntil(() -> helper.assertTrue(guest.level() == far.source, "D25_GUEST_NOT_HOME_YET"))
                .thenExecute(() -> {
                    far.arrived(guest, 3);
                    helper.assertTrue(caster.level() == far.heaven, "D25_GUEST_BACK_CLOSED_THE_REALM");
                    RealmService.back(caster);
                })
                .thenWaitUntil(() -> helper.assertTrue(caster.level() == far.source, "D25_CASTER_NOT_HOME_YET"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_d25_caster_death", timeoutTicks = 900)
    public static void d25CasterDeathReturnsTheGuestOnceItsHomeIsLoaded(GameTestHelper helper) throws IOException {
        var far = new Far(helper, 0, FAR);
        var caster = far.player(0);
        var guest = far.player(3);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster, guest), 60) && guest.level() == far.heaven,
                "D25_DEATH_SEND");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(far.gone(3), "D25_DEATH_HOME_STILL_LOADED"))
                .thenExecute(() -> {
                    far.watch();
                    // A mock player never acknowledges the realm transfer's teleport, so it stays in vanilla's
                    // changing-dimension invulnerability and refuses even kill() (a real client acknowledges at once).
                    // The death itself is what this test needs: health to zero and die().
                    caster.setHealth(0.0F);
                    caster.die(caster.damageSources().genericKill());
                    helper.assertTrue(!caster.isAlive(), "D25_CASTER_SURVIVED");
                })
                .thenWaitUntil(() -> helper.assertTrue(guest.level() == far.source, "D25_DEATH_GUEST_NOT_HOME_YET"))
                .thenExecute(() -> far.arrived(guest, 3))
                .thenSucceed();
    }

    /**
     * A home far from the test area, its players, and from {@link #watch()} on the longest server tick and every load
     * of the home's chunks made inside a move.
     */
    private static final class Far implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel source;
        private final ServerLevel heaven;
        private final MinecraftServer server;
        private final BlockPos home;
        private final List<String> loadsInMoves = new ArrayList<>();
        private final Consumer<ChunkEvent.Load> witness = this::loaded;
        private int watchedFrom = -1;
        private long worstTick;

        private Far(GameTestHelper helper, int dx, int dz) throws IOException {
            this.helper = helper;
            source = helper.getLevel();
            heaven = TwohRealmGameTests.heavenLevel(source);
            server = source.getServer();
            home = BlockPos.containing(helper.absoluteVec(new Vec3(0.5, 6, 0.5))).offset(dx, 0, dz);
            source.getChunkAt(home);
            NeoForge.EVENT_BUS.addListener(witness);
            helper.testInfo.addListener(this);
            helper.onEachTick(() -> {
                if (watchedFrom >= 0 && server.getTickCount() > watchedFrom) {
                    long[] times = server.getTickTimesNanos();
                    worstTick = Math.max(worstTick, times[(server.getTickCount() - 1) % times.length]);
                }
            });
        }

        private TwohMockPlayer player(int dz) {
            var player = new TwohMockPlayer(helper);
            player.setNoGravity(true);
            player.setPos(Vec3.atBottomCenterOf(home.offset(0, 0, dz)));
            source.addNewPlayer(player);
            return player;
        }

        private void watch() {
            watchedFrom = server.getTickCount();
        }

        /** The chunk of the spot {@code dz} blocks south of the home has unloaded: a return there must wait. */
        private boolean gone(int dz) {
            ChunkPos c = new ChunkPos(home.offset(0, 0, dz));
            return source.getChunkSource().getChunkNow(c.x, c.z) == null;
        }

        private boolean loaded(int dz) {
            ChunkPos c = new ChunkPos(home.offset(0, 0, dz));
            for (int x = c.x - 1; x <= c.x + 1; x++) {
                for (int z = c.z - 1; z <= c.z + 1; z++) {
                    if (source.getChunkSource().getChunkNow(x, z) == null) return false;
                }
            }
            return true;
        }

        private void arrived(TwohMockPlayer player, int dz) {
            helper.assertTrue(loaded(dz), "D25_HOME_NOT_LOADED_ON_ARRIVAL");
            helper.assertTrue(player.blockPosition().closerThan(home.offset(0, 0, dz), 2.0),
                    "D25_NOT_AT_HOME " + player.blockPosition());
            helper.assertTrue(loadsInMoves.isEmpty(), "D25_HOME_LOADED_INSIDE_A_MOVE " + loadsInMoves);
            LOGGER.info("D25 longest server tick while returning: {} ms (wall clock, logged only)",
                    worstTick / 1_000_000L);
        }

        private void loaded(ChunkEvent.Load event) {
            if (event.getLevel() != source || watchedFrom < 0) return;
            ChunkPos pos = event.getChunk().getPos();
            if (!nearHome(pos)) return;
            boolean inMove = StackWalker.getInstance().walk(frames -> frames.anyMatch(
                    f -> f.getClassName().equals(MOVE_OWNER) && f.getMethodName().equals("move")));
            if (inMove) loadsInMoves.add(pos.toString());
        }

        private boolean nearHome(ChunkPos pos) {
            for (int dz : new int[] {0, 3}) {
                ChunkPos c = new ChunkPos(home.offset(0, 0, dz));
                if (Math.abs(pos.x - c.x) <= 1 && Math.abs(pos.z - c.z) <= 1) return true;
            }
            return false;
        }

        private void close() {
            NeoForge.EVENT_BUS.unregister(witness);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
