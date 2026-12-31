package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.List;

import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Site;

/**
 * Paints what a body shows of the light within: the dark picture (cracks and burnt edges, blended over the skin, armour or
 * clothes it belongs to) and the light picture (added on top of both). Knows nothing of textures, so it can run beside the
 * render thread. Colours of whole pixels are 0xAABBGGRR.
 */
final class CrackPainter {
	/** Half the width of a hairline, in texels: a little over one pixel, whatever the pixels' size. */
	private static final float HAIRLINE = 0.52F / SunburstPlan.SUB;
	private static final float CRACK_EDGE = 0.72F / SunburstPlan.SUB;
	private static final float THINNEST_CRACK = 0.56F / SunburstPlan.SUB;
	/** A pixel fainter than this is one the game leaves out: nothing is there to crack. */
	private static final int FAINTEST = 26;

	private static final float[] WHITE = rgb(0xFFFDF0);
	private static final float[] PALE_GOLD = rgb(0xFFF0B0);
	private static final float[] GOLD = rgb(0xFFD550);
	private static final float[] MOLTEN = rgb(0xFF6A20);
	private static final float[] RUST = rgb(0x6B2318);
	private static final float[] RUST_EDGE = rgb(0x35100C);
	private static final float[] HAIR = rgb(0x33170F);
	private static final float[] TAN = rgb(0xA98450);
	private static final float[] CHAR = rgb(0x44150D);
	private static final float[] CHAR_EDGE = rgb(0xA03414);
	private static final float[] CREAM_CHAR = rgb(0xE8B060);
	private static final float[] BATHED = rgb(0xFF9A3C);
	private static final float[] CREAM_EDGE = rgb(0xFFE9A8);
	/** The skin the light within is reckoned for. */
	private static final float[] PALE = rgb(0xD9B99F);
	private static final float[] BLEACHED = rgb(0xF6DFA4);
	private static final float[] BLEACHED_CRACK = rgb(0x7A4A28);
	private static final float[][] HEART = { WHITE, PALE_GOLD, GOLD, MOLTEN };
	private static final float[] HEART_AT = { 0.0F, 0.45F, 0.72F, 0.98F };
	private static final float[] BLOW_HEART_AT = { 0.0F, 0.50F, 0.78F, 1.0F };
	private static final float[][] THIN_HEART = { rgb(0xFFE890), rgb(0xFFB840) };
	private static final float[] THIN_HEART_AT = { 0.0F, 1.0F };
	private static final float[][] FLAME = { rgb(0xF59A28), rgb(0xF5C438), rgb(0xFFE070), rgb(0xFFF6C8), WHITE };
	private static final float[] FLAME_AT = { 0.0F, 0.18F, 0.45F, 0.75F, 1.0F };

	private CrackPainter() {}

	/**
	 * What the pictures show.
	 *
	 * @param openness how far the body is burnt open, 0 to 1
	 * @param dimness 0 in full light, 1 in the dark: how much the light within has to lift the skin itself
	 */
	record Look(float openness, int tick, Blow blow, float dimness) {}

	/** A move's flash: how much of its light and its cracks there is now (0 to 1), its strength, and where it comes from. */
	record Blow(float light, float cracks, float strength, Limb limb, boolean leftHanded) {
		static final Blow NONE = new Blow(0.0F, 0.0F, 0.0F, Limb.BODY, false);

		/** {@code seconds} after the move came out; over in 0.55. */
		static Blow at(float seconds, float strength, Limb limb, boolean leftHanded) {
			float rise = smooth(0.0F, 0.05F, seconds);
			return new Blow(rise * (1.0F - smooth(0.12F, 0.42F, seconds)), rise * (1.0F - smooth(0.25F, 0.55F, seconds)),
					strength, limb, leftHanded);
		}

		boolean isOver() {
			return light <= 0.0F && cracks <= 0.0F;
		}

		/** Texels from the limb's far end, the breast beside it farther off. */
		private float distance(CrackField field, int i) {
			return switch (limb) {
				case MAIN_ARM -> fromArm(field, i, leftHanded);
				case OFF_ARM -> fromArm(field, i, !leftHanded);
				case BOTH_ARMS -> Math.min(fromArm(field, i, false), fromArm(field, i, true));
				case LEGS -> Math.min(fromLeg(field, i, false), fromLeg(field, i, true));
				case BODY -> length(field.x[i], (field.y[i] - 18.0F) * 0.7F, field.z[i] - 1.0F) * 1.25F;
			};
		}

