package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.concurrent.LinkedBlockingQueue;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

/**
 * The one thread that paints the pixel flames. The render thread hands it a job and goes on; what is painted it takes when it
 * is there and shows the last picture until then. Of one job only one is ever on its way ({@link Job#busy}), so the queue
 * holds no old ones. The thread begins with the first job and ends as the world is left. A failure ends it for good, is logged
 * once, and {@link #failed} tells the render thread to draw today's aura instead.
 */
final class PixelWorker {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Something to be painted again and again. All but {@link #paint} is the render thread's. */
    abstract static class Job {
        private volatile boolean busy;
        private volatile boolean painted;
        private volatile boolean dropped;

        /** On the worker thread, between {@link PixelWorker#hand} and the moment {@link #takePainted} is true. */
        abstract void paint(PixelPainter painter);

        /** Nobody wants it any more, for good: if it still waits, it is passed over. */
        final void drop() {
            dropped = true;
        }

        final boolean busy() {
            return busy;
        }

        /** True once after each painting: what {@link #paint} has written is the render thread's again. */
        final boolean takePainted() {
            if (!painted) {
                return false;
            }
            painted = false;
            busy = false;
            return true;
        }
    }

    private final LinkedBlockingQueue<Job> jobs = new LinkedBlockingQueue<>();
    @Nullable private Thread thread;
    private volatile boolean failed;

    boolean failed() {
        return failed;
    }

    /** The job must not be busy. */
    void hand(Job job) {
        if (failed) {
            return;
        }
        if (thread == null) {
            thread = new Thread(this::run, "TWOH pixel flames");
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            thread.start();
        }
        job.busy = true;
        jobs.add(job);
    }

    /** The world is left: the thread ends. Whoever goes on needs new jobs, for the old ones may stay busy. */
    void stop() {
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
        jobs.clear();
    }

    private void run() {
        PixelPainter painter = new PixelPainter();
        try {
            while (!Thread.currentThread().isInterrupted()) {
                Job job = jobs.take();
                if (job.dropped) {
                    continue;
                }
                job.paint(painter);
                job.painted = true;
            }
        } catch (InterruptedException e) {
            // the world was left: nothing more to paint
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            LOGGER.warn("The pixel flames cannot be painted; the aura is drawn as before from now on.", e);
        }
    }
}
