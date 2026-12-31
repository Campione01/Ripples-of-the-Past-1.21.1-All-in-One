package rotp.core.impl.powers.hamon.sunburst.client;

import org.joml.Vector3f;

import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.impl.powers.hamon.sunburst.client.LightBrush.Cell;
import rotp.core.impl.powers.hamon.sunburst.client.LightBrush.Ends;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Corner;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Face;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Site;

import net.minecraft.util.Mth;

/**
 * The light that breaks out of a body, by how far it is burnt open: one straight beam after the other out of holes in the
 * skin, thin ones out of the cracks later, a last surge out of the middle; the flash; needles and threads after it. Sizes are
 * in blocks. The limbs' matrices lead from each part's own space into one whose origin is the eye.
 */
final class SunburstLights {
	private static final float BEAM_BLOCKS = 7.0F;
	private static final int THIN_BEAMS = 24;
	private static final int SURGE_BEAMS = 17;
	private static final float[] SURGE_WIDTHS = { 0.75F, 0.38F, 1.0F, 0.24F, 0.55F };
	private static final float FLASH_BLOCKS = 6.5F;
	private static final int FLASH_RAYS = 14;
	/** Half widths at the end of a ray five blocks long; the middle ones come up oftener. */
	private static final float[] FLASH_RAY_WIDTHS = { 0.05F, 0.11F, 0.20F, 0.20F, 0.36F, 0.36F, 0.50F };
	private static final float GOLDEN_ANGLE = 2.39996F;
	private static final Vector3f MIDDLE = new Vector3f(0.0F, 17.0F, 0.0F);

	private final SunburstPlan plan;
	private final Limbs limbs;
	private final LightBrush brush;

	SunburstLights(SunburstPlan plan, Limbs limbs, LightBrush brush) {
		this.plan = plan;
		this.limbs = limbs;
		this.brush = brush;
	}

	/** One beam as it stands now. {@code id} stays the same from tick to tick. */
	record Beam(int id, Vector3f from, Vector3f direction, float length, float startWidth, float endWidth, int look, boolean wedge,
			float strength) {}

	interface Beams {
		void add(Beam beam);
	}

	/** Highest beam id + 1. */
	static final int BEAM_IDS = 128;

	static Vector3f middle(Limbs limbs) {
		return limbs.place(Part.BODY, MIDDLE);
	}

	/** Where light goes that breaks out at a place of a side of the body, turned aside and upwards from it. */
	static Vector3f direction(Limbs limbs, Part part, Vector3f place, Face face, float aside, float up) {
		return limbs.direction(part, place, new Vector3f(face.normal()).fma(aside, face.across()).fma(-up, face.down()));
	}

	private static float chance(int which, int of) {
		return SunburstPlan.hash(which, of, 0, 31);
	}

	/** The whole body's beams at an openness. */
	void beams(float openness, Beams out) {
		float p = openness;
		float breadth = 1.0F - 0.50F * CrackPainter.smooth(0.76F, 0.86F, p);
		float surge = CrackPainter.smooth(0.92F, 1.0F, p);
		int id = 0;
		for (Site site : plan.sites) {
			for (int strand = 0; strand < site.strands(); strand++, id++) {
				float age = p - site.opensAt() - 0.10F * strand;
				if (age <= 0.0F || surge >= 0.85F) {
					continue;
				}
				float grown = 1.0F - (float) Math.exp(-age / 0.060F);
				Face face = site.face();
				Vector3f from = limbs.place(site.part(), new Vector3f(site.place()).fma(0.8F * strand, face.across()).fma(-0.30F, face.normal()));
				float width = 0.066F * site.thickness() * (0.60F + 0.40F * grown) * (strand > 0 ? 0.55F : 1.0F) * breadth * (1.0F - surge);
				float length = 0.10F + BEAM_BLOCKS * (float) Math.pow(grown, 2.3);
				float opens = 1.0F + (2.6F + 2.2F * CrackPainter.smooth(0.85F, 1.0F, p)) * length / BEAM_BLOCKS;
				out.add(new Beam(id, from,
						direction(limbs, site.part(), site.place(), face, site.aside() + 0.13F * strand, site.up() + 0.07F * strand),
						length, width, width * opens, id, false, 0.8F + 0.2F * grown));
			}
		}
		int thin = (int) (9.0F * CrackPainter.smooth(0.56F, 0.74F, p));
		if (surge < 0.85F) {
			for (int k = 0; k < Math.min(thin, THIN_BEAMS); k++) {
				Corner corner = plan.corners.get((k * 37 + 5) % plan.corners.size());
				float width = Mth.lerp(chance(k, 1), 0.014F, 0.040F) * breadth * (1.0F - surge);
				Vector3f under = under(corner);
				out.add(new Beam(40 + k, limbs.place(corner.part(), under),
						direction(limbs, corner.part(), under, corner.face(), chance(k, 2) * 1.6F - 0.8F, chance(k, 3) * 1.6F - 0.8F),
						Mth.lerp(chance(k, 4), 2.5F, 6.5F), width, width * 3.6F, k, false, 0.95F));
			}
		}
		if (surge > 0.0F) {
			Vector3f middle = middle(limbs);
			for (int k = 0; k < SURGE_BEAMS; k++) {
				Vector3f d = around(k, SURGE_BEAMS, 0.7F);
				float w = SURGE_WIDTHS[k % SURGE_WIDTHS.length];
				out.add(new Beam(70 + k, new Vector3f(middle).fma(0.05F, d), d, BEAM_BLOCKS * (0.75F + 0.25F * surge),
						(0.035F + 0.03F * w) * surge, 0.95F * w * surge, k, true, 0.6F + 0.4F * surge));
			}
		}
	}

