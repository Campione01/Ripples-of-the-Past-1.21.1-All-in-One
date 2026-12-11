package rotp.addons.maidinheaven.ops;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Work MiH leaves for after the current server tick: putting a Stand it summoned away after its show, a dead maid's
 * unclaimed discs, a job change that must not happen inside her brain tick. Empty almost always; the tick listener then
 * returns at once.
 */
public final class MihScheduler {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<Task> TASKS = new ArrayList<>();
    private static long tick;

    private record Task(long dueTick, Runnable work) {}

    private MihScheduler() {}

    /** Runs {@code work} on the server thread at the end of the tick {@code ticks} ticks from now (0: this one). */
    public static void later(int ticks, Runnable work) {
        TASKS.add(new Task(tick + Math.max(0, ticks), work));
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (TASKS.isEmpty()) {
            tick++;
            return;
        }
        List<Task> due = new ArrayList<>();
        for (Iterator<Task> it = TASKS.iterator(); it.hasNext(); ) {
            Task task = it.next();
            if (task.dueTick() <= tick) {
                due.add(task);
                it.remove();
            }
        }
        tick++;
        for (Task task : due) {
            try {
                task.work().run();
            }
            catch (RuntimeException exception) {
                LOGGER.error("A Maid in Heaven task failed", exception);
            }
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        TASKS.clear();
        tick = 0L;
    }
}
