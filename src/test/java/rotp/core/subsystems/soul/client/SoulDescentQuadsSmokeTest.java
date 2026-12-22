package rotp.core.subsystems.soul.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;

import net.minecraft.client.Camera;

/**
 * A soul's descent keeps the clouds and light it had before the ascension slanted (12-21): every vertex its parts put
 * down (SoulAscensionFx.drawLight, drawCloudGlow, drawClouds), summed over the frames of a descent, near and far, on the
 * axis and off it, in the open and under a low ceiling, against the sums drawn by the code before the slant.
 */
public final class SoulDescentQuadsSmokeTest {
	private static final int TICKS = 50;
	private static final float[] FRAMES = {5.0F, 12.0F, 25.0F, 47.0F, 50.0F, 60.0F};
	private static final Vector3f[] VIEWS = {new Vector3f(0.0F, 1.62F, 12.0F), new Vector3f(-7.0F, 6.0F, 3.0F),
			new Vector3f(1.0F, 1.62F, -1.5F), new Vector3f(0.01F, 1.62F, 0.0F)};
	// for each site and part: vertices, then the sums of x, y, z, u, v, alpha, each vertex weighed by its place
	private static final double[][] BEFORE = {
			{2096.0D, -695.2475D, 49212.2020D, -431.7328D, 2916.3437D, 1550.1034D, 2782.3373D},
			{1408.0D, 48.6454D, 38447.9461D, -99.5220D, 1770.2031D, 2835.8205D, 1219.0765D},
			{3520.0D, 41.2531D, 103707.0155D, -244.2763D, 4233.5156D, 6998.6156D, 5593.8627D},
			{2096.0D, -642.9585D, 35870.9451D, -439.4102D, 2916.3437D, 1550.1034D, 3026.2216D},
			{1408.0D, 48.6454D, 27735.5555D, -99.5220D, 1770.2031D, 2835.8205D, 1219.0765D},
			{3520.0D, 41.2531D, 73980.4186D, -244.2763D, 4233.5156D, 6998.6156D, 4703.2020D},
			{1056.0D, 71.5636D, 9931.2917D, -52.7679D, 1078.0469D, 602.9581D, 1907.7275D},
			{640.0D, 0.1995D, 5322.3476D, -2.0880D, 828.0625D, 1208.7313D, 585.9314D},
			{1920.0D, -7.2213D, 16251.6978D, -2.6384D, 2526.1250D, 3560.1625D, 3192.5157D}};
	// a hundredth of a block off one filament moves a sum by about 10; doubles in place of floats move it by 0.02
	private static final double EPSILON = 5.0E-2D;

	private SoulDescentQuadsSmokeTest() {}

	public static void run() {
		List<double[]> drawn = new ArrayList<>();
		for (Site site : new Site[] {SoulAscensionLook.site(Double.POSITIVE_INFINITY, false, 1.0F),
				SoulAscensionLook.site(8.0D, false, 0.0F), SoulAscensionLook.site(3.0D, true, 1.0F)}) {
			for (int part = 0; part < 3; part++) {
				Sums sums = new Sums();
				for (float tick : FRAMES) {
					for (Vector3f view : VIEWS) {
						for (Lod lod : Lod.values()) {
							draw(sums, part, site, tick, view, lod, false);
						}
						draw(sums, part, site, tick, view, Lod.NEAR, true);
					}
				}
				drawn.add(sums.values());
			}
		}
		boolean same = drawn.size() == BEFORE.length;
		for (int i = 0; same && i < drawn.size(); i++) {
			for (int k = 0; k < drawn.get(i).length; k++) {
				same &= Math.abs(drawn.get(i)[k] - BEFORE[i][k]) <= EPSILON;
			}
		}
		if (!same) {
			throw new AssertionError("A soul's descent does not draw the clouds and light it had: "
					+ Arrays.deepToString(drawn.toArray()) + "; before " + Arrays.deepToString(BEFORE));
		}
	}

	public static void main(String[] args) {
		run();
		System.out.println("Soul descent: its clouds' and light's quads as before the ascension slanted");
	}

	private static void draw(Sums sums, int part, Site site, float tick, Vector3f view, Lod lod, boolean ownView) {
		Camera camera = new Camera();
		float axisDistance = (float) Math.sqrt(view.x * view.x + view.z * view.z);
		SoulAscensionFx.Scene scene = SoulAscensionFx.Scene.of(SoulDescentFx.frame(tick, TICKS, site, axisDistance), site,
				SoulAscensionLook.layout(lod, site.mode() == Mode.LOW_CEILING), 0.0F, (float) site.cloudHeight(), view,
				ownView, camera);
		SoulAscensionFx.Quads quads = new SoulAscensionFx.Quads(sums, new PoseStack().last(), camera, part < 2);
		if (part == 0) {
			SoulAscensionFx.drawLight(quads, scene);
			SoulAscensionFx.drawGlow(quads, scene, 4.0F, 0.7F);
		}
		else if (part == 1) {
			SoulAscensionFx.drawCloudGlow(quads, scene);
		}
		else {
			SoulAscensionFx.drawClouds(quads, scene);
		}
	}

	private static final class Sums implements VertexConsumer {
		private final double[] sums = new double[6];
		private int vertices;
		private double weight;

		double[] values() {
			return new double[] {vertices, sums[0], sums[1], sums[2], sums[3], sums[4], sums[5]};
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			// corners and quads weigh apart, so that none stands in for another
			weight = 1.0D + (vertices % 4) * 0.25D + (vertices / 4 % 29) * 0.125D;
			vertices++;
			sums[0] += weight * x;
			sums[1] += weight * y;
			sums[2] += weight * z;
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			sums[5] += weight * alpha / 255.0D;
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			sums[3] += weight * u;
			sums[4] += weight * v;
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
