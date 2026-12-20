package rotp.core.subsystems.soul.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulDescentLook;

import net.minecraft.client.Camera;

/**
 * The pixel look's light threads (SoulAscensionFx.drawLight) as drawn: at every frame of an ascension, under an open sky
 * and under a ceiling the soul rises through, and of a descent, each keeps at least a block from the axis that the soul's
 * own eyes rise up (a descent's body looks out from the same axis); where a thread hangs depends on the soul alone, the
 * same for every viewer. The small crown under a low ceiling, which hangs its one thread on the axis, is not measured.
 */
public final class SoulThreadClearanceSmokeTest {
	private static final double CLEARANCE = 1.0;
	// the soul is 1.8 blocks tall (ModEntityTypes), so its eyes are never higher over its feet; nor are a body's
	private static final double HEAD = 1.8;
	private static final float EYE = 1.62F;
	private static final Camera CAMERA = new Camera();
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulThreadClearanceSmokeTest() {}

	public static void run() {
		FAULTS.clear();
		Nearest nearest = new Nearest(SoulAscensionLook.filaments());
		for (int life : new int[] {100, 200, 300, 600, 1200}) {
			ascension(SoulAscensionLook.site(Double.POSITIVE_INFINITY, life, false, 1.0F), life, "open sky", nearest);
		}
		for (double ceiling : new double[] {6.0, 15.0}) {
			Site site = SoulAscensionLook.site(ceiling, 600, false, 1.0F);
			check(site.mode() == Mode.UNDER_CEILING, "a ceiling " + ceiling + " blocks up is " + site.mode());
			ascension(site, 600, "a ceiling " + ceiling + " blocks up", nearest);
		}
		for (int ticks : new int[] {30, 50, 100}) {
			descent(SoulAscensionLook.site(Double.POSITIVE_INFINITY, 200, false, 1.0F), ticks, "open sky", nearest);
			descent(SoulAscensionLook.site(6.0, 200, false, 1.0F), ticks, "a ceiling 6.0 blocks up", nearest);
		}
		for (int i = 0; i < nearest.away.length; i++) {
			check(nearest.where[i] != null, "thread " + i + " is never drawn");
			check(nearest.away[i] >= CLEARANCE, "thread " + i + " passes " + String.format(Locale.ROOT, "%.3f", nearest.away[i])
					+ " blocks from the soul's own eyes (" + nearest.where[i] + "); at least a block");
		}
		sameForEveryViewer();
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("Soul light threads: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) {
		run();
		System.out.println("Soul light threads: clear of the soul's own view in every frame, the same for every viewer");
	}

	private static void ascension(Site site, int life, String label, Nearest nearest) {
		double highest = SoulAscensionLook.RISE_PER_TICK * life + HEAD;
		for (int age = 0; age < life; age++) {
			SoulAscensionFx.Frame frame = SoulAscensionFx.ascension(age, life - age, site, 0.0F);
			Vector3f eye = new Vector3f(0.0F, (float) (SoulAscensionLook.RISE_PER_TICK * age) + EYE, 0.0F);
			for (int i = 0; i < frame.filamentReach().length; i++) {
				nearest.offer(i, thread(frame, i, site, eye), highest,
						String.format(Locale.ROOT, "%s, a life of %d ticks at tick %d", label, life, age));
			}
		}
	}

	private static void descent(Site site, int ticks, String label, Nearest nearest) {
		Vector3f eye = new Vector3f(0.0F, EYE, 0.0F);
		for (float tick = 0.0F; !SoulDescentLook.over(tick, ticks); tick += 0.5F) {
			SoulAscensionFx.Frame frame = SoulDescentFx.frame(tick, ticks, site, 0.0F);
			for (int i = 0; i < frame.filamentReach().length; i++) {
				nearest.offer(i, thread(frame, i, site, eye), HEAD,
						String.format(Locale.ROOT, "a descent of %d ticks under %s at tick %.1f", ticks, label, tick));
			}
		}
	}

	private static void sameForEveryViewer() {
		Site site = SoulAscensionLook.site(Double.POSITIVE_INFINITY, 300, false, 1.0F);
		SoulAscensionFx.Frame frame = SoulAscensionFx.ascension(150.0F, 150.0F, site, 0.0F);
		Vector3f[] views = {new Vector3f(0.0F, 7.62F, 0.0F), new Vector3f(0.0F, 2.0F, 12.0F),
				new Vector3f(-6.0F, 30.0F, 4.0F)};
		for (int i = 0; i < frame.filamentReach().length; i++) {
			double[] own = thread(frame, i, site, views[0]);
			check(own != null, "thread " + i + " is not drawn in the middle of a 300-tick life");
			for (int v = 1; v < views.length && own != null; v++) {
				double[] other = thread(frame, i, site, views[v]);
				boolean same = other != null;
				for (int k = 0; same && k < own.length; k++) {
					same = Math.abs(own[k] - other[k]) < 1.0E-4;
				}
				check(same, "thread " + i + " hangs at " + Arrays.toString(own) + " in the soul's own view and at "
						+ Arrays.toString(other) + " seen from " + views[v] + "; the same for every viewer");
			}
		}
	}

	/** Thread {@code index} of the frame as drawn, its centre line from top to foot; null when it is not drawn. */
	private static double[] thread(SoulAscensionFx.Frame frame, int index, Site site, Vector3f view) {
		float[] alpha = new float[frame.filamentAlpha().length];
		alpha[index] = 1.0F;
		// the thread alone, at full opacity: no light, no veil, no other thread
		SoulAscensionFx.Frame alone = new SoulAscensionFx.Frame(frame.age(), frame.resolveUp(), frame.domeFade(),
				frame.domeScale(), frame.spread(), frame.curtainFade(), frame.wispAlpha(), frame.wispRise(), 0.0F,
				frame.sourceScale(), 0.0F, frame.filamentReach(), alpha, frame.filamentFrame(), frame.cloudTint(),
				frame.beamTint(), frame.brightness());
		SoulAscensionFx.Scene scene = SoulAscensionFx.Scene.of(alone, site, SoulAscensionLook.layout(Lod.NEAR, false), 0.0F,
				(float) site.cloudHeight(), view, true, CAMERA);
		Recorder recorder = new Recorder();
		SoulAscensionFx.drawLight(new SoulAscensionFx.Quads(recorder, new PoseStack().last(), CAMERA, true), scene);
		List<float[]> corners = recorder.corners;
		if (corners.isEmpty()) {
			return null;
		}
		if (corners.size() != 4) {
			check(false, "thread " + index + " is drawn in " + corners.size() + " corners; one quad");
			return null;
		}
		// corners: foot - side, foot + side, top + side, top - side
		float[] footA = corners.get(0);
		float[] footB = corners.get(1);
		float[] topA = corners.get(2);
		float[] topB = corners.get(3);
		return new double[] {(topA[0] + topB[0]) * 0.5, (topA[1] + topB[1]) * 0.5, (topA[2] + topB[2]) * 0.5,
				(footA[0] + footB[0]) * 0.5, (footA[1] + footB[1]) * 0.5, (footA[2] + footB[2]) * 0.5};
	}

	/**
	 * The distance from the line, top to foot, to the axis from the ground up to {@code highest}. Its square is convex
	 * along the line, so a ternary search finds the least.
	 */
	private static double fromAxis(double[] line, double highest) {
		double low = 0.0;
		double high = 1.0;
		for (int step = 0; step < 100; step++) {
			double a = low + (high - low) / 3.0;
			double b = high - (high - low) / 3.0;
			if (squaredFromAxis(line, a, highest) <= squaredFromAxis(line, b, highest)) {
				high = b;
			}
			else {
				low = a;
			}
		}
		return Math.sqrt(squaredFromAxis(line, (low + high) * 0.5, highest));
	}

	private static double squaredFromAxis(double[] line, double s, double highest) {
		double x = line[0] + (line[3] - line[0]) * s;
		double y = line[1] + (line[4] - line[1]) * s;
		double z = line[2] + (line[5] - line[2]) * s;
		double above = y - Math.max(0.0, Math.min(highest, y));
		return x * x + z * z + above * above;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			FAULTS.add(message);
		}
	}

	private static final class Nearest {
		private final double[] away;
		private final String[] where;

		private Nearest(int threads) {
			away = new double[threads];
			where = new String[threads];
			Arrays.fill(away, Double.POSITIVE_INFINITY);
		}

		void offer(int index, double[] line, double highest, String at) {
			if (line == null) {
				return;
			}
			double distance = fromAxis(line, highest);
			if (where[index] == null || distance < away[index]) {
				away[index] = distance;
				where[index] = at;
			}
		}
	}

	/** The position of each corner. */
	private static final class Recorder implements VertexConsumer {
		private final List<float[]> corners = new ArrayList<>();

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			corners.add(new float[] {x, y, z});
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}
	}
}