		private static float fromArm(CrackField field, int i, boolean left) {
			Part own = left ? Part.LEFT_ARM : Part.RIGHT_ARM;
			float x = left ? field.x[i] : -field.x[i];
			if (field.isFor(i, own)) {
				return length(Math.abs(x) - 6.0F, (field.y[i] - 12.6F) * 0.55F, field.z[i]);
			}
			return 6.5F + 1.25F * length(x - 3.5F, field.y[i] - 22.0F, field.z[i] - 1.0F);
		}

		private static float fromLeg(CrackField field, int i, boolean left) {
			Part own = left ? Part.LEFT_LEG : Part.RIGHT_LEG;
			float x = left ? field.x[i] : -field.x[i];
			if (field.isFor(i, own)) {
				return length(Math.abs(x) - 2.0F, (field.y[i] - 0.6F) * 0.55F, field.z[i]);
			}
			return 6.5F + 1.25F * length(x - 2.0F, field.y[i] - 13.0F, field.z[i] - 1.0F);
		}
	}

	/** Where a finished pixel goes, by its place in the picture. */
	interface Canvas {
		void set(int at, int abgr);
	}

	/** How far a burnt hole of that site has opened, 0 to 1. */
	static float opening(Site site, float openness) {
		float age = openness - site.opensAt();
		return site.part() == Part.HEAD ? smooth(0.04F, 0.25F, age) : smooth(0.07F, 0.45F, age);
	}

	private static boolean isThere(int abgr) {
		return abgr >>> 24 >= FAINTEST;
	}

