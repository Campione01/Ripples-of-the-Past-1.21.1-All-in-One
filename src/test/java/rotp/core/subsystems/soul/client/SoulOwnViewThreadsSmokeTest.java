package rotp.core.subsystems.soul.client;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Cell;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;

import net.minecraft.client.Camera;

/**
 * The pixel look's light threads in the dying player's own view (SoulAscensionFx.drawLight), as drawn: the threads that
 * reach the ground hang beside the axis the own eyes rise up, so the own view leaves them out, the one thread under a
 * low ceiling too, and keeps the rest of the light: the light behind the opening, the veil and the two short threads;
 * a descent's own view the same. Everyone else, on the axis or off it, sees every thread.
 */
public final class SoulOwnViewThreadsSmokeTest {
	// SoulEntity is 1.8 tall, its eyes at the default share of that; a player's body at 1.62
	private static final float SOUL_EYES = 1.53F;
	private static final float BODY_EYES = 1.62F;
	private static final float RISEN = 4.0F;
	private static final float RISEN_UNDER_LOW_CEILING = 0.5F;
	private static final float AWAY = 12.0F;
	// a long thread ends half a block over the ground, a short one more than five blocks up
	private static final float NEAR_THE_GROUND = 1.5F;
	private static final int DESCENT_TICKS = 50;
	private static final float DESCENT_TICK = 30.0F;
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulOwnViewThreadsSmokeTest() {}

	public static void run() {
		FAULTS.clear();
		for (float daylight : new float[] {1.0F, 0.0F}) {
			String when = daylight > 0.5F ? "by day" : "at night";
			Site open = SoulAscensionLook.site(Double.POSITIVE_INFINITY, 200, false, daylight);
			Site low = SoulAscensionLook.site(3.0D, 200, false, daylight);
			check(open.mode() == Mode.OPEN_SKY && low.mode() == Mode.LOW_CEILING,
					"the sites are " + open.mode() + " and " + low.mode() + "; an open sky and a low ceiling");
			ascension(open, -RISEN, "an ascension " + when + " under an open sky", 3, 2);
			ascension(low, -RISEN_UNDER_LOW_CEILING, "an ascension " + when + " under a low ceiling", 1, 0);
			descent(open, "a descent " + when + " under an open sky", 3, 2);
			descent(low, "a descent " + when + " under a low ceiling", 1, 0);
		}
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("Soul light threads in the own view: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) {
		run();
		System.out.println("Soul light threads in the own view: ascensions and descents, own view and bystanders checked");
	}

	private static void ascension(Site site, float ground, String what, int longThreads, int shortThreads) {
		Vector3f eyes = new Vector3f(0.0F, SOUL_EYES, 0.0F);
		Vector3f under = new Vector3f(0.0F, ground + BODY_EYES, 0.0F);
		Vector3f away = new Vector3f(0.0F, ground + BODY_EYES, AWAY);
		compare(what, site, ground, longThreads, shortThreads,
				draw(SoulAscensionFx.ascension(100.0F, 100.0F, site, 0.0F), site, ground, eyes, true),
				draw(SoulAscensionFx.ascension(100.0F, 100.0F, site, 0.0F), site, ground, under, false),
				draw(SoulAscensionFx.ascension(100.0F, 100.0F, site, AWAY), site, ground, away, false));
	}

	private static void descent(Site site, String what, int longThreads, int shortThreads) {
		Vector3f eyes = new Vector3f(0.0F, BODY_EYES, 0.0F);
		Vector3f away = new Vector3f(0.0F, BODY_EYES, AWAY);
		compare(what, site, 0.0F, longThreads, shortThreads,
				draw(SoulDescentFx.frame(DESCENT_TICK, DESCENT_TICKS, site, 0.0F), site, 0.0F, eyes, true),
				draw(SoulDescentFx.frame(DESCENT_TICK, DESCENT_TICKS, site, 0.0F), site, 0.0F, eyes, false),
				draw(SoulDescentFx.frame(DESCENT_TICK, DESCENT_TICKS, site, AWAY), site, 0.0F, away, false));
	}

	private static void compare(String what, Site site, float ground, int longThreads, int shortThreads, Light own,
			Light onAxis, Light away) {
		SoulAscensionLook.Layout layout = SoulAscensionLook.layout(Lod.NEAR, site.mode() == Mode.LOW_CEILING);
		check(own.longThreads(ground) == 0 && own.shortThreads(ground) == shortThreads,
				what + ": the own view draws " + own.longThreads(ground) + " threads to the ground and "
						+ own.shortThreads(ground) + " short ones; expected none to the ground and " + shortThreads
						+ " short");
		check(own.count(Cell.SOURCE) + own.count(Cell.SOURCE_BACK) == layout.sourceQuads()
				&& own.count(Cell.VEIL) == layout.veilPlanes(),
				what + ": the own view draws " + own.cells() + "; the light behind the opening in "
						+ layout.sourceQuads() + " quads and the veil in " + layout.veilPlanes() + " are kept");
		check(onAxis.longThreads(ground) == longThreads && onAxis.shortThreads(ground) == shortThreads,
				what + ": someone else on the axis sees " + onAxis.longThreads(ground) + " threads to the ground and "
						+ onAxis.shortThreads(ground) + " short ones; expected " + longThreads + " and " + shortThreads);
		check(away.longThreads(ground) == longThreads && away.shortThreads(ground) == shortThreads,
				what + ": someone " + AWAY + " blocks off the axis sees " + away.longThreads(ground)
						+ " threads to the ground and " + away.shortThreads(ground) + " short ones; expected "
						+ longThreads + " and " + shortThreads);
	}

	private static Light draw(SoulAscensionFx.Frame frame, Site site, float ground, Vector3f view, boolean ownView) {
		Light light = new Light();
		Camera camera = new Camera();
		SoulAscensionFx.Scene scene = SoulAscensionFx.Scene.of(frame, site,
				SoulAscensionLook.layout(Lod.NEAR, site.mode() == Mode.LOW_CEILING), ground,
				ground + (float) site.cloudHeight(), view, ownView, camera);
		SoulAscensionFx.drawLight(new SoulAscensionFx.Quads(light, new PoseStack().last(), camera, true), scene);
		return light;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			FAULTS.add(message);
		}
	}

