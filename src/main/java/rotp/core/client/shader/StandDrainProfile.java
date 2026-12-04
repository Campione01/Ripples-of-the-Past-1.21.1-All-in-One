package rotp.core.client.shader;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import rotp.core.api.client.render.EntityPostRenderExtensions;
import rotp.core.core.JojoMod;

/**
 * Opt-in profile of translucent Stand drawing (-Drotp.standDrainProfile=true), to tell where the Stand queue's time goes:
 * per frame, the groups and surface draws the drain resolves and the Stands they belong to, the bodies the pack-lit path
 * draws, the CPU time of both, and the drain's GPU time split by step (GL timestamps, read back a few frames later). Every
 * 600 frames the averages go to the log.
 */
public final class StandDrainProfile {
	public static final boolean ENABLED = Boolean.getBoolean("rotp.standDrainProfile");
	static final int REPORT_FRAMES = 600;
	/** Past this many drains waiting for the GPU, the oldest is read anyway: the read then waits for it. */
	private static final int MAX_PENDING = 64;

	/** The step a timestamp closes: the GPU time since the previous timestamp is that step's. */
	enum Step {
		/** once per drain: state backup, and the Stand target's clear and depth seed when not done earlier in the frame */
		PREPARE,
		/** per group: the scratch target's clear and its depth seed from the world */
		SEED,
		/** per group: its surface draws */
		DRAW,
		/** per group: the two full-screen resolve passes into the Stand target */
		RESOLVE,
		/** once per drain: the state restore after the last group */
		RESTORE,
		/** once per drain: the Stand layer's composite into the world, with its depth copies */
		COMPOSITE
	}

	private static final Stats STATS = new Stats();
	private static final ArrayDeque<Integer> FREE_QUERIES = new ArrayDeque<>();
	private static final ArrayDeque<Drain> PENDING = new ArrayDeque<>();
	private static Drain current;

	private StandDrainProfile() {}

	public static void beginDrain() {
		if (!ENABLED || current != null) {
			return;
		}
		RenderSystem.assertOnRenderThread();
		poll();
		current = new Drain(EntityPostRenderExtensions.currentFrameId(), System.nanoTime());
		current.timestamp(null);
	}

	public static void mark(Step step) {
		if (current != null) {
			current.timestamp(step);
		}
	}

	/** @param areaShare the share of the targets the group's passes cover; 0 for a group skipped as off screen */
	public static void group(int draws, int ownerId, double areaShare) {
		if (current != null) {
			current.groups++;
			current.draws += draws;
			current.owners.add(ownerId);
			current.area += areaShare;
			if (areaShare <= 0.0) {
				current.skipped++;
			}
		}
	}

	public static void endDrain() {
		Drain drain = current;
		if (drain == null) {
			return;
		}
		current = null;
		STATS.drain(drain.frame, drain.groups, drain.draws, drain.owners.size(), drain.area, drain.skipped,
				System.nanoTime() - drain.cpuStart);
		PENDING.add(drain);
		reportIfDue();
	}

	/** @param cpuStart System.nanoTime() when the lit body's draw began */
	public static void litDraw(long cpuStart) {
		if (ENABLED) {
			STATS.litDraw(EntityPostRenderExtensions.currentFrameId(), System.nanoTime() - cpuStart);
			reportIfDue();
		}
	}

	private static void reportIfDue() {
		if (STATS.due()) {
			JojoMod.getLogger().info(STATS.report(Minecraft.getInstance().getFps()));
		}
	}