	/** @param colours what lies there already, by place in the picture; no crack where it is empty */
	static void paint(CrackField field, Site[] sites, int[] colours, Look look, Canvas dark, Canvas light) {
		float p = look.openness;
		int tick = look.tick;
		Blow blow = look.blow;
		float pale = smooth(0.78F, 0.93F, p);
		float everywhere = smooth(0.66F, 0.80F, p);
		float litBySite = smooth(0.28F, 0.55F, p);
		float washBySite = smooth(0.10F, 0.55F, p) * 0.62F;
		float washAll = smooth(0.55F, 0.80F, p) * 0.35F + smooth(0.80F, 1.0F, p) * 0.75F;
		float lift = look.dimness * smooth(0.35F, 0.85F, p) * 0.75F;
		float darkHead = 0.12F + 0.88F * smooth(0.94F, 1.0F, p);
		float darkBody = 0.25F + 0.75F * smooth(0.82F, 0.97F, p);
		float bleachedHead = smooth(0.90F, 1.0F, p);
		float bleachedBody = smooth(0.72F, 0.92F, p);
		int open = 0;
		Site[] opened = new Site[sites.length];
		float[] reach = new float[sites.length];
		float[] hole = new float[sites.length];
		for (Site site : sites) {
			float age = p - site.opensAt();
			if (age > 0.0F) {
				opened[open] = site;
				reach[open] = 1.0F + 3.2F * smooth(0.0F, 0.35F, age) + 16.0F * (float) Math.pow(Math.max(p - 0.60F, 0.0F), 1.2);
				hole[open] = 0.30F * smooth(0.0F, 0.04F, age) + site.holeTexels() * opening(site, p);
				open++;
			}
		}
		float blowReach = 13.0F + 8.0F * blow.strength;
		float[] d = new float[3];
		float[] l = new float[3];
		for (int i = 0; i < field.count; i++) {
			int at = field.at[i];
			int colour = colours[at];
			int outerAt = field.outer != null ? field.outer[i] : -1;
			int outerColour = outerAt >= 0 ? colours[outerAt] : 0;
			if (!isThere(colour) && !isThere(outerColour)) {
				dark.set(at, 0);
				light.set(at, 0);
				if (outerAt >= 0) {
					dark.set(outerAt, 0);
					light.set(outerAt, 0);
				}
				continue;
			}
			float da = 0.0F;
			float la = 0.0F;
			float wash = 0.0F;
			d[0] = d[1] = d[2] = 0.0F;
			l[0] = l[1] = l[2] = 0.0F;
			float fine = field.fineNoise[i];
			float plate = field.plate[i];
			float crack = field.crack[i];
			float strong = field.strong[i];
			boolean head = field.part[i] == Part.HEAD.ordinal();
			float slender = head ? 0.78F : 1.0F;
			if (p > 0.0F) {
				float heat = 0.0F;
				float warm = 0.0F;
				float burnt = -9.0F;
				for (int k = 0; k < open; k++) {
					float away = opened[k].place().distance(field.x[i], field.y[i], field.z[i]);
					heat = Math.max(heat, 1.0F - away / reach[k]);
					warm = Math.max(warm, 1.0F - away / (2.6F * reach[k] + 1.5F));
					float ragged = (plate - 0.5F) * 1.3F * Math.min(hole[k] / 1.2F, 1.0F) + (fine - 0.5F) * 0.6F * Math.min(hole[k], 1.0F);
					burnt = Math.max(burnt, hole[k] - away + ragged);
				}
				float lit = clamp(smooth(0.05F, 0.60F, heat) * litBySite + everywhere);
				// a few long cracks at once, the rest until half way; thick in the middle, pointed at the ends
				float opensAt = (strong > 0.22F ? 0.045F * field.lateNoise[i] : 0.10F + 0.42F * strong + 0.12F * field.lateNoise[i])
						- 0.25F * heat * Math.min(p * 3.0F, 1.0F);
				float run = clamp((p - opensAt) / 0.08F);
				float half = Math.min((0.09F + 0.25F * strong) * taper(field.widthNoise[i]) * slender * run
						* (0.85F + 0.45F * p) * (1.0F - 0.45F * pale), 0.33F * slender);
				boolean fissure = crack < half && half > THINNEST_CRACK;
				boolean hairline = !fissure && field.hairline[i] < HAIRLINE && p > 0.60F - 0.40F * heat - 0.40F * plate + 0.1F * fine;
				if (fissure) {
					mix(d, crack > half - CRACK_EDGE ? RUST_EDGE : RUST, TAN, pale);
					da = 0.96F * (1.0F - 0.35F * pale);
				}
				else if (hairline || crack < HAIRLINE && run > 0.3F) {
					mix(d, HAIR, TAN, pale);
					da = 0.86F * (1.0F - 0.35F * pale);
				}
				if (burnt > -0.42F - 0.6F * fine && burnt <= 0.0F) {
					boolean edge = burnt > -0.16F;
					mix(d, edge ? CHAR_EDGE : CHAR, CREAM_CHAR, pale);
					da = Math.max(da, edge ? 0.98F : 0.72F) * (1.0F - 0.6F * pale);
				}
				float wide = Math.max(half, HAIRLINE * 1.4F) * (1.0F + 0.30F * lit);
				float across = Math.min(crack / wide, 3.0F);
				boolean glowing = across < 1.0F && run > 0.3F;
				if (burnt > 0.0F) {
					float lick = 0.5F + 0.5F * (float) Math.sin(field.flameNoise[i] * 14.0F + tick * 0.8F);
					if (burnt < 0.5F / SunburstPlan.SUB + 0.07F) {
						mix(l, MOLTEN, CREAM_EDGE, pale);
					}
					else {
						ramp(l, clamp(burnt / 2.0F + 0.40F * lick + 0.55F * pale - 0.05F), FLAME, FLAME_AT);
					}
					la = 1.0F;
				}
				else if (glowing) {
					float flicker = 0.92F + 0.08F * (float) Math.sin(tick * 1.7F + plate * 9.0F);
					float k = smooth(0.10F, 0.65F, lit * flicker) * (1.0F - 0.92F * pale);
					ramp(l, across, half > 2.0F * HAIRLINE ? HEART : THIN_HEART, half > 2.0F * HAIRLINE ? HEART_AT : THIN_HEART_AT);
					scale(l, k);
					la = k * 0.97F;
				}
				else {
					if (hairline && lit > 0.35F) {
						la = smooth(0.35F, 0.95F, lit) * (1.0F - 0.95F * pale) * 0.8F;
						add(l, GOLD, la * 0.85F / 0.8F);
					}
					if (run > 0.3F) {
						// the skin beside a lit crack is bathed in it
						float near = clamp(1.0F - (crack - wide) / 0.75F);
						add(l, BATHED, near * near * lit * 0.55F * (1.0F - pale) * Math.clamp(half / 0.2F, 0.3F, 1.0F) * (1.0F - la));
					}
				}
				wash = clamp(smooth(0.10F, 0.95F, warm) * washBySite + washAll);
			}
			// a move's flash leaves the face alone
			if (!blow.isOver() && !head) {
				float there = clamp(1.25F - blow.distance(field, i) / blowReach);
				float half = Math.min((0.08F + 0.22F * strong) * taper(field.widthNoise[i]), 0.33F * slender) * clamp(there * 2.2F);
				boolean fissure = crack < half && half > THINNEST_CRACK;
				boolean hairline = !fissure && Math.min(field.hairline[i], crack) < HAIRLINE && there > 0.45F + 0.4F * plate;
				float own = fissure ? 0.96F * blow.cracks : hairline ? 0.80F * blow.cracks : 0.0F;
				if (own > da) {
					da = own;
					System.arraycopy(fissure ? RUST : HAIR, 0, d, 0, 3);
				}
				float across = crack / Math.max(half * 1.15F, 1.0E-3F);
				float k = across < 1.0F && half > THINNEST_CRACK ? blow.light * clamp(there * 1.8F) : 0.0F;
				if (k > la) {
					la = k * 0.98F;
					ramp(l, across, HEART, BLOW_HEART_AT);
					scale(l, k);
				}
				else if (hairline && blow.light * there * 0.85F > la) {
					la = blow.light * there * 0.85F;
					l[0] = l[1] = l[2] = 0.0F;
					add(l, GOLD, blow.light * there * 0.9F);
				}
				else if (la < 1.0F) {
					float near = clamp(1.0F - (crack - half) / 0.8F);
					add(l, BATHED, near * near * 0.55F * blow.light * there * (1.0F - la));
				}
				wash = Math.max(wash, 0.40F * blow.light * there * (float) Math.sqrt(there) * (0.6F + 0.4F * blow.strength));
			}
			// the dark picture is blended over the skin, the light one added: where light lies the dark one makes room for it,
			// and at last for a pale skin in the place of any colour, or a blue shirt would turn blue white and not golden white
			float bare = (1.0F - da) * (1.0F - la);
			float bleached = head ? bleachedHead : bleachedBody;
			float cover = 1.0F - bare * (1.0F - bleached);
			float keep = cover > 0.0F ? da * (1.0F - la) / cover : 0.0F;
			int darkPixel = pack(d[0] * keep, d[1] * keep, d[2] * keep, cover);
			float glow = wash * wash * (head ? darkHead : darkBody);
			dark.set(at, isThere(colour) ? darkPixel : 0);
			light.set(at, isThere(colour) ? lightPixel(l, bare, colour, bleached, wash, lift, glow) : 0);
			if (outerAt >= 0) {
				dark.set(outerAt, isThere(outerColour) ? darkPixel : 0);
				light.set(outerAt, isThere(outerColour) ? lightPixel(l, bare, outerColour, bleached, wash, lift, glow) : 0);
			}
		}
	}

