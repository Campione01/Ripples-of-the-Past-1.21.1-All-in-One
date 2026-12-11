package rotp.addons.twoh.client.realm;

import static org.lwjgl.opengl.GL33C.*;

import java.util.ArrayDeque;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The seamless transfer's cost (ADDENDUM-63 acceptance: 4K under the owner's pack), measured only with
 * {@code -Drotp_twoh.seamlessTiming=true}: GPU time from timestamp queries (no TIME_ELAPSED, which would nest under
 * the debug screen's own) and CPU time, logged every 120 samples. Off, every call returns at once.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenSeamlessTiming {
    static final boolean ON = Boolean.getBoolean("rotp_twoh.seamlessTiming");
    static final HeavenSeamlessTiming TAKE = new HeavenSeamlessTiming("copy");
    static final HeavenSeamlessTiming PAINT = new HeavenSeamlessTiming("reveal pass");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int REPORT = 120;

    private final String what;
    private final ArrayDeque<int[]> pending = new ArrayDeque<>();
    private int[] open;
    private long cpuStart;
    private long cpuSum;
    private long gpuSum;
    private long gpuMax;
    private int samples;

    private HeavenSeamlessTiming(String what) {
        this.what = what;
    }

    void begin() {
        if (!ON) return;
        open = new int[] {glGenQueries(), glGenQueries()};
        glQueryCounter(open[0], GL_TIMESTAMP);
        cpuStart = System.nanoTime();
    }

    void end() {
        if (!ON || open == null) return;
        cpuSum += System.nanoTime() - cpuStart;
        glQueryCounter(open[1], GL_TIMESTAMP);
        pending.add(open);
        open = null;
    }

    private void poll() {
        while (!pending.isEmpty()) {
            int[] q = pending.peek();
            if (glGetQueryObjecti(q[1], GL_QUERY_RESULT_AVAILABLE) == GL_FALSE) return;
            long gpu = glGetQueryObjecti64(q[1], GL_QUERY_RESULT) - glGetQueryObjecti64(q[0], GL_QUERY_RESULT);
            glDeleteQueries(q[0]);
            glDeleteQueries(q[1]);
            pending.poll();
            gpuSum += gpu;
            gpuMax = Math.max(gpuMax, gpu);
            if (++samples == REPORT) {
                LOGGER.info("Heaven seamless timing: {} GPU mean {} ms, max {} ms, CPU mean {} ms over {} frames", what,
                        String.format("%.3f", gpuSum / 1.0E6 / samples), String.format("%.3f", gpuMax / 1.0E6),
                        String.format("%.3f", cpuSum / 1.0E6 / samples), samples);
                samples = 0;
                gpuSum = 0L;
                gpuMax = 0L;
                cpuSum = 0L;
            }
        }
    }

    private void close() {
        for (int[] q : pending) {
            glDeleteQueries(q[0]);
            glDeleteQueries(q[1]);
        }
        pending.clear();
        open = null;
        samples = 0;
        gpuSum = 0L;
        gpuMax = 0L;
        cpuSum = 0L;
    }

    static void pollAll() {
        if (!ON) return;
        TAKE.poll();
        PAINT.poll();
    }

    static void closeAll() {
        if (!ON) return;
        TAKE.close();
        PAINT.close();
    }
}
