package rotp.core.subsystems.soul.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Cell;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulAscensionMotion.CrownFrame;
import rotp.core.subsystems.soul.SoulAscensionMotion.Line;
import rotp.core.subsystems.soul.SoulAscensionMotion.Span;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;

/**
 * The pixel look along an ascending soul's slanted path, as drawn (SoulAscensionFx): the crown ahead of the soul and
 * tilted back toward the place of death, the light behind its opening, the veil and the filaments slanting down from it
 * to the body, the walls beside the path with the one before the soul thinned, the strands round the path; from the
 * soul's own eyes nothing of the clouds or the light within 1.6 blocks of them, no strand and no filament to the ground;
 * under a low ceiling all of it straight up; for a short life and a long one, over that life's path.
 */
public final class SoulSlantedQuadsSmokeTest {
	private static final int LIFE = 200;
	private static final float WAY = 25.0F;
	private static final Span SPAN = SoulAscensionMotion.span(LIFE);
	private static final double OPEN = SPAN.crownUp();
	private static final Vector3f OWN_EYES = new Vector3f(0.0F, 1.53F, 0.0F);
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulSlantedQuadsSmokeTest() {}

	public static void run() {
		FAULTS.clear();
		light();
		clouds();
		ownView();
		lowCeiling();
		lives();
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("The pixel look along the slanted path: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) {
		run();
		System.out.println("The pixel look along the slanted path: light, clouds, own view, low ceiling and lives"
				+ " checked");
	}

	private static void light() {
		CrownFrame crown = SoulAscensionMotion.crown(WAY, 1.0F, OPEN, SPAN);
		for (int side : new int[] {-1, 1}) {
			Drawn light = draw(100, 1.0F, OPEN, beside(12.0D * side), Lod.NEAR, false).light;
			List<Quad> sources = light.of(cell -> cell == Cell.SOURCE);
			check(sources.size() == 1 && near(sources.get(0).middle(), crown.at(0.0D, 0.6D, 0.0D), 1.0E-3D),
					"the light behind the opening is at " + places(sources) + "; at " + crown.at(0.0D, 0.6D, 0.0D));
			List<Quad> veil = light.of(cell -> cell == Cell.VEIL);
			Vec3 foot = SoulAscensionMotion.lightFoot(WAY, 1.0F);
			check(veil.size() == 2, "the veil has " + veil.size() + " sheets; two across each other");
			for (Quad sheet : veil) {
				check(near(sheet.edge(2), crown.at(0.0D, -0.3D, 0.0D), 1.0E-3D) && near(sheet.edge(0), foot, 1.0E-3D),
						"a sheet of the veil hangs from " + sheet.edge(2) + " to " + sheet.edge(0) + "; from the crown to "
								+ foot);
			}
			List<Quad> filaments = light.of(SoulSlantedQuadsSmokeTest::filament);
			check(filaments.size() == 5, "a bystander sees " + filaments.size() + " filaments; five");
			for (int i = 0; i < filaments.size(); i++) {
				Line line = SoulAscensionMotion.filament(i, WAY, 1.0F, OPEN, 1.0D, SPAN);
				check(near(filaments.get(i).edge(2), line.top(), 1.0E-3D) && near(filaments.get(i).edge(0), line.foot(), 1.0E-3D),
						"filament " + i + " runs from " + filaments.get(i).edge(2) + " to " + filaments.get(i).edge(0)
								+ "; from " + line.top() + " to " + line.foot());
			}
		}
	}

	private static void clouds() {
		CrownFrame crown = SoulAscensionMotion.crown(WAY, 1.0F, OPEN, SPAN);
		Drawn far = draw(100, 1.0F, OPEN, beside(80.0D), Lod.FAR, false).clouds;
		check(far.quads.size() == 1 && near(far.quads.get(0).middle(), crown.middle(), 1.0E-3D),
				"far away the crown is drawn at " + places(far.quads) + "; one sheet at " + crown.middle());
		for (int side : new int[] {-1, 1}) {
			Drawn clouds = draw(100, 1.0F, OPEN, beside(12.0D * side), Lod.NEAR, false).clouds;
			List<Quad> dome = clouds.of(cell -> cell.name().startsWith("CLOUD"));
			check(dome.size() == 10, "the dome has " + dome.size() + " sheets; ten");
			Vec3 sum = Vec3.ZERO;
			for (Quad sheet : dome) {
				Vec3 local = crown.turned(sheet.middle().subtract(crown.middle()));
				double out = Math.hypot(local.x, local.z);
				check(Math.abs(out - 1.35D) < 1.0E-3D && local.y > 0.1D || Math.abs(out - 2.35D) < 1.0E-3D && local.y < 0.0D,
						"a sheet of the dome hangs " + out + " off the crown's axis, " + local.y + " over its middle");
				sum = sum.add(sheet.middle().scale(0.1D));
			}
			check(near(sum, crown.middle(), 0.2D), "the dome hangs round " + sum + "; round " + crown.middle());
			List<Quad> walls = clouds.of(cell -> cell.name().startsWith("CURTAIN"));
			check(walls.size() == 4, "beside the path hang " + walls.size() + " sheets; two walls of two");
			float whole = 0.0F;
			float thinned = 1.0F;
			for (Quad sheet : walls) {
				Vec3 at = sheet.middle();
				Vec3 fromPath = at.subtract(SoulAscensionMotion.beside(at.y, 0.0D, WAY, 1.0F, SPAN));
				double across = fromPath.dot(crown.side());
				check(Math.abs(across) > 2.7D && Math.abs(across) < 3.5D
						&& Math.abs(fromPath.dot(SoulAscensionMotion.heading(WAY))) < 1.0E-3D && at.y > 4.0D && at.y < 6.6D,
						"a sheet of the walls hangs at " + at + ", " + fromPath + " from the path");
				if (across * side > 0.0D) {
					thinned = Math.min(thinned, sheet.alpha());
				}
				else {
					whole = Math.max(whole, sheet.alpha());
				}
			}
			check(whole > 0.3F && Math.abs(thinned - 0.2F * whole) < 0.01F, "from " + 12 * side + " beside the path the"
					+ " wall before it is drawn at " + thinned + ", the one behind it at " + whole + "; a fifth of it, all");
		}
		Drawn forming = draw(30, 1.0F, OPEN, beside(12.0D), Lod.NEAR, false).clouds;
		List<Quad> strands = forming.of(SoulSlantedQuadsSmokeTest::strand);
		check(strands.size() == 16, "the strands are drawn in " + strands.size() + " lengths; two of eight");
		for (Quad length : strands) {
			Vec3 at = length.middle();
			double off = at.distanceTo(SoulAscensionMotion.beside(at.y, 0.0D, WAY, 1.0F, SPAN));
			check(off > 0.55D && off < 1.85D && at.y > 0.0D && at.y < 4.6D, "a strand passes " + at + ", " + off
					+ " off the path; round it from the body up to half way");
		}
	}

	private static void ownView() {
		CrownFrame crown = SoulAscensionMotion.crown(WAY, 1.0F, OPEN, SPAN);
		for (int tick : new int[] {8, 30, 60, 100, 122, 150, 164, 190}) {
			Look own = draw(tick, 1.0F, OPEN, eyesAt(tick), Lod.NEAR, true);
			String when = "at tick " + tick + " the soul's own view ";
			for (Drawn drawn : List.of(own.light, own.clouds, own.glow)) {
				for (Quad quad : drawn.of(cell -> cell != Cell.SOURCE && cell != Cell.SOURCE_BACK
						&& cell != Cell.SOURCE_RESOLVE_UP)) {
					for (int k = 0; k < 4; k++) {
						double distance = quad.corners[k].distanceTo(eyesAt(tick));
						check(quad.alphas[k] <= SoulAscensionMotion.nearEyeFade(distance) + 0.01D, when + "draws " + quad.cell
								+ " at " + quad.alphas[k] + ", " + distance + " from the eyes");
					}
				}
			}
			int toGround = 0;
			for (Quad quad : own.light.of(SoulSlantedQuadsSmokeTest::filament)) {
				toGround += quad.edge(0).y < 1.5D ? 1 : 0;
			}
			check(toGround == 0 && own.clouds.of(SoulSlantedQuadsSmokeTest::strand).isEmpty()
					&& own.glow.of(SoulSlantedQuadsSmokeTest::strand).isEmpty(),
					when + "draws filaments to the ground (" + toGround + ") or the strands");
			for (Quad quad : own.light.of(cell -> cell == Cell.VEIL)) {
				// the one sheet across the way, not the one the eyes rise within
				Vec3 span = quad.corners[1].subtract(quad.corners[0]).normalize();
				check(Math.abs(Math.abs(span.dot(crown.side())) - 1.0D) < 1.0E-3D, when + "draws the veil's sheet along the way,"
						+ " spanned by " + span);
			}
			check(!own.clouds.quads.isEmpty() && !own.light.of(cell -> cell != Cell.VEIL && !filament(cell)).isEmpty(),
					when + "has no clouds or no light in their opening");
			Look seen = draw(tick, 1.0F, OPEN, beside(12.0D), Lod.NEAR, false);
			check(Math.abs(strongestWall(own.clouds) - strongestWall(seen.clouds)) < 0.01F
					&& Math.abs(strongestWall(own.glow) - strongestWall(seen.glow)) < 0.01F, when + "has the walls at "
							+ strongestWall(own.clouds) + " and their light at " + strongestWall(own.glow)
							+ "; at a bystander's " + strongestWall(seen.clouds) + " and " + strongestWall(seen.glow));
			check(tick != 122 || !own.light.of(SoulSlantedQuadsSmokeTest::filament).isEmpty() && !own.clouds.of(
					cell -> cell.name().startsWith("CURTAIN")).isEmpty(), when + "loses the short filaments or the walls");
		}
	}

	private static void lowCeiling() {
		Look low = draw(100, 0.0F, 2.65D, beside(12.0D), Lod.NEAR, false);
		List<Quad> filaments = low.light.of(SoulSlantedQuadsSmokeTest::filament);
		check(filaments.size() == 1 && near(filaments.get(0).edge(2), new Vec3(0.0D, 2.55D, 0.0D), 1.0E-3D)
				&& near(filaments.get(0).edge(0), new Vec3(0.0D, 0.5D, 0.0D), 1.0E-3D),
				"under a low ceiling the light falls at " + places(filaments) + "; one filament straight onto the body");
		for (Quad quad : low.clouds.quads) {
			check(Math.hypot(quad.middle().x, quad.middle().z) < 0.6D && Math.abs(quad.middle().y - 2.65D) < 1.0E-3D,
					"under a low ceiling a cloud hangs at " + quad.middle() + "; in a small ring over the body");
		}
		check(!low.clouds.quads.isEmpty(), "under a low ceiling there are no clouds");
		Look own = draw(100, 0.0F, 2.65D, SoulAscensionMotion.offset(100, LIFE, WAY, 0.0F).add(new Vec3(OWN_EYES)),
				Lod.NEAR, true);
		check(own.light.of(SoulSlantedQuadsSmokeTest::filament).isEmpty(),
				"under a low ceiling the soul's own view draws the filament it rises beside");
	}

	private static float strongestWall(Drawn drawn) {
		float strongest = 0.0F;
		for (Quad sheet : drawn.of(cell -> cell.name().startsWith("CURTAIN"))) {
			strongest = Math.max(strongest, sheet.alpha());
		}
		return strongest;
	}

	private static void lives() {
		// a short life and the longest (Resolve 5 in hardcore): the light behind the opening and the filaments from the
		// crown over the end of that life's path (the short life's, all of it a resolve-up, still coming down), the
		// walls beside the path at that crown's heights, the strands round it
		for (int[] life : new int[][] {{60, 34}, {450, 100}}) {
			Span span = SoulAscensionMotion.span(life[0]);
			double open = span.crownUp();
			CrownFrame crown = SoulAscensionMotion.crown(WAY, 1.0F, open, span);
			String soul = "a soul of " + life[0] + " ticks: ";
			Look look = draw(life[0], life[1], 1.0F, open, beside(12.0D), Lod.NEAR, false);
			List<Quad> sources = look.light.of(cell -> cell == Cell.SOURCE || cell == Cell.SOURCE_RESOLVE_UP);
			check(sources.size() == 1 && near(sources.get(0).middle(), crown.at(0.0D, 0.6D, 0.0D), 1.0E-3D),
					soul + "the light behind the opening is at " + places(sources) + "; at "
							+ crown.at(0.0D, 0.6D, 0.0D));
			List<Quad> filaments = look.light.of(SoulSlantedQuadsSmokeTest::filament);
			check(filaments.size() >= 4, soul + "a bystander sees " + filaments.size() + " filaments; four or five");
			for (int i = 0; i < filaments.size(); i++) {
				Line line = SoulAscensionMotion.filament(i, WAY, 1.0F, open, 1.0D, span);
				Vec3 down = line.foot().subtract(line.top());
				Vec3 reached = filaments.get(i).edge(0).subtract(line.top());
				double along = reached.dot(down) / down.lengthSqr();
				check(near(filaments.get(i).edge(2), line.top(), 1.0E-3D) && along > 0.0D && along <= 1.0D + 1.0E-6D
						&& reached.distanceTo(down.scale(along)) < 1.0E-3D, soul + "filament " + i + " runs from "
								+ filaments.get(i).edge(2) + " to " + filaments.get(i).edge(0) + "; from " + line.top()
								+ " toward " + line.foot());
			}
			List<Quad> walls = look.clouds.of(cell -> cell.name().startsWith("CURTAIN"));
			check(walls.size() == 4, soul + "beside the path hang " + walls.size() + " sheets; two walls of two");
			for (Quad sheet : walls) {
				Vec3 at = sheet.middle();
				Vec3 fromPath = at.subtract(SoulAscensionMotion.beside(at.y, 0.0D, WAY, 1.0F, span));
				double across = fromPath.dot(crown.side());
				check(Math.abs(across) > 2.7D && Math.abs(across) < 3.5D
						&& Math.abs(fromPath.dot(SoulAscensionMotion.heading(WAY))) < 1.0E-3D && at.y > 0.38D * open
						&& at.y < 0.63D * open, soul + "a sheet of the walls hangs at " + at + ", " + fromPath
								+ " from the path");
			}
			Look forming = draw(life[0], 30, 1.0F, open, beside(12.0D), Lod.NEAR, false);
			List<Quad> strands = forming.clouds.of(SoulSlantedQuadsSmokeTest::strand);
			check(strands.size() == 16, soul + "the strands are drawn in " + strands.size() + " lengths; two of eight");
			for (Quad length : strands) {
				Vec3 at = length.middle();
				double off = at.distanceTo(SoulAscensionMotion.beside(at.y, 0.0D, WAY, 1.0F, span));
				check(off > 0.55D && off < 1.85D && at.y > 0.0D && at.y < 0.575D * span.rise(), soul
						+ "a strand passes " + at + ", " + off + " off the path; round it from the body up to half"
						+ " way");
			}
		}
	}

	private static boolean filament(Cell cell) {
		return cell.name().startsWith("FILAMENT_");
	}

	private static boolean strand(Cell cell) {
		return cell.name().startsWith("WISP");
	}

	// an eye on the ground beside the place of death, from there
	private static Vec3 beside(double side) {
		return SoulAscensionMotion.beside(0.0D, side, WAY, 1.0F, SPAN).add(0.0D, 1.62D, 0.0D);
	}

	private static Vec3 eyesAt(int tick) {
		return SoulAscensionMotion.offset(tick, LIFE, WAY, 1.0F).add(new Vec3(OWN_EYES));
	}

	private record Look(Drawn light, Drawn clouds, Drawn glow) {}

	// a frame of a soul of 200 ticks; eye and what is drawn from the place of death, the pose at the soul
	private static Look draw(int tick, float slant, double crownHeight, Vec3 eye, Lod lod, boolean ownView) {
		return draw(LIFE, tick, slant, crownHeight, eye, lod, ownView);
	}

	private static Look draw(int life, int tick, float slant, double crownHeight, Vec3 eye, Lod lod, boolean ownView) {
		Vec3 soul = SoulAscensionMotion.offset(tick, life, WAY, slant);
		SoulAscensionFx.Way way = new SoulAscensionFx.Way(soul.reverse(), WAY, slant, SoulAscensionMotion.span(life),
				crownHeight);
		Vector3f view = eye.subtract(soul).toVector3f();
		Site site = SoulAscensionLook.ascensionSite(SoulAscensionMotion.mode(slant), crownHeight, false, 1.0F);
		SoulAscensionFx.Scene scene = SoulAscensionFx.Scene.ascending(
				SoulAscensionFx.ascension(tick, life - tick, site, way.axisDistance(view)), site,
				SoulAscensionLook.layout(lod, site.mode() == Mode.LOW_CEILING), way, view, ownView);
		Camera camera = new Camera();
		Look look = new Look(new Drawn(soul), new Drawn(soul), new Drawn(soul));
		SoulAscensionFx.drawLight(new SoulAscensionFx.Quads(look.light, new PoseStack().last(), camera, true), scene);
		SoulAscensionFx.drawClouds(new SoulAscensionFx.Quads(look.clouds, new PoseStack().last(), camera, false), scene);
		SoulAscensionFx.drawCloudGlow(new SoulAscensionFx.Quads(look.glow, new PoseStack().last(), camera, true), scene);
		return look;
	}

	private static boolean near(Vec3 actual, Vec3 expected, double within) {
		return actual.distanceTo(expected) <= within;
	}

	private static List<Vec3> places(List<Quad> quads) {
		return quads.stream().map(Quad::middle).toList();
	}

	private static void check(boolean condition, String fault) {
		if (!condition && FAULTS.size() < 12) {
			FAULTS.add(fault);
		}
	}

	/** One quad: its atlas cell, its corners from the place of death (its foot's two first) and their opacity. */
	private record Quad(Cell cell, Vec3[] corners, float[] alphas) {
		Vec3 middle() {
			return corners[0].add(corners[1]).add(corners[2]).add(corners[3]).scale(0.25D);
		}

		Vec3 edge(int from) {
			return corners[from].add(corners[from + 1]).scale(0.5D);
		}

		float alpha() {
			return Math.max(Math.max(alphas[0], alphas[1]), Math.max(alphas[2], alphas[3]));
		}
	}

	private static final class Drawn implements VertexConsumer {
		private final Vec3 pose;
		private final List<Quad> quads = new ArrayList<>();
		private Vec3[] corners = new Vec3[4];
		private float[] alphas = new float[4];
		private float u;
		private float v;
		private int corner;

		Drawn(Vec3 pose) {
			this.pose = pose;
		}

		List<Quad> of(Predicate<Cell> which) {
			return quads.stream().filter(quad -> which.test(quad.cell)).toList();
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			corners[corner] = pose.add(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			alphas[corner] = alpha / 255.0F;
			return this;
		}

		@Override
		public VertexConsumer setUv(float atU, float atV) {
			u += atU * 0.25F * SoulAscensionLook.ATLAS_SIZE;
			v += atV * 0.25F * SoulAscensionLook.ATLAS_SIZE;
			if (++corner == 4) {
				quads.add(new Quad(cell(), corners, alphas));
				corners = new Vec3[4];
				alphas = new float[4];
				u = 0.0F;
				v = 0.0F;
				corner = 0;
			}
			return this;
		}

		private Cell cell() {
			for (Cell cell : Cell.values()) {
				if (u >= cell.u && u <= cell.u + cell.width && v >= cell.v && v <= cell.v + cell.height) {
					return cell;
				}
			}
			throw new AssertionError("a quad round texel " + u + "," + v + " lies in no atlas cell");
		}

		@Override
		public VertexConsumer setUv1(int overlayU, int overlayV) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int lightU, int lightV) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}
	}
}