	/** The place of the plan just under the skin there. */
	private static Vector3f under(Corner corner) {
		return corner.face().point(corner.a(), corner.b()).fma(-0.2F, corner.face().normal());
	}

	/** The k-th of n directions spread evenly over a ball. */
	private static Vector3f around(int k, int n, float turn) {
		float y = 1.0F - 2.0F * (k + 0.5F) / n;
		float r = Mth.sqrt(1.0F - y * y);
		return new Vector3f(Mth.cos(GOLDEN_ANGLE * k + turn) * r, y, Mth.sin(GOLDEN_ANGLE * k + turn) * r);
	}

	void draw(Beam beam, Ends ends) {
		brush.beam(beam.from, beam.direction, beam.length, beam.startWidth, beam.endWidth, beam.look, beam.wedge, beam.strength, ends);
		float until = ends.middle();
		if (until < 0.75F && ends.surface() != null && !beam.wedge) {
			// the light lying where the beam ends
			float radius = Mth.lerp(until, beam.startWidth, beam.endWidth) * 3.2F;
			float amount = (1.0F - until) * beam.strength * 0.85F;
			Vector3f at = new Vector3f(beam.from).fma(beam.length * until * 0.98F, beam.direction);
			float nearer = LightBrush.uncut(at, radius, ends.surface());
			brush.glow(Cell.GLARE, at.mul(nearer), radius * nearer, amount, amount, amount, 0.05F);
		}
	}

	/** The glare in the holes, the glow round the whole body, and the star the arm opens into. */
	void glares(float openness) {
		float p = openness;
		for (Site site : plan.sites) {
			float age = p - site.opensAt();
			if (age > 0.0F) {
				float radius = (0.045F + 0.085F * CrackPainter.smooth(0.0F, 0.4F, age) + 0.10F * CrackPainter.smooth(0.7F, 1.0F, p))
						* site.thickness() * 2.0F;
				brush.glow(Cell.GLARE, limbs.place(site.part(), new Vector3f(site.place()).fma(0.3F, site.face().normal())), radius,
						1.0F, 1.0F, 1.0F, 0.05F);
			}
		}
		float halo = CrackPainter.smooth(0.60F, 0.95F, p) * 0.45F;
		if (halo > 0.0F) {
			for (Part part : Part.ALL) {
				SunburstPlan.Box box = plan.boxes[part.ordinal()];
				for (float along = 0.2F; along < 1.0F; along += 0.3F) {
					Vector3f at = new Vector3f(box.low()).lerp(box.high(), 0.5F);
					at.y = Mth.lerp(along, box.low().y, box.high().y);
					brush.glow(Cell.GLARE, limbs.place(part, at), ((box.high().x - box.low().x) / 16.0F + 0.24F) * 1.5F,
							halo, halo * 0.92F, halo * 0.6F, -0.2F);
				}
			}
		}
		float star = CrackPainter.smooth(0.68F, 0.76F, p) * (1.0F - 0.8F * CrackPainter.smooth(0.80F, 0.92F, p));
		if (star > 0.0F) {
			Site site = plan.sites[9];
			Vector3f at = limbs.place(site.part(), site.place());
			for (int k = 0; k < 13; k++) {
				Vector3f d = around(k, 13, 0.3F);
				float length = 0.11F * Mth.lerp(chance(k, 5), 3.0F, 11.0F);
				brush.beam(new Vector3f(at).fma(0.02F, d), d, length, 0.010F, SURGE_WIDTHS[k % 5] * 0.45F * length / 6.0F, k, true, star, Ends.FREE);
			}
			brush.glow(Cell.GLARE, at, 0.35F, star, star, star, 0.10F);
		}
	}