	/** Each quad's atlas cell and lowest point. */
	private static final class Light implements VertexConsumer {
		private final List<Cell> cells = new ArrayList<>();
		private final List<Float> lows = new ArrayList<>();
		private float lowest = Float.POSITIVE_INFINITY;
		private float leastU = Float.POSITIVE_INFINITY;
		private float leastV = Float.POSITIVE_INFINITY;
		private int corners;

		int count(Cell cell) {
			int n = 0;
			for (Cell drawn : cells) {
				n += drawn == cell ? 1 : 0;
			}
			return n;
		}

		int longThreads(float ground) {
			return threads(ground, true);
		}

		int shortThreads(float ground) {
			return threads(ground, false);
		}

		private int threads(float ground, boolean toGround) {
			int n = 0;
			for (int i = 0; i < cells.size(); i++) {
				if (cells.get(i).name().startsWith("FILAMENT_") && lows.get(i) < ground + NEAR_THE_GROUND == toGround) {
					n++;
				}
			}
			return n;
		}

		List<Cell> cells() {
			return cells;
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			lowest = Math.min(lowest, y);
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			leastU = Math.min(leastU, u);
			leastV = Math.min(leastV, v);
			if (++corners == 4) {
				cells.add(cell((int) Math.floor(leastU * SoulAscensionLook.ATLAS_SIZE),
						(int) Math.floor(leastV * SoulAscensionLook.ATLAS_SIZE)));
				lows.add(lowest);
				lowest = Float.POSITIVE_INFINITY;
				leastU = Float.POSITIVE_INFINITY;
				leastV = Float.POSITIVE_INFINITY;
				corners = 0;
			}
			return this;
		}

		private static Cell cell(int u, int v) {
			for (Cell cell : Cell.values()) {
				if (cell.u == u && cell.v == v) {
					return cell;
				}
			}
			throw new AssertionError("a quad at texel " + u + "," + v + " matches no atlas cell");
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
