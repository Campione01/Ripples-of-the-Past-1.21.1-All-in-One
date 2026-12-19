package rotp.core.subsystems.soul.client.real;

import static org.lwjgl.opengl.GL33C.*;

import java.util.Arrays;
import java.util.function.Consumer;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The realistic pass's GPU time: a GL_TIMESTAMP at its start and at its end, in a ring of {@link #SLOTS} frames, each
 * read back once the GPU has it (a few frames later) so that the CPU never waits. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class SoulRealTimer {
	static final int SLOTS = 4;

	/** One timed frame: its GPU ms, its frame size and the divisor its volume was marched at. */
	record Sample(float ms, int width, int height, int divisor) {}

	private final int[] queries = new int[2 * SLOTS];
	private final boolean[] issued = new boolean[SLOTS];
	private final int[][] sizes = new int[SLOTS][3];
	private int next;

	boolean made() {
		return queries[0] != 0;
	}

	void make() {
		release();
		glGenQueries(queries);
		next = 0;
	}

	/**
	 * Starts timing a frame; false, with nothing issued, while the slot it would take still waits on the GPU: issued
	 * again, its first frame's time would be lost, and under a GPU that stays behind every frame's would be.
	 */
	boolean begin() {
		if (issued[next]) {
			return false;
		}
		glQueryCounter(queries[2 * next], GL_TIMESTAMP);
		return true;
	}

	void end(int width, int height, int divisor) {
		glQueryCounter(queries[2 * next + 1], GL_TIMESTAMP);
		issued[next] = true;
		sizes[next][0] = width;
		sizes[next][1] = height;
		sizes[next][2] = divisor;
		next = (next + 1) % SLOTS;
	}

	/** Hands over every timed frame the GPU has finished, the oldest first; stops at the first one still pending. */
	void poll(Consumer<Sample> out) {
		if (!made()) {
			return;
		}
		for (int k = 0; k < SLOTS; k++) {
			int slot = (next + k) % SLOTS;
			if (!issued[slot]) {
				continue;
			}
			if (glGetQueryObjecti(queries[2 * slot + 1], GL_QUERY_RESULT_AVAILABLE) == GL_FALSE) {
				return;
			}
			long start = glGetQueryObjecti64(queries[2 * slot], GL_QUERY_RESULT);
			long end = glGetQueryObjecti64(queries[2 * slot + 1], GL_QUERY_RESULT);
			issued[slot] = false;
			out.accept(new Sample(Math.max(0L, end - start) / 1.0E6F, sizes[slot][0], sizes[slot][1], sizes[slot][2]));
		}
	}

	void release() {
		if (queries[0] != 0) {
			glDeleteQueries(queries);
		}
		Arrays.fill(queries, 0);
		Arrays.fill(issued, false);
	}
}