	/** Gold flame out of the burnt places and pale smoke from them; {@code time} in ticks. */
	void fireAndSmoke(float openness, float time) {
		float p = openness;
		float dying = 1.0F - 0.85F * CrackPainter.smooth(0.62F, 0.76F, p);
		for (int q = 0; q < plan.sites.length; q++) {
			Site site = plan.sites[q];
			Face face = site.face();
			float big = site.holeTexels() * CrackPainter.opening(site, p);
			if (big >= 1.0F) {
				float small = Math.min(big, 2.2F);
				float amount = 0.80F * Math.min((big - 0.8F) / 0.8F, 1.0F) * (site.part() == Part.HEAD ? 1.0F : 0.6F) * dying;
				Vector3f away = new Vector3f(face.normal()).fma(site.aside(), face.across()).fma(-site.up(), face.down()).normalize();
				for (int k = 0; k < 5; k++) {
					float turn = chance(q * 5 + k, 6) * Mth.TWO_PI;
					Vector3f at = new Vector3f(site.place()).fma(small * 0.55F * Mth.cos(turn), face.across())
							.fma(small * 0.55F * Mth.sin(turn), face.down()).fma(0.4F + 1.15F * k * small / 2.0F, away);
					float flicker = amount * (0.75F + 0.25F * Mth.sin(time * 0.9F + q * 2.0F + k * 1.7F));
					brush.glow(Cell.fire(q + k + (int) (time * 0.35F)), limbs.place(site.part(), at), 0.10F * small * (0.8F + 0.22F * k),
							flicker, flicker, flicker, 0.06F);
				}
			}
			boolean top = q == 13;
			if (p < 0.08F || p <= site.opensAt() && !top || q % 2 != 0 && site.part() != Part.HEAD) {
				continue;
			}
			Vector3f base = top ? limbs.place(Part.HEAD, new Vector3f(0.6F, 30.0F, 4.8F))
					: limbs.place(site.part(), new Vector3f(site.place()).fma(0.8F, face.normal()));
			float much = top ? 2.6F * CrackPainter.smooth(0.08F, 0.2F, p) : site.part() == Part.HEAD ? 1.7F : 1.2F;
			for (int k = 0; k < 6; k++) {
				float t = Mth.frac(time * 0.028F + k / 6.0F + q * 0.137F);
				Vector3f at = new Vector3f(base).add(0.10F * Mth.sin(q + k * 2.1F) * t, 0.06F + 0.80F * t, 0.06F * Mth.cos(q * 2.0F + k));
				float alpha = Math.min(0.40F * much * (float) Math.pow(1.0F - t, 0.8) * Math.min(t * 6.0F, 1.0F), 0.6F);
				brush.speck(Cell.smoke(q + k), at, 0.08F + 0.26F * t, q + k, alpha, 0.0F);
			}
		}
	}

	/** Thin sharp beams out of the striking limb and the breast, over after a third of a second. */
	void needles(float seconds, float strength, Limb limb, boolean leftHanded, float scale) {
		float life = CrackPainter.smooth(0.0F, 0.04F, seconds) * (1.0F - CrackPainter.smooth(0.12F, 0.30F, seconds));
		if (life <= 0.0F) {
			return;
		}
		int many = (int) (6.0F + 7.0F * strength);
		int found = 0;
		for (int k = 0; k < plan.corners.size() && found < many; k++) {
			Corner corner = plan.corners.get((k * 23 + 7) % plan.corners.size());
			Part wanted = found % 4 == 3 ? Part.BODY : striking(limb, leftHanded, found);
			if (corner.part() != wanted || wanted == Part.BODY && Math.abs(corner.face().normal().y) > 0.5F) {
				continue;
			}
			float width = Mth.lerp(chance(k, 7), 0.009F, 0.020F) * life * scale;
			float length = Mth.lerp(chance(k, 8), 0.55F, 1.5F) * (0.35F + 0.65F * CrackPainter.smooth(0.0F, 0.10F, seconds))
					* (0.7F + 0.3F * strength) * scale;
			Vector3f under = under(corner);
			Vector3f from = limbs.place(corner.part(), under);
			brush.beam(from, direction(limbs, corner.part(), under, corner.face(), chance(k, 9) * 1.4F - 0.7F, chance(k, 10) * 1.4F - 0.7F),
					length, width, width * 2.0F, k, false, 0.95F, Ends.FREE);
			brush.glow(Cell.GLARE, from, width * 4.4F, 0.8F * life, 0.8F * life, 0.8F * life, 0.02F);
			found++;
		}
	}

