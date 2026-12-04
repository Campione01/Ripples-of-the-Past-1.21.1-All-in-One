package rotp.core.client.rendertype;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import com.mojang.blaze3d.vertex.VertexSorting;

import rotp.core.client.shader.SurfaceRange;

/**
 * Which vertices of a Stand's barrage fist batch belong to which fist: a run per stretch of vertices one fist writes, in the
 * order written, counted from the start of the batch's current mesh. A vanilla buffer source draws a batch in several meshes
 * when another material cuts in, so each draw takes the runs written since the previous one.
 */
final class BarrageRanges {
	private record Run(Object groupKey, int first, int count) {}

	private final List<Run> runs = new ArrayList<>();
	private Object writer;
	private Object groupKey;
	private int first;
	private int count;
	private int written;

	/** @return whether the write starts a new run, so the writer must fetch the batch's buffer again */
	boolean begin(Object writer, Object groupKey) {
		if (writer == this.writer) {
			return false;
		}
		closeRun();
		this.writer = Objects.requireNonNull(writer, "writer");
		this.groupKey = Objects.requireNonNull(groupKey, "groupKey");
		first = written;
		return true;
	}

	void count(int vertices) {
		count += vertices;
		written += vertices;
	}

	private void closeRun() {
		if (writer != null && count > 0) {
			runs.add(new Run(groupKey, first, count));
		}
		writer = null;
		groupKey = null;
		count = 0;
	}

	/**
	 * The runs written since the previous take, if they are exactly this mesh's quads; null otherwise. Either way the next
	 * write starts a new run in a new mesh.
	 */
	List<SurfaceRange> take(int vertexCount, boolean quads) {
		closeRun();
		List<Run> session = List.copyOf(runs);
		int total = written;
		runs.clear();
		written = 0;
		if (!quads || session.isEmpty() || total != vertexCount) {
			return null;
		}
		List<SurfaceRange> ranges = new ArrayList<>(session.size());
		for (Run run : session) {
			if (run.first() % 4 != 0 || run.count() % 4 != 0) {
				return null;
			}
			ranges.add(new SurfaceRange(run.groupKey(), run.first(), run.count()));
		}
		return List.copyOf(ranges);
	}

	void reset() {
		runs.clear();
		writer = null;
		groupKey = null;
		count = 0;
		written = 0;
	}

	/**
	 * Sorts the quads of each run apart, as each fist's own mesh was sorted when every fist had its own render type, and keeps
	 * the runs in order: a run's quads stay at its own indices. Each run's sort sees only its own quads in the order written,
	 * so a stable sorting gives what it gave the fist's separate mesh.
	 */
	static VertexSorting withinRanges(List<SurfaceRange> ranges, VertexSorting sorting) {
		Objects.requireNonNull(sorting, "sorting");
		return centroids -> {
			int[] order = new int[centroids.length];
			int at = 0;
			for (SurfaceRange range : ranges) {
				int firstQuad = range.firstVertex() / 4;
				int[] local = sorting.sort(Arrays.copyOfRange(centroids, firstQuad, firstQuad + range.vertexCount() / 4));
				for (int quad : local) {
					order[at++] = firstQuad + quad;
				}
			}
			if (at != order.length) {
				throw new IllegalStateException("barrage ranges cover " + at + " of " + order.length + " quads");
			}
			return order;
		};
	}
}
