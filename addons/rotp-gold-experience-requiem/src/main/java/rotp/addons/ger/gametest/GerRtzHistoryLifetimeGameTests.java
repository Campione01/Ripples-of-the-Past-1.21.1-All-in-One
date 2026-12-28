package rotp.addons.ger.gametest;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.GoldExperienceRequiemGameEvents;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * What Return to Zero keeps of a server must not keep a stopped one alive, and a stopped one gets nothing kept. The tests
 * use a bare server and level (no constructor run), which nothing but that history can reach.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzHistoryLifetimeGameTests {
    private static final int STOP_ID = 77_401;

    private GerRtzHistoryLifetimeGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "ger_rtz_history_stopped_collectable")
    public static void aStoppedServerAndItsLevelAreCollectableAfterTheStopEvenAfterALateWrite(
            GameTestHelper helper) {
        WeakReference<?>[] refs = stopWithLateWrite(helper);
        awaitCollected(refs[0], "The stopped server is still reachable");
        awaitCollected(refs[1], "The stopped server's level is still reachable");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "ger_rtz_history_never_holds_key")
    public static void aHistoryWithATimeStopDoesNotKeepItsServerOrLevelAlive(GameTestHelper helper) {
        WeakReference<?>[] refs = noteATimeStop(helper);
        awaitCollected(refs[0], "A server with a time stop is kept alive by the Return to Zero histories");
        awaitCollected(refs[1], "A level with a time stop is kept alive by the Return to Zero histories");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "ger_rtz_history_stopped_refused")
    public static void theStoppedEventClearsAServerAndAStoppedServerGetsNoHistory(GameTestHelper helper) {
        Bare bare = Bare.of(helper);
        write(bare);
        helper.assertTrue(GerRtzRewindService.hasHistoryForTests(bare.server()),
                "setup: the running server's time stop was not noted");
        bare.stop();
        GoldExperienceRequiemGameEvents.onServerStopped(new ServerStoppedEvent(bare.server()));
        helper.assertTrue(!GerRtzRewindService.hasHistoryForTests(bare.server()),
                "ServerStoppedEvent did not clear the stopped server's history");
        write(bare);
        helper.assertTrue(!GerRtzRewindService.hasHistoryForTests(bare.server()),
                "A stopped server got a new history");
        helper.succeed();
    }

    /** What the history takes note of while no Return to Zero runs. */
    private static void write(Bare bare) {
        GerRtzRewindService.timeStopAdded(bare.level(),
                new TimeStopState.Instance(STOP_ID, 100, 100, new ChunkPos(0, 0), 1, -1, "ger_rtz_history"));
    }

    // The bare server and level live only in this frame, so after it returns only the histories could hold them.
    private static WeakReference<?>[] stopWithLateWrite(GameTestHelper helper) {
        Bare bare = Bare.of(helper);
        write(bare);
        helper.assertTrue(GerRtzRewindService.hasHistoryForTests(bare.server()),
                "setup: no history for the running server");
        // What ServerStoppingEvent does, then the stop, then what can still come during stopServer.
        GerRtzRewindService.clear(bare.server());
        bare.stop();
        write(bare);
        return new WeakReference<?>[] {new WeakReference<>(bare.server()), new WeakReference<>(bare.level())};
    }

    private static WeakReference<?>[] noteATimeStop(GameTestHelper helper) {
        Bare bare = Bare.of(helper);
        write(bare);
        helper.assertTrue(GerRtzRewindService.hasHistoryForTests(bare.server()),
                "setup: the time stop was not noted");
        return new WeakReference<?>[] {new WeakReference<>(bare.server()), new WeakReference<>(bare.level())};
    }

    private static void awaitCollected(WeakReference<?> ref, String message) {
        for (int i = 0; i < 40 && ref.get() != null; i++) {
            System.gc();
            try {
                Thread.sleep(25L);
            }
            catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (ref.get() != null) {
            throw new GameTestAssertException(message);
        }
    }

    /** A server and a level allocated without their constructors: the level answers getServer and dimension. */
    private record Bare(MinecraftServer server, ServerLevel level) {
        private static Bare of(GameTestHelper helper) {
            try {
                Field theUnsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
                theUnsafe.setAccessible(true);
                Object unsafe = theUnsafe.get(null);
                var allocate = unsafe.getClass().getMethod("allocateInstance", Class.class);
                MinecraftServer server = (MinecraftServer) allocate.invoke(
                        unsafe, helper.getLevel().getServer().getClass());
                ServerLevel level = (ServerLevel) allocate.invoke(unsafe, ServerLevel.class);
                set(ServerLevel.class, "server", level, server);
                set(Level.class, "dimension", level, Level.OVERWORLD);
                return new Bare(server, level);
            }
            catch (ReflectiveOperationException exception) {
                throw new AssertionError("setup: could not allocate a bare server and level", exception);
            }
        }

        private void stop() {
            try {
                set(MinecraftServer.class, "stopped", server, true);
            }
            catch (ReflectiveOperationException exception) {
                throw new AssertionError("setup: could not mark the bare server stopped", exception);
            }
            if (!server.isStopped()) {
                throw new GameTestAssertException("setup: the bare server is not stopped");
            }
        }

        private static void set(Class<?> owner, String name, Object target, Object value)
                throws ReflectiveOperationException {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        }
    }
}
