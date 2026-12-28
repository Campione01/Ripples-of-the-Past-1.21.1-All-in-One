package rotp.core.subsystems.soul.client;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulAscensionLook.Tint;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulDescentLook;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;

/**
 * The light the pixel clouds give off as they fade (SoulAscensionFx.drawCloudGlow), as drawn: none from clouds at full
 * strength; as the dome forms, its ten sheets and the two strands, each as bright as the cloud has lost in opacity, in
 * the sky light's colour (warm at night, premultiplied); in the dissolve the dome and the curtains; the strands left
 * out in the dying player's own view; a descent's crown the same as it thins out after the landing, its curtains halved
 * in its player's own view. The clouds' own matter keeps its opacity and colour.
 */
public final class SoulCloudGlowSmokeTest {
	// vertex colours go through bytes
	private static final float EPSILON = 0.006F;
	private static final float AT = 12.0F;
	private static final int LIFE = 200;
	private static final float WAY = 25.0F;
	private static final int STRAND_LENGTHS = 16;
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulCloudGlowSmokeTest() {}

	public static void run() {
		FAULTS.clear();
		Site day = SoulAscensionLook.site(Double.POSITIVE_INFINITY, false, 1.0F);
		Site night = SoulAscensionLook.site(Double.POSITIVE_INFINITY, false, 0.0F);

		Recorder rest = ascension(100, night, false, true);
		check(rest.quads() == 0, "clouds at rest give off light in " + rest.quads() + " quads; none");

		float dome = SoulAscensionLook.cloudGlow(SoulAscensionLook.domeFade(8.0F, 192.0F));
		float strands = SoulAscensionLook.cloudGlow(SoulAscensionLook.wispAlpha(8.0F));
		Recorder forming = ascension(8, night, false, true);
		check(forming.quads() == 10 + STRAND_LENGTHS && forming.count(SoulAscensionLook.INNER_CLOUD_ALPHA * dome) == 5
				&& forming.count(SoulAscensionLook.OUTER_CLOUD_ALPHA * dome) == 5
				&& forming.count(strands) == STRAND_LENGTHS,
				"the forming dome at night gives off light in quads of " + forming.alphas() + "; expected five of "
						+ SoulAscensionLook.INNER_CLOUD_ALPHA * dome + ", five of " + SoulAscensionLook.OUTER_CLOUD_ALPHA * dome
						+ " and " + STRAND_LENGTHS + " of " + strands);
		check(forming.tinted(SoulAscensionLook.NIGHT_BEAM_TINT, true),
				"the forming dome's light at night is " + forming.colours() + "; the sky light's warm gold, premultiplied");
		Recorder matter = ascension(8, night, false, false);
		check(matter.count(SoulAscensionLook.INNER_CLOUD_ALPHA * SoulAscensionLook.domeFade(8.0F, 192.0F)
				* SoulAscensionLook.cloudNightFactor(night)) == 5 && matter.tinted(SoulAscensionLook.NIGHT_CLOUD_TINT, false),
				"the forming dome's matter at night is " + matter.alphas() + " in " + matter.colours()
						+ "; the dome's opacity, thinned by the night, in the clouds' night gold");

		float thinning = SoulAscensionLook.cloudGlow(SoulAscensionLook.domeFade(190.0F, 10.0F));
		float curtain = SoulAscensionLook.CURTAIN_ALPHA * SoulAscensionLook.cloudGlow(
				SoulAscensionLook.curtainFade(190.0F, 10.0F));
		Recorder dissolving = ascension(190, day, false, true);
		check(dissolving.quads() == 14 && dissolving.count(SoulAscensionLook.INNER_CLOUD_ALPHA * thinning) == 5
				&& dissolving.count(curtain) == 4 && dissolving.tinted(Tint.WHITE, true),
				"the dissolving clouds by day give off light in quads of " + dissolving.alphas() + " in "
						+ dissolving.colours() + "; expected ten for the dome, four of " + curtain + ", white");
		Recorder own = ascension(20, day, true, true);
		check(own.quads() == 10, "in the dying player's own view the clouds give off light in " + own.quads()
				+ " quads as the dome forms; expected the dome's ten, no strands");

		float landed = SoulAscensionLook.cloudGlow(SoulDescentLook.domeFade(60.0F, 50));
		Recorder descent = draw(SoulDescentFx.frame(60.0F, 50, night, AT), night, false, true);
		check(landed > 0.4F && descent.count(SoulAscensionLook.INNER_CLOUD_ALPHA * landed) == 5
				&& descent.count(SoulAscensionLook.OUTER_CLOUD_ALPHA * landed) == 5,
				"a descent's crown thinning out after the landing gives off light in quads of " + descent.alphas()
						+ "; expected the dome's ten at " + landed + " of their opacity");
		float ownCurtain = 0.5F * SoulAscensionLook.CURTAIN_ALPHA * SoulAscensionLook.cloudGlow(
				SoulDescentLook.curtainFade(60.0F, 50));
		Recorder ownDescent = draw(SoulDescentFx.frame(60.0F, 50, day, 0.0F), day, true, true);
		check(ownDescent.count(ownCurtain) == 4, "in a descent's own view the clouds give off light in quads of "
				+ ownDescent.alphas() + "; expected the curtains halved, four of " + ownCurtain);
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("Soul clouds' glow: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) {
		run();
		System.out.println("Soul clouds' glow: at rest, forming, dissolving, own view and descent checked");
	}

	// a soul's frame, from its own eyes or from the ground ahead of its path, where no wall of cloud stands between
	private static Recorder ascension(int age, Site site, boolean ownView, boolean glow) {
		SoulAscensionMotion.Span span = SoulAscensionMotion.span(LIFE);
		Vec3 soul = SoulAscensionMotion.offset(age, LIFE, WAY, 1.0F);
		Vec3 eye = ownView ? soul.add(0.0D, 1.53D, 0.0D)
				: SoulAscensionMotion.heading(WAY).scale(span.crownOut() + AT).add(0.0D, 1.62D, 0.0D);
		SoulAscensionFx.Way way = new SoulAscensionFx.Way(soul.reverse(), WAY, 1.0F, span, span.crownUp());
		Vector3f view = eye.subtract(soul).toVector3f();
		return draw(SoulAscensionFx.Scene.ascending(
				SoulAscensionFx.ascension(age, LIFE - age, site, way.axisDistance(view)), site,
				SoulAscensionLook.layout(Lod.NEAR, false), way, view, ownView), new Camera(), glow);
	}

	private static Recorder draw(SoulAscensionFx.Frame frame, Site site, boolean ownView, boolean glow) {
		Camera camera = new Camera();
		Vector3f view = ownView ? new Vector3f(0.0F, 1.0F, 0.0F) : new Vector3f(0.0F, -1.0F, AT);
		return draw(SoulAscensionFx.Scene.of(frame, site, SoulAscensionLook.layout(Lod.NEAR, false), 0.0F,
				(float) site.cloudHeight(), view, ownView, camera), camera, glow);
	}

	private static Recorder draw(SoulAscensionFx.Scene scene, Camera camera, boolean glow) {
		Recorder recorder = new Recorder();
		SoulAscensionFx.Quads quads = new SoulAscensionFx.Quads(recorder, new PoseStack().last(), camera, glow);
		if (glow) {
			SoulAscensionFx.drawCloudGlow(quads, scene);
		}
		else {
			SoulAscensionFx.drawClouds(quads, scene);
		}
		return recorder;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			FAULTS.add(message);
		}
	}