	private static int lightPixel(float[] light, float bare, int under, float bleached, float wash, float lift, float glow) {
		return pack(light[0] + bare * (lerp((under & 0xFF) / 255.0F, PALE[0], bleached) * (wash * 1.30F + lift) + glow * 0.60F),
				light[1] + bare * (lerp((under >> 8 & 0xFF) / 255.0F, PALE[1], bleached) * (wash * 1.18F + lift) + glow * 0.55F),
				light[2] + bare * (lerp((under >> 16 & 0xFF) / 255.0F, PALE[2], bleached) * (wash * 0.92F + lift) + glow * 0.42F), 1.0F);
	}

	/** Something worn on the skin, with its colours by place in its own picture. */
	record Cover(CrackField field, int[] colours) {}

	/**
	 * The outside of the pieces, in the skin's layout: what one saw of the body there, bleached, with its cracks as fine dark
	 * lines.
	 *
	 * @param covers what is worn, the outermost last
	 */
	static int[] paintPieces(SunburstPlan plan, CrackField skin, int[] skinColours, List<Cover> covers) {
		int[] seen = new int[SunburstPlan.SIZE * SunburstPlan.SIZE];
		for (int i = 0; i < skin.count; i++) {
			int over = skinColours[skin.outer[i]];
			seen[skin.at[i]] = isThere(over) ? over : skinColours[skin.at[i]];
		}
		for (Cover cover : covers) {
			int[] over = onSkin(plan, cover);
			for (int i = 0; i < skin.count; i++) {
				int at = skin.at[i];
				seen[at] = isThere(over[at]) ? over[at] : seen[at];
			}
		}
		int[] out = new int[seen.length];
		for (int i = 0; i < skin.count; i++) {
			int colour = seen[skin.at[i]];
			float r = (colour & 0xFF) / 255.0F;
			float g = (colour >> 8 & 0xFF) / 255.0F;
			float b = (colour >> 16 & 0xFF) / 255.0F;
			float grey = (r + g + b) / 3.0F * 0.4F;
			float line = skin.crack[i] < HAIRLINE * 1.3F ? 0.68F : skin.hairline[i] < HAIRLINE ? 0.50F : 0.0F;
			out[skin.at[i]] = pack(lerp((r * 0.6F + grey) * 0.24F + BLEACHED[0] * 0.76F, BLEACHED_CRACK[0], line),
					lerp((g * 0.6F + grey) * 0.24F + BLEACHED[1] * 0.76F, BLEACHED_CRACK[1], line),
					lerp((b * 0.6F + grey) * 0.24F + BLEACHED[2] * 0.76F, BLEACHED_CRACK[2], line), 1.0F);
		}
		return out;
	}

