package rotp.core.impl.powers.hamon.sunburst.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.core.impl.powers.hamon.sunburst.client.LightBrush.Cell;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Face;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Site;

/**
 * What a user sees of the light that breaks out of himself while he breathes: beams from below that cross the edge of his
 * view, and those out of his own two arms. Places are in the view: x right, y up, the look towards -z, in blocks.
 */
final class HandLights {
	/** Where from, where to, the openness it comes at, its half width at the start and at the end. */
	private record SideBeam(Vector3f from, Vector3f direction, float opensAt, float startWidth, float endWidth) {
		private static SideBeam of(float x, float y, float z, float dx, float dy, float dz, float opensAt, float startWidth, float endWidth) {
			return new SideBeam(new Vector3f(x, y, z), new Vector3f(dx, dy, dz).normalize(), opensAt, startWidth, endWidth);
		}
	}

	private static final SideBeam[] SIDE_BEAMS = {
			SideBeam.of(-0.75F, -0.55F, -0.55F, -0.9F, 0.9F, -0.9F, 0.20F, 0.022F, 0.40F),
			SideBeam.of(0.85F, -0.45F, -0.60F, 1.0F, 0.55F, -0.8F, 0.34F, 0.030F, 0.55F),
			SideBeam.of(0.25F, -0.80F, -0.55F, 0.35F, 1.3F, -1.6F, 0.52F, 0.012F, 0.20F),
			SideBeam.of(-0.35F, -0.80F, -0.60F, -0.75F, 0.9F, -1.5F, 0.66F, 0.017F, 0.34F),
			SideBeam.of(-1.25F, -0.10F, -0.8F, -0.35F, 0.8F, -1.0F, 0.74F, 0.026F, 0.50F),
			SideBeam.of(1.25F, -0.2F, -0.8F, 0.1F, 0.9F, -1.1F, 0.80F, 0.012F, 0.25F),
			SideBeam.of(0.0F, -0.8F, -0.6F, -0.15F, 1.6F, -1.8F, 0.88F, 0.009F, 0.16F) };

	private HandLights() {}

	/** @param view from the view's own space to the drawn one, in which {@code arms} are */
	static void draw(LightBrush brush, SunburstPlan plan, Limbs arms, Matrix4f view, float openness) {
		for (int k = 0; k < SIDE_BEAMS.length; k++) {
			SideBeam beam = SIDE_BEAMS[k];
			if (openness > beam.opensAt) {
				float grown = 1.0F - (float) Math.exp(-(openness - beam.opensAt) / 0.06F);
				brush.beam(view.transformPosition(new Vector3f(beam.from)), view.transformDirection(new Vector3f(beam.direction)),
						0.2F + 13.0F * grown * grown, beam.startWidth, beam.endWidth, k, false, 0.95F, LightBrush.Ends.FREE);
			}
		}
		for (int q = 0; q < plan.sites.length; q++) {
			Site site = plan.sites[q];
			Face face = site.face();
			// one on top of a shoulder lies behind the eye
			if (openness <= site.opensAt() || site.part() != Part.RIGHT_ARM && site.part() != Part.LEFT_ARM || face.normal().y > 0.5F) {
				continue;
			}
			float grown = 1.0F - (float) Math.exp(-(openness - site.opensAt()) / 0.06F);
			Vector3f from = arms.place(site.part(), new Vector3f(site.place()).fma(-0.2F, face.normal()));
			brush.beam(from, SunburstLights.direction(arms, site.part(), site.place(), face, site.aside(), site.up()),
					0.1F + 11.0F * (float) Math.pow(grown, 2.3), 0.016F * site.thickness(), 0.30F, q, false, 0.95F, LightBrush.Ends.FREE);
			float radius = 0.07F * site.thickness() * (1.0F + CrackPainter.smooth(0.7F, 1.0F, openness));
			brush.glow(Cell.GLARE, from, radius, 0.9F, 0.9F, 0.9F, 0.02F);
		}
	}
}
