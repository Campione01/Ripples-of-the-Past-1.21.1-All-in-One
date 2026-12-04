package rotp.core.client.shader;

import java.util.ArrayDeque;

import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import rotp.core.api.client.render.EntityPostRenderExtensions;
import rotp.core.core.JojoMod;

/**
 * Opt-in GPU timing of a render section (-Drotp.gpuTiming=true), for measuring what a render path costs: each
 * begin/end pair is a GL_TIME_ELAPSED query read back a few frames later; every 600 samples the average per sample and
 * per frame (a section may run several times a frame, once per Stand body or barrage fist), the maximum and the client's
 * frame rate go to the log. Sections must not nest.
 */
public final class GpuSectionTimer {
	public static final boolean ENABLED = Boolean.getBoolean("rotp.gpuTiming");
	private static final int REPORT_SAMPLES = 600;

	private final String name;
	/** query id, frame id */
	private final ArrayDeque<long[]> pending = new ArrayDeque<>();
	private final ArrayDeque<Integer> free = new ArrayDeque<>();
	private int active;
	private long totalNanos;
	private long maxNanos;
	private int samples;
	private int frames;
	private long lastFrame = Long.MIN_VALUE;

	public GpuSectionTimer(String name) {
		this.name = name;
	}

	public void begin() {
		if (!ENABLED || active != 0) {
			return;
		}
		RenderSystem.assertOnRenderThread();
		poll();
		active = free.isEmpty() ? GL15.glGenQueries() : free.pop();
		GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, active);
	}

	public void end() {
		if (!ENABLED || active == 0) {
			return;
		}
		GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
		pending.add(new long[] {active, EntityPostRenderExtensions.currentFrameId()});
		active = 0;
	}

	private void poll() {
		while (!pending.isEmpty()) {
			int query = (int) pending.peek()[0];
			if (GL15.glGetQueryObjecti(query, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) {
				return;
			}
			long frame = pending.poll()[1];
			long nanos = GL33.glGetQueryObjecti64(query, GL15.GL_QUERY_RESULT);
			free.push(query);
			totalNanos += nanos;
			maxNanos = Math.max(maxNanos, nanos);
			if (frame != lastFrame) {
				lastFrame = frame;
				frames++;
			}
			if (++samples >= REPORT_SAMPLES) {
				JojoMod.getLogger().info(
						"GPU section {}: avg {} ms per sample, {} ms per frame ({} samples over {} frames), max {} ms, client fps {}",
						name, String.format("%.4f", totalNanos / 1.0e6 / samples),
						String.format("%.4f", totalNanos / 1.0e6 / Math.max(1, frames)), samples, frames,
						String.format("%.4f", maxNanos / 1.0e6), Minecraft.getInstance().getFps());
				totalNanos = 0;
				maxNanos = 0;
				samples = 0;
				frames = 0;
				lastFrame = Long.MIN_VALUE;
			}
		}
	}
}
