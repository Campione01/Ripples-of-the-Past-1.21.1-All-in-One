package rotp.core.client.shader;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

/**
 * Which queued groups are drawn in one scratch pass. A pass costs a clear, a depth seed and two resolves whatever it holds:
 * a cloud of a thousand particles, each a group of its own, took a thousand of them.
 *
 * <p>Groups of a {@link SurfaceCrowd} share a pass as long as no other group lies between them. The scratch blends them in
 * the order their own passes were resolved in, which gives the same colours. Every other group keeps its pass, and a quad
 * mesh is drawn in runs around it, so each particle stays on its side of a Stand within the cloud.
 */
final class SurfacePasses {
	private SurfacePasses() {}

	interface Surface<S> {
		Object groupKey();

		double viewDepth();

		int ownerId();

		/** How many quads of the mesh are each a surface of their own, the farthest first; 0 when it is one surface. */
		int quads();

		double quadDepth(int quad);

		/** The draw of a run of those quads. */
		S quadRun(int first, int count);
	}

	/** @param groups back to front by their first surface; a quad mesh is a group of its own */
	static <S extends Surface<S>> List<List<S>> plan(List<List<S>> groups) {
		if (groups.stream().noneMatch(SurfacePasses::shared)) {
			return groups;
		}
		List<List<S>> whole = new ArrayList<>();
		List<S> clouds = new ArrayList<>();
		for (List<S> group : groups) {
			if (group.getFirst().quads() > 0) {
				clouds.addAll(group);
			}
			else {
				whole.add(group);
			}
		}
		Passes<S> passes = new Passes<>();
		int[] next = new int[clouds.size()];
		for (List<S> group : whole) {
			passes.quadsBehind(group.getFirst(), clouds, next);
			passes.group(group);
		}
		passes.quadsBehind(null, clouds, next);
		return passes.finish();
	}

	private static <S extends Surface<S>> boolean shared(List<S> group) {
		return group.getFirst().groupKey() instanceof SurfaceCrowd;
	}

	private static final class Passes<S extends Surface<S>> {
		private final List<List<S>> passes = new ArrayList<>();
		/** The last pass, while it may take more; null when a group that keeps its own pass came last. */
		@Nullable
		private List<S> open;
		/** The quads being gathered, all of one mesh. */
		@Nullable
		private S cloud;
		private int first;
		private int count;

		/** Adds the quads left that lie behind the limit, or all of them without one, the farthest of all the clouds first. */
		private void quadsBehind(@Nullable S limit, List<S> clouds, int[] next) {
			while (true) {
				int farthest = -1;
				for (int i = 0; i < next.length; i++) {
					if (next[i] < clouds.get(i).quads() && (farthest < 0
							|| clouds.get(i).quadDepth(next[i]) > clouds.get(farthest).quadDepth(next[farthest]))) {
						farthest = i;
					}
				}
				if (farthest < 0) {
					return;
				}
				S mesh = clouds.get(farthest);
				if (limit != null && StandSurfaceDraw.compareBackToFront(mesh.quadDepth(next[farthest]), mesh.ownerId(),
						limit.viewDepth(), limit.ownerId()) >= 0) {
					return;
				}
				if (cloud != mesh) {
					closeRun();
					cloud = mesh;
					first = next[farthest];
				}
				count++;
				next[farthest]++;
			}
		}

		private void group(List<S> group) {
			closeRun();
			if (shared(group)) {
				group.forEach(this::share);
			}
			else {
				open = null;
				passes.add(group);
			}
		}

		private void closeRun() {
			if (cloud != null) {
				share(cloud.quadRun(first, count));
				cloud = null;
				count = 0;
			}
		}

		private void share(S surface) {
			if (open == null) {
				open = new ArrayList<>();
				passes.add(open);
			}
			open.add(surface);
		}

		private List<List<S>> finish() {
			closeRun();
			return passes;
		}
	}
}