	private static Part striking(Limb limb, boolean leftHanded, int which) {
		return switch (limb) {
			case MAIN_ARM -> leftHanded ? Part.LEFT_ARM : Part.RIGHT_ARM;
			case OFF_ARM -> leftHanded ? Part.RIGHT_ARM : Part.LEFT_ARM;
			case BOTH_ARMS -> which % 2 == 0 ? Part.RIGHT_ARM : Part.LEFT_ARM;
			case LEGS -> which % 2 == 0 ? Part.RIGHT_LEG : Part.LEFT_LEG;
			case BODY -> Part.BODY;
		};
	}

	/** Rays of the flash in all directions of the picture, narrow at the middle, some thin and some broad. */
	private static void flashRays(LightBrush brush, Vector3f middle, float strength, float scale) {
		Vector3f ahead = new Vector3f(middle).normalize();
		Vector3f right = Math.abs(ahead.y) > 0.999F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(-ahead.z, 0.0F, ahead.x).normalize();
		Vector3f up = new Vector3f(right).cross(ahead);
		for (int k = 0; k < FLASH_RAYS; k++) {
			float turn = Mth.TWO_PI * (k + 0.84F * chance(k, 15) - 0.42F) / FLASH_RAYS + 0.4F;
			Vector3f d = new Vector3f(right).mul(Mth.cos(turn)).fma(Mth.sin(turn), up).fma(0.35F * chance(k, 16) - 0.25F, ahead);
			float length = FLASH_BLOCKS * Mth.lerp(chance(k, 17), 0.75F, 1.3F) * scale;
			float width = FLASH_RAY_WIDTHS[(int) (chance(k, 18) * (FLASH_RAY_WIDTHS.length - 1.0E-3F))] * length / 5.0F;
			brush.beam(new Vector3f(middle).fma(0.10F, d), d, length, 0.022F * scale, width, k, true,
					strength * Mth.lerp(chance(k, 19), 0.75F, 1.0F), Ends.FREE);
		}
	}

	/** The burst, {@code seconds} after the body was open altogether: the flash, then short needles between the pieces, then pale threads. */
	static void burst(LightBrush brush, Vector3f middle, float seconds, float scale) {
		float peak = CrackPainter.smooth(0.0F, 0.08F, seconds) * CrackPainter.smooth(0.26F, 0.13F, seconds);
		float glow = CrackPainter.smooth(0.24F, 0.14F, seconds);
		if (peak > 0.0F) {
			brush.flash(middle, FLASH_BLOCKS * 1.35F * scale, 0.4F, peak);
		}
		if (glow > 0.0F) {
			LightBrush overAll = LightBrush.overAll();
			flashRays(overAll, middle, glow, scale);
			overAll.glow(Cell.GLARE, middle, (0.30F + 0.80F * peak) * 2.0F * scale, glow, glow, glow, 0.5F);
			brush.glow(Cell.GLARE, middle, (0.16F + 0.9F * peak) * 2.0F * scale, glow, glow, glow, 0.15F);
		}
		float needles = CrackPainter.smooth(0.10F, 0.20F, seconds) * CrackPainter.smooth(0.52F, 0.34F, seconds);
		if (needles > 0.0F) {
			float drawnIn = 1.0F - 0.55F * CrackPainter.smooth(0.24F, 0.50F, seconds);
			for (int k = 0; k < 6; k++) {
				Vector3f d = around(k, 6, 0.4F);
				float width = Mth.lerp(chance(k, 11), 0.020F, 0.036F) * needles * scale;
				brush.beam(new Vector3f(middle).fma(0.05F, d), d, Mth.lerp(chance(k, 12), 0.95F, 1.75F) * drawnIn * scale, width, width * 0.25F,
						k, false, 0.95F, Ends.FREE);
			}
			brush.glow(Cell.GLARE, middle, 0.40F * scale, needles, needles, needles, 0.10F);
		}
		float threads = CrackPainter.smooth(0.42F, 0.56F, seconds) * CrackPainter.smooth(0.95F, 0.72F, seconds);
		if (threads > 0.0F) {
			for (int k = 0; k < 5; k++) {
				Vector3f d = around(k, 5, 1.9F);
				brush.thread(new Vector3f(middle).fma(Mth.lerp(chance(k, 13), 0.35F, 1.0F) * scale, d), d,
						Mth.lerp(chance(k, 14), 0.30F, 0.65F) * scale, 0.020F * scale, threads);
			}
		}
	}
}
