package rotp.addons.twoh.realm;

import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohRealm;

/** Prepares the exact destination for GameTests that exercise an immediate realm session. */
public final class RealmArrivalFixtures {
    private static final long TICK_NANOS = 40_000_000L;
    private static final long IDLE_NANOS = 100_000L;
    /** A paced tick stops growing here: the cast gives up after 100 ticks, so a door that never opens fails in ~40 s. */
    private static final long MAX_PACE_NANOS = 400_000_000L;
    private static final long ARENA_NANOS = 30_000_000_000L;

    private RealmArrivalFixtures() {}

    /**
     * Sends them at once, and returns when the chunks around each arrival tick what stands in them. The arena's ticket needs
     * real time for that, in which this server, which never waits for its next tick, passes some hundred ticks: a test that
     * counts ticks would see its sand hang in the air until its time is up.
     */
    public static boolean sendPrepared(List<ServerPlayer> targets, int seconds) {
        var arrivals = RealmService.immediateArrivals(targets, seconds);
        for (var arrival : arrivals) ring(arrival.position()).forEach(chunk -> arrival.level().getChunk(chunk.x, chunk.z));
        if (!RealmService.send(targets, seconds)) return false;
        for (var arrival : arrivals) awaitTicking(arrival.level(), arrival.position());
        return true;
    }

    private static void awaitTicking(ServerLevel level, Vec3 at) {
        long end = System.nanoTime() + ARENA_NANOS;
        while (ring(at).anyMatch(chunk -> !level.isPositionEntityTicking(chunk.getWorldPosition()))) {
            if (System.nanoTime() > end) throw new GameTestAssertException("The arena at " + at + " does not tick");
            if (!level.getChunkSource().pollTask()) LockSupport.parkNanos(IDLE_NANOS);
        }
    }

    /**
     * Loads the arena the caster's next cast or send reserves, as far as anything it pulls can arrive: the cast takes
     * every living entity within its pull radius, including what other tests left in the shared level. A real cast gets
     * its arrival chunks from the arena ticket over its own ticks, but a game test server ticks without waiting, so
     * those ticks pass in a few milliseconds. Call it in the same tick as the cast, before the arena is allocated.
     */
    public static void warmNextCast(ServerPlayer caster) {
        ServerLevel realm = caster.server.getLevel(TwohRealm.DIMENSION);
        Vec3 centre = RealmService.nextArenaCentre(caster.server);
        if (realm == null || centre == null) return;
        double reach = TwohRealm.settings().withRadius(RealmRadius.resolve(caster)).pullRadius();
        ChunkPos middle = new ChunkPos(BlockPos.containing(centre));
        int chunks = Mth.ceil(reach / 16.0) + 1;
        for (int x = middle.x - chunks; x <= middle.x + chunks; x++) {
            for (int z = middle.z - chunks; z <= middle.z + chunks; z++) {
                realm.getChunk(x, z);
            }
        }
    }

    /**
     * Runs a wait condition that a cold chunk preparation has to satisfy. A live server spends the rest of every tick
     * running the chunk tasks that are due; a game test server does not wait for the next tick, so the preparation
     * would give up after a few milliseconds. A failed attempt therefore runs those tasks for a tick's worth of time.
     */
    public static void awaitPaced(ServerLevel level, Runnable condition) {
        try {
            condition.run();
        } catch (GameTestAssertException failure) {
            runDueTasks(level, TICK_NANOS);
            throw failure;
        }
    }

    /**
     * The same for a wait that a test counts in the ticks it samples itself, which have no failed attempt to pace. Each
     * call is one tick of the wait: it runs the due tasks for a tick's worth of time, and for longer the longer the
     * wait has lasted (a third of it), so that a machine too busy to finish its chunk work in the ticks the cast waits for
     * is waited out in real time, while the ticks the cast counts against its own limit stay the same.
     */
    public static final class Pacer {
        private final ServerLevel level;
        private boolean waiting;
        private long started;

        public Pacer(ServerLevel level) {
            this.level = level;
        }

        public void waitATick() {
            long now = System.nanoTime();
            if (!waiting) {
                waiting = true;
                started = now;
            }
            runDueTasks(level, Math.min(MAX_PACE_NANOS, Math.max(TICK_NANOS, (now - started) / 3)));
        }
    }

    /**
     * One tick of a wait a test counts itself, a fixed number of ticks: runs the due chunk tasks for a tick's worth of
     * time, as a live server spends the rest of each tick, so those ticks keep their real length on a busy machine.
     * Unlike {@link Pacer} it does not grow the longer the wait lasts.
     */
    public static void paceTick(ServerLevel level) {
        runDueTasks(level, TICK_NANOS);
    }

    /**
     * One tick of a wait for chunks that nothing but a cast's own tickets loads. The server thread takes in one chunk after
     * the other, and those that an arena still loads after its end stand before them. The tick lasts as long as anything
     * comes in, so the cast, which counts ticks, gives up only when nothing does any more.
     */
    public static void waitWhileChunksComeIn(ServerLevel... levels) {
        long last = System.nanoTime();
        while (System.nanoTime() - last < MAX_PACE_NANOS) {
            boolean came = false;
            for (ServerLevel level : levels) came |= level.getChunkSource().pollTask();
            if (came) last = System.nanoTime();
            else LockSupport.parkNanos(IDLE_NANOS);
        }
    }

    private static void runDueTasks(ServerLevel level, long nanos) {
        var chunks = level.getChunkSource();
        long end = System.nanoTime() + nanos;
        while (System.nanoTime() < end) {
            if (!chunks.pollTask()) LockSupport.parkNanos(IDLE_NANOS);
        }
    }

    private static Stream<ChunkPos> ring(Vec3 at) {
        return ChunkPos.rangeClosed(new ChunkPos(BlockPos.containing(at)), 1);
    }
}
