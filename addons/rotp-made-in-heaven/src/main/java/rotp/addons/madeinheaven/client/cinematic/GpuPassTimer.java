package rotp.addons.madeinheaven.client.cinematic;

import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * How long one of the critical crossing's passes takes on the GPU, for measuring its cost at the owner's resolution:
 * only with the JVM flag -Drotp_mih.gpuTiming=true, otherwise every call returns at once. Timer queries are read a few
 * frames late so that reading never waits for the GPU; every SAMPLES results the average goes to the log.
 */
@OnlyIn(Dist.CLIENT)
public final class GpuPassTimer {
    public static final boolean ENABLED = Boolean.getBoolean("rotp_mih.gpuTiming");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int LAG = 4;
    private static final int SAMPLES = 120;

    private final String name;
    private final int[] queries = new int[LAG];
    private final boolean[] pending = new boolean[LAG];
    private int next;
    private boolean running;
    private long nanos;
    private int samples;

    public GpuPassTimer(String name) {
        this.name = name;
    }

    public void begin() {
        if (!ENABLED || running) {
            return;
        }
        if (queries[0] == 0) {
            GL15C.glGenQueries(queries);
        }
        if (pending[next]) {
            collect(next);
        }
        GL15C.glBeginQuery(GL33C.GL_TIME_ELAPSED, queries[next]);
        running = true;
    }

    public void end() {
        if (!running) {
            return;
        }
        GL15C.glEndQuery(GL33C.GL_TIME_ELAPSED);
        pending[next] = true;
        next = (next + 1) % LAG;
        running = false;
    }

    private void collect(int slot) {
        pending[slot] = false;
        nanos += GL33C.glGetQueryObjecti64(queries[slot], GL15C.GL_QUERY_RESULT);
        if (++samples < SAMPLES) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
            LOGGER.info("GPU pass {}: {} ms on average over {} frames at {}x{}", name,
                    String.format(java.util.Locale.ROOT, "%.3f", nanos / 1.0E6D / samples), samples, viewport.get(2),
                    viewport.get(3));
        }
        nanos = 0L;
        samples = 0;
    }
}