	/** The colours of something worn, by place in the skin's picture. */
	private static int[] onSkin(SunburstPlan plan, Cover cover) {
		CrackField field = cover.field;
		int size = SunburstPlan.SIZE;
		int[] out = new int[size * size];
		for (int i = 0; i < field.count; i++) {
			int colour = cover.colours[field.at[i]];
			if (!isThere(colour)) {
				continue;
			}
			for (Part part : Part.ALL) {
				if (field.isFor(i, part)) {
					boolean mirrored = part.ordinal() != field.part[i];
					int under = plan.skinPixel(part, mirrored ? -field.x[i] : field.x[i], field.y[i], field.z[i]);
					if (under >= 0) {
						out[under] = colour;
					}
				}
			}
		}
		// what is worn is larger than the skin under it, so its pixels miss a row and a column of the skin's here and there
		for (int along : new int[] { 1, size }) {
			for (int at = along; at < out.length - along; at++) {
				if (!isThere(out[at]) && isThere(out[at - along]) && isThere(out[at + along])) {
					out[at] = out[at - along];
				}
			}
		}
		return out;
	}

	private static float taper(float widthNoise) {
		return (float) Math.pow(Math.clamp(1.9F * (widthNoise - 0.19F), 0.0F, 1.08F), 1.45);
	}

	static float[] rgb(int hex) {
		return new float[] { (hex >> 16 & 0xFF) / 255.0F, (hex >> 8 & 0xFF) / 255.0F, (hex & 0xFF) / 255.0F };
	}

	static int pack(float r, float g, float b, float a) {
		return (int) (clamp(a) * 255.0F + 0.5F) << 24 | (int) (clamp(b) * 255.0F + 0.5F) << 16
				| (int) (clamp(g) * 255.0F + 0.5F) << 8 | (int) (clamp(r) * 255.0F + 0.5F);
	}

	private static void mix(float[] out, float[] from, float[] to, float t) {
		for (int k = 0; k < 3; k++) {
			out[k] = lerp(from[k], to[k], t);
		}
	}

	private static void add(float[] out, float[] colour, float amount) {
		for (int k = 0; k < 3; k++) {
			out[k] += colour[k] * amount;
		}
	}

	private static void scale(float[] out, float amount) {
		for (int k = 0; k < 3; k++) {
			out[k] *= amount;
		}
	}

	static void ramp(float[] out, float t, float[][] colours, float[] at) {
		int k = 1;
		while (k < at.length - 1 && t > at[k]) {
			k++;
		}
		mix(out, colours[k - 1], colours[k], clamp((t - at[k - 1]) / (at[k] - at[k - 1])));
	}

	static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	static float clamp(float t) {
		return Math.clamp(t, 0.0F, 1.0F);
	}

	static float smooth(float from, float to, float t) {
		float s = clamp((t - from) / (to - from));
		return s * s * (3.0F - 2.0F * s);
	}

	private static float length(float x, float y, float z) {
		return (float) Math.sqrt(x * x + y * y + z * z);
	}
}