	/** The colour (0-255) of each vertex. */
	private static final class Recorder implements VertexConsumer {
		private final List<int[]> colours = new ArrayList<>();

		int quads() {
			return colours.size() / 4;
		}

		int count(float alpha) {
			int n = 0;
			for (int i = 0; i < colours.size(); i += 4) {
				n += Math.abs(colours.get(i)[3] / 255.0F - alpha) <= EPSILON ? 1 : 0;
			}
			return n;
		}

		boolean tinted(Tint tint, boolean premultiplied) {
			for (int[] colour : colours) {
				float weight = premultiplied ? colour[3] / 255.0F : 1.0F;
				if (Math.abs(colour[0] / 255.0F - tint.r() * weight) > EPSILON
						|| Math.abs(colour[1] / 255.0F - tint.g() * weight) > EPSILON
						|| Math.abs(colour[2] / 255.0F - tint.b() * weight) > EPSILON) {
					return false;
				}
			}
			return !colours.isEmpty();
		}

		List<String> alphas() {
			List<String> alphas = new ArrayList<>();
			for (int i = 0; i < colours.size(); i += 4) {
				alphas.add(String.format("%.3f", colours.get(i)[3] / 255.0F));
			}
			return alphas;
		}

		List<String> colours() {
			List<String> out = new ArrayList<>();
			for (int i = 0; i < colours.size() && out.size() < 3; i += 4) {
				int[] c = colours.get(i);
				out.add(c[0] + "," + c[1] + "," + c[2] + "," + c[3]);
			}
			return out;
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			colours.add(new int[] {red, green, blue, alpha});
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