	private static void poll() {
		while (!PENDING.isEmpty()) {
			Drain drain = PENDING.peek();
			int last = drain.queries.get(drain.queries.size() - 1);
			if (PENDING.size() <= MAX_PENDING && GL15.glGetQueryObjecti(last, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) {
				return;
			}
			PENDING.poll();
			long[] times = new long[drain.queries.size()];
			for (int i = 0; i < times.length; i++) {
				int query = drain.queries.get(i);
				times[i] = GL33.glGetQueryObjecti64(query, GL15.GL_QUERY_RESULT);
				FREE_QUERIES.push(query);
			}
			STATS.gpu(drain.steps, times);
		}
	}

	private static final class Drain {
		private final long frame;
		private final long cpuStart;
		private final List<Integer> queries = new ArrayList<>();
		private final List<Step> steps = new ArrayList<>();
		private final Set<Integer> owners = new HashSet<>();
		private int groups;
		private int draws;
		private double area;
		private int skipped;

		private Drain(long frame, long cpuStart) {
			this.frame = frame;
			this.cpuStart = cpuStart;
		}

		private void timestamp(Step step) {
			int query = FREE_QUERIES.isEmpty() ? GL15.glGenQueries() : FREE_QUERIES.pop();
			GL33.glQueryCounter(query, GL33.GL_TIMESTAMP);
			queries.add(query);
			steps.add(step);
		}
	}

	/** The sums behind one report. */
	static final class Stats {
		private long frame = Long.MIN_VALUE;
		private int frames;
		private int drains;
		private long groups;
		private long draws;
		private long owners;
		private int frameGroups;
		private int maxGroups;
		private double area;
		private long skipped;
		private long drainCpuNanos;
		private long litDraws;
		private long litCpuNanos;
		private int gpuDrains;
		private final long[] gpuNanos = new long[Step.values().length];

		private void frame(long frameId) {
			if (frameId != frame) {
				frame = frameId;
				frames++;
				frameGroups = 0;
			}
		}

		void drain(long frameId, int drainGroups, int drainDraws, int drainOwners, double drainArea, int drainSkipped,
				long cpuNanos) {
			frame(frameId);
			drains++;
			groups += drainGroups;
			draws += drainDraws;
			owners += drainOwners;
			area += drainArea;
			skipped += drainSkipped;
			frameGroups += drainGroups;
			maxGroups = Math.max(maxGroups, frameGroups);
			drainCpuNanos += cpuNanos;
		}

		void litDraw(long frameId, long cpuNanos) {
			frame(frameId);
			litDraws++;
			litCpuNanos += cpuNanos;
		}

		/** The first timestamp opens the drain (its step is null); each later one closes its step. */
		void gpu(List<Step> steps, long[] timestamps) {
			for (int i = 1; i < timestamps.length; i++) {
				gpuNanos[steps.get(i).ordinal()] += Math.max(0L, timestamps[i] - timestamps[i - 1]);
			}
			gpuDrains++;
		}

		boolean due() {
			return frames >= REPORT_FRAMES;
		}

		String report(int fps) {
			double perFrame = 1.0 / Math.max(1, frames);
			double perGpuDrain = 1.0e-6 / Math.max(1, gpuDrains);
			String text = String.format(Locale.ROOT,
					"Stand drain profile over %d frames: per frame %.2f drains, %.2f groups (max %d, %.2f skipped off screen, "
							+ "%.1f%% of the target each), %.2f surface draws, %.2f lit draws; %.2f Stands per drain; "
							+ "CPU ms per frame: drain %.4f, lit %.4f; "
							+ "GPU ms per drain (%d read): prepare %.4f, seed %.4f, draw %.4f, resolve %.4f, restore %.4f, "
							+ "composite %.4f; client fps %d",
					frames, drains * perFrame, groups * perFrame, maxGroups, skipped * perFrame,
					100.0 * area / Math.max(1L, groups), draws * perFrame, litDraws * perFrame,
					owners / (double) Math.max(1, drains), drainCpuNanos * 1.0e-6 * perFrame, litCpuNanos * 1.0e-6 * perFrame,
					gpuDrains, gpuNanos[Step.PREPARE.ordinal()] * perGpuDrain, gpuNanos[Step.SEED.ordinal()] * perGpuDrain,
					gpuNanos[Step.DRAW.ordinal()] * perGpuDrain, gpuNanos[Step.RESOLVE.ordinal()] * perGpuDrain,
					gpuNanos[Step.RESTORE.ordinal()] * perGpuDrain, gpuNanos[Step.COMPOSITE.ordinal()] * perGpuDrain, fps);
			reset();
			return text;
		}

		private void reset() {
			frame = Long.MIN_VALUE;
			frames = 0;
			drains = 0;
			groups = 0;
			draws = 0;
			owners = 0;
			frameGroups = 0;
			maxGroups = 0;
			area = 0;
			skipped = 0;
			drainCpuNanos = 0;
			litDraws = 0;
			litCpuNanos = 0;
			gpuDrains = 0;
			java.util.Arrays.fill(gpuNanos, 0L);
		}
	}
}
