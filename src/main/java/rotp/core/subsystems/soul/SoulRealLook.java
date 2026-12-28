package rotp.core.subsystems.soul;

import java.util.UUID;

import rotp.core.subsystems.soul.SoulAscensionMotion.CrownFrame;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The realistic look of the golden ascension and of the soul descent (the REALISTIC style): the same scenes, timelines and
 * places as the pixel looks (SoulAscensionLook, SoulDescentLook, SoulAscensionMotion), each drawn as one volumetric ring
 * cloud of gold, ahead of an ascending soul or over the place of landing, lit by a light from heaven fixed in the world,
 * by the light in its opening and by the soul under it, with the air's light, the filaments and a bloom. This class holds
 * what the client's realistic pass is fed: each frame's values of the timelines, the per-soul values its shaders read (in
 * the order of soul_common.glsl's slots), which souls it draws, and the GPU budget. The shapes, colours and light
 * constants live in the shaders (soul_cloud.glsl), which follow the offline prototype (tools/preview_realistic.py,
 * approved 12-17) number for number. Kept free of client classes for the tests.
 */
public final class SoulRealLook {
	/** At most this many souls are drawn as volumes, the nearest first; the others keep their pixel look. */
	public static final int MAX_VOLUMES = 2;
	/** Souls farther than this keep their pixel look (the pixel look's middle distance). */
	public static final double MAX_DISTANCE = SoulAscensionLook.MID_DISTANCE;
	/** Floats a soul takes in the shaders' Soul[] array. */
	public static final int STRIDE = 108;
	/** The time blend's weight of the history (the coordinator's 0.65). */
	public static final float HISTORY_WEIGHT = 0.65F;
	/** Entries of a soul's row in the crown's peak table, round the ring. */
	public static final int PEAK_TABLE = 256;
	/**
	 * The grids round each soul (soul_common.glsl SHAPE_*): texels across the box, layers up it, and layers a row of
	 * their 2D atlas; the atlas holds two souls' rows, one under the other.
	 */
	public static final int GRID_SIDE = 64;
	public static final int GRID_LAYERS = 64;
	public static final int GRID_TILES = 8;
	public static final int GRID_ATLAS_WIDTH = GRID_SIDE * GRID_TILES;
	public static final int GRID_SOUL_ROWS = GRID_SIDE * (GRID_LAYERS / GRID_TILES);
	/** How much coarser than the frame the volume is marched, at the first step: below 1800 pixels high, and from it. */
	public static final int VOLUME_DIVISOR = 2;
	public static final int VOLUME_DIVISOR_TALL = 3;
	public static final int TALL_FRAME = 1800;
	/** Budget steps below the first, each a divisor coarser. */
	public static final int MAX_STEP = 2;
	/** The cloud's box round its axis (soul_common.glsl BOX_R, BOX_BELOW, BOX_ABOVE), blocks. */
	public static final double BOX_R = 7.8;
	public static final double BOX_BELOW = 4.5;
	public static final double BOX_ABOVE = 4.2;
	/** The souls' light on the ground (composite.fsh): surfaces within GROUND_RADIUS of a point GROUND_UP over the axis. */
	public static final double GROUND_RADIUS = 6.5;
	public static final double GROUND_UP = 1.2;

	// the timeline (tools/preview_realistic.py ascension(), its life of 200 ticks put on the ticks left)
	private static final float FORM_TICKS = 55.0F;
	private static final float BORN_TICKS = 6.0F;
	private static final float DISSOLVE_TICKS = 25.0F;
	private static final float RESOLVE_TICKS = 35.0F;
	private static final float COVERAGE_FROM = 0.20F;
	private static final float COVERAGE_GAIN = 0.46F;
	private static final float ERODE_FROM = 0.95F;
	private static final float ERODE_GAIN = 0.33F;
	private static final float ERODE_FULL = 0.62F;
	private static final float ERODE_DISSOLVED = 1.05F;
	private static final float OPENING = 0.65F;
	private static final float OPENING_RESOLVE = 0.80F;
	private static final float KEY_DAY = 1.0F;
	private static final float KEY_NIGHT = 1.0F;
	private static final float RESOLVE_BOOST = 0.25F;
	private static final float PORTAL = 0.95F;
	private static final float SOUL_LIGHT = 2.0F;
	private static final float GROUND_LIGHT = 0.45F;
	private static final int[] FILAMENT_FROM = {14, 17, 22, 27, 32};
	private static final float FILAMENT_DROP = 20.0F;
	public static final int FILAMENTS = FILAMENT_FROM.length;

	// the descent (tools/preview_realistic.py descent()), round the clock of an ascension at rest
	private static final float DESCENT_CLOCK = 100.0F;
	private static final float DESCENT_COVERAGE_FROM = 0.35F;
	private static final float DESCENT_ERODE_OPENING = 0.3F;
	private static final float DESCENT_OPENING_FROM = 0.6F;
	private static final float DESCENT_LIGHTS_TICKS = 4.0F;
	private static final float DESCENT_GLOW = 0.85F;
	private static final float DESCENT_WISPS = 0.6F;

	// the key light's elevation and the shape's slow turns, a tick
	private static final double KEY_ELEVATION = Math.toRadians(65.0);
	private static final double NOISE_TURN = 0.008 / 3.7;
	private static final double PEAK_TURN = 0.002;
	private static final int PEAKS = 6;

	// the clouds' flat base under the crown's middle (soul_common.glsl BASE_BELOW), where the light's column comes out
	private static final double BASE_BELOW = 1.3;
	// the column's width at its top and foot, against 0.55 of the opening: a descent's grows by half; an ascension's is the
	// pixel look's veil, whose radius is two and a half of its sigmas, and fainter at night, as that is
	private static final double UPRIGHT_BEAM_GROWTH = 1.5;
	private static final double BEAM_OF_RADIUS = 0.4 / (0.55 * OPENING);
	private static final float BEAM_NIGHT = 0.55F;
	// the walls' hem, against the crown's height (soul_shape.glsl WALL_LOW over WALL_CROWN), and where along their
	// height they are looked at to thin the nearer one, and how far beside the path
	private static final double WALLS_HEM = 3.0 / 10.5;
	private static final double WALLS_UP = 5.4 / 10.5;
	private static final double WALLS_SIDE = 3.2;
	// the lowest an ascension's box reaches: under the place of death while the strands rise from it, then under the walls
	private static final double STRANDS_LOW = -1.9;
	private static final double UNDER_WALLS = 1.4;
	/** The path's distance out at every eighth of its rise (soul_shape.glsl pathOut). */
	public static final int PATH_NODES = 9;
	/**
	 * The rise the strands' coil was shaped for, a life of 200 ticks (soul_shape.glsl STRANDS_RISE): an ascension's
	 * strands coil over its own as over this, a descent's over this.
	 */
	public static final double STRANDS_RISE = 8.0;

	// the GPU budget: ms of the whole pass a frame, by frame size
	public static final float BUDGET_FULL_HD_MS = 1.0F;
	public static final float BUDGET_3840_2400_MS = 2.5F;
	private static final double FULL_HD_PIXELS = 1920.0 * 1080.0;
	private static final double WIDE_4K_PIXELS = 3840.0 * 2400.0;

	private SoulRealLook() {}

	/** Where each value sits in a soul's run of the shaders' Soul[] array (soul_common.glsl's #defines). */
	public static final class Slot {
		public static final int AXIS = 0;
		public static final int CROWN = 3;
		public static final int LOW = 4;
		public static final int SEED = 5;
		public static final int CLOCK = 6;
		public static final int NIGHT = 7;
		public static final int COVERAGE = 8;
		public static final int ERODE = 9;
		public static final int OPENING = 10;
		public static final int SKIRT = 11;
		public static final int WISPS = 12;
		public static final int WISP_HEAD = 13;
		public static final int KEY = 14;
		public static final int PORTAL = 15;
		public static final int SOUL = 16;
		public static final int CORE = 17;
		public static final int GLOW = 18;
		public static final int CONE = 19;
		public static final int FILAMENT = 20;
		public static final int RETRACT = 21;
		public static final int GROUND = 22;
		public static final int FLASH = 23;
		public static final int REACH = 24;
		public static final int KEY_DIR = 29;
		public static final int NOISE_OFFSET = 32;
		public static final int NOISE_TURN = 35;
		public static final int PHASES = 36;
		public static final int PEAK_TURN = 39;
		public static final int LONG_FILAMENTS = 40;
		public static final int SLANT = 41;
		public static final int WALLS = 42;
		public static final int OUT = 44;
		public static final int UP = 47;
		public static final int ANCHOR = 50;
		public static final int SOUL_LIGHT_AT = 52;
		public static final int GLOW_AT = 54;
		public static final int FLASH_Y = 56;
		public static final int GROUND_AT = 57;
		public static final int BEAM_FOOT = 60;
		public static final int BEAM = 62;
		public static final int BEAM_TOP = 64;
		public static final int BEAM_WIDTHS = 65;
		public static final int PATH = 67;
		public static final int FILAMENTS = 76;
		public static final int RISE = 106;
		public static final int FILAMENTS_OUT = 107;
		/** Every slot by its name in soul_common.glsl ("SLOT_" + name). */
		public static final String[] NAMES = {"AXIS", "CROWN", "LOW", "SEED", "CLOCK", "NIGHT", "COVERAGE", "ERODE",
				"OPENING", "SKIRT", "WISPS", "WISP_HEAD", "KEY", "PORTAL", "SOUL", "CORE", "GLOW", "CONE", "FILAMENT",
				"RETRACT", "GROUND", "FLASH", "REACH", "KEY_DIR", "NOISE_OFFSET", "NOISE_TURN", "PHASES", "PEAK_TURN",
				"LONG_FILAMENTS", "SLANT", "WALLS", "OUT", "UP", "ANCHOR", "SOUL_LIGHT_AT", "GLOW_AT", "FLASH_Y",
				"GROUND_AT", "BEAM_FOOT", "BEAM", "BEAM_TOP", "BEAM_WIDTHS", "PATH", "FILAMENTS", "RISE",
				"FILAMENTS_OUT"};
		public static final int[] VALUES = {AXIS, CROWN, LOW, SEED, CLOCK, NIGHT, COVERAGE, ERODE, OPENING, SKIRT,
				WISPS, WISP_HEAD, KEY, Slot.PORTAL, SOUL, CORE, GLOW, CONE, FILAMENT, RETRACT, GROUND, FLASH, REACH, KEY_DIR,
				NOISE_OFFSET, Slot.NOISE_TURN, PHASES, Slot.PEAK_TURN, LONG_FILAMENTS, SLANT, WALLS, OUT, UP, ANCHOR,
				SOUL_LIGHT_AT, GLOW_AT, FLASH_Y, GROUND_AT, BEAM_FOOT, BEAM, BEAM_TOP, BEAM_WIDTHS, PATH,
				Slot.FILAMENTS, Slot.RISE, Slot.FILAMENTS_OUT};

		private Slot() {}
	}

	/**
	 * One frame of a soul's timeline: the clouds' coverage and erosion, the opening, the skirt and the rising strands;
	 * the key light, the opening's and the soul's light; the air's light (the core over the opening, the soul's glow, the
	 * column under the opening, the landing's flash), the filaments' strength, reach and retreat, whether the three
	 * that reach the ground are drawn, and the ground light.
	 */
	public record Shot(float clock, float night, float coverage, float erode, float opening, float skirt, float wisps,
			float wispHead, float key, float portal, float soul, float core, float glow, float cone, float filament,
			float retract, float ground, float flash, float[] reach, boolean longFilaments) {
		/**
		 * The same frame without the parts a soul's own view does not show: its glow, the strands round it and the
		 * three filaments that reach the ground, which would hang past its eyes as bright bars (owner, 12-20). The
		 * clouds, the short filaments and the air's light stay as every other view has them.
		 */
		public Shot ownView() {
			return new Shot(clock, night, coverage, erode, opening, skirt, 0.0F, wispHead, key, portal, soul, core, 0.0F,
					cone, filament, retract, ground, flash, reach, false);
		}

		/** The same frame from an eye {@code distance} from the light's axis: its column and filaments faint close by. */
		Shot nearAxis(float distance) {
			float factor = SoulAscensionLook.nearAxisFactor(distance);
			return new Shot(clock, night, coverage, erode, opening, skirt, wisps, wispHead, key, portal, soul, core, glow,
					cone * factor, filament * factor, retract, ground, flash, reach, longFilaments);
		}
	}

	static float smooth(float t) {
		float c = Mth.clamp(t, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	/**
	 * The ascension's frame {@code age} ticks from the soul's spawn and {@code left} before its end: the clouds gather by
	 * coverage and erosion over the first 55 ticks, open wider in the resolve-up and break up from their edges in the
	 * last 25 (never thinned as a whole).
	 *
	 * @param night 0 by day to 1 at night
	 */
	public static Shot ascension(float age, float left, float night) {
		float form = smooth(age / FORM_TICKS);
		float born = smooth(age / BORN_TICKS);
		float end = smooth(left / DISSOLVE_TICKS);
		float resolve = smooth((SoulEntity.RESOLVE_UP_DURATION - left) / RESOLVE_TICKS);
		float early = smooth(age / 24.0F);
		float later = smooth((age - 24.0F) / 31.0F);
		float lights = smooth(Math.min(age / 8.0F, left / 15.0F));
		float boost = 1.0F + RESOLVE_BOOST * resolve;
		float[] reach = new float[FILAMENTS];
		for (int i = 0; i < FILAMENTS; i++) {
			reach[i] = Math.min(smooth((age - FILAMENT_FROM[i]) / FILAMENT_DROP), 1.0F);
		}
		return new Shot(age, night,
				(COVERAGE_FROM + COVERAGE_GAIN * form) * born * end,
				ERODE_FROM - ERODE_GAIN * form + (ERODE_DISSOLVED - ERODE_FULL) * (1.0F - end),
				OPENING + (OPENING_RESOLVE - OPENING) * resolve,
				smooth((age - 12.0F) / 40.0F),
				0.8F * early * (1.0F - smooth((age - 40.0F) / 25.0F)),
				0.2F + 4.8F * (0.3F + 0.7F * smooth(age / 65.0F)),
				Mth.lerp(night, KEY_DAY, KEY_NIGHT) * boost * lights,
				PORTAL * boost * lights * smooth(age / 12.0F),
				SOUL_LIGHT * smooth(age / 10.0F) * (1.0F + 0.3F * resolve) * end,
				smooth(age / 12.0F) * boost * end,
				(0.65F * early + 0.2F * later) * (1.0F + 0.5F * resolve) * end,
				smooth((age - 14.0F) / 20.0F) * (1.0F + 0.3F * resolve) * end,
				(1.0F + 0.3F * resolve) * end,
				1.0F - Mth.clamp(left / DISSOLVE_TICKS, 0.0F, 1.0F),
				GROUND_LIGHT * later * end,
				0.0F, reach, true);
	}

	/**
	 * A golden descent's frame {@code tick} ticks into it, landing at {@code ticks} (the pixel look's SoulDescentLook):
	 * the crown opens at once, the light comes down with the soul and the soul's light and glow go into the body with its
	 * form over the last ticks; the landing's flash; after it the clouds break up from their edges as at an ascension's
	 * end, gone with the pixel look ({@link SoulDescentLook#over}).
	 *
	 * @param night 0 by day to 1 at night
	 */
	public static Shot descent(float tick, int ticks, float night) {
		float open = smooth(tick / SoulDescentLook.OPEN_TICKS);
		float after = SoulDescentLook.afterFade(tick, ticks);
		float appear = smooth(tick / SoulDescentLook.APPEAR_TICKS);
		float into = 1.0F - smooth((tick - (ticks - SoulDescentLook.CROSS_FADE_TICKS)) / SoulDescentLook.CROSS_FADE_TICKS);
		float lights = after * smooth(tick / DESCENT_LIGHTS_TICKS);
		float flash = SoulDescentLook.flash(tick, ticks);
		float[] reach = new float[FILAMENTS];
		for (int i = 0; i < FILAMENTS; i++) {
			reach[i] = SoulDescentLook.filamentReach(tick, ticks, i);
		}
		float wispsOut = 1.0F - smooth((tick - (ticks - SoulDescentLook.CROSS_FADE_TICKS))
				/ (SoulDescentLook.CROSS_FADE_TICKS + 4.0F));
		return new Shot(DESCENT_CLOCK + tick, night,
				(COVERAGE_FROM + COVERAGE_GAIN) * (DESCENT_COVERAGE_FROM + (1.0F - DESCENT_COVERAGE_FROM) * open) * after,
				ERODE_FULL + DESCENT_ERODE_OPENING * (1.0F - open) + (ERODE_DISSOLVED - ERODE_FULL) * (1.0F - after),
				OPENING * (DESCENT_OPENING_FROM + (1.0F - DESCENT_OPENING_FROM) * open),
				smooth((tick - 3.0F) / 10.0F),
				DESCENT_WISPS * Math.min(appear, wispsOut),
				0.2F + 4.8F * (0.3F + 0.7F * SoulDescentLook.wispRise(tick, ticks)),
				Mth.lerp(night, KEY_DAY, KEY_NIGHT) * lights,
				PORTAL * lights,
				SOUL_LIGHT * appear * into,
				SoulDescentLook.sourceFade(tick, ticks),
				DESCENT_GLOW * appear * into,
				SoulDescentLook.veilFade(tick, ticks),
				after,
				0.0F,
				GROUND_LIGHT * smooth((tick - 10.0F) / 15.0F) * after * after + flash,
				flash, reach, true);
	}

	/** A soul's seed, the same on every client: its UUID's bits, hashed to [0, 1). It fixes the key light's azimuth. */
	public static float seed(UUID id) {
		long bits = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
		int h = (int) (bits ^ bits >>> 32);
		h ^= h >>> 16;
		h *= 0x7FEB352D;
		h ^= h >>> 15;
		h *= 0x846CA68B;
		h ^= h >>> 16;
		return (h >>> 8) / 16777216.0F;
	}

	/** The prototype's hash of an integer and a salt to [0, 1). */
	static double hash01(int k, double salt) {
		double x = Math.sin(k * 12.9898 + salt * 78.233) * 43758.5453;
		return x - Math.floor(x);
	}

	/**
	 * Writes a descending soul's values into {@code out} from {@code base}, its crown right over the body: the crown's axis
	 * relative to the camera (at the ground), the crown's height over the ground, the soul's feet, the heights of its glow,
	 * its light and the landing's flash (the body's middle), and the shot.
	 */
	public static void pack(float[] out, int base, float axisX, float groundY, float axisZ, float crown, float soulY,
			float glowY, float flashY, float seed, Shot shot) {
		shot(out, base, SoulAscensionMotion.uprightCrown(crown), crown, seed, shot);
		put(out, base + Slot.AXIS, axisX, groundY, axisZ);
		out[base + Slot.LOW] = shot.wisps() > 0.0F ? 0.0F : crown - (float) BOX_BELOW;
		out[base + Slot.SLANT] = 0.0F;
		put(out, base + Slot.WALLS, 0.0, 0.0);
		put(out, base + Slot.ANCHOR, 0.0, 0.0);
		put(out, base + Slot.SOUL_LIGHT_AT, 0.0, soulY + 1.0F);
		put(out, base + Slot.GLOW_AT, 0.0, glowY);
		out[base + Slot.FLASH_Y] = flashY;
		put(out, base + Slot.GROUND_AT, axisX, groundY + GROUND_UP, axisZ);
		put(out, base + Slot.BEAM_FOOT, 0.0, 0.0);
		put(out, base + Slot.BEAM, 0.0, 1.0);
		out[base + Slot.BEAM_TOP] = crown - (float) BASE_BELOW;
		put(out, base + Slot.BEAM_WIDTHS, 1.0, UPRIGHT_BEAM_GROWTH);
		for (int k = 0; k < PATH_NODES; k++) {
			out[base + Slot.PATH + k] = 0.0F;
		}
		out[base + Slot.RISE] = (float) STRANDS_RISE;
		for (int i = 0; i < FILAMENTS; i++) {
			SoulAscensionMotion.Line line = SoulAscensionMotion.uprightFilament(i, false, 0.0, crown, 1.0);
			put(out, base + Slot.FILAMENTS + 6 * i, line.top().x, line.top().y, line.top().z);
			put(out, base + Slot.FILAMENTS + 6 * i + 3, line.foot().x, line.foot().y, line.foot().z);
		}
		filamentsOut(out, base);
	}

	/**
	 * Where an ascending soul is and the way it takes, positions from the camera: the place of death, the soul's feet;
	 * how far it ascends, how high its crown hangs.
	 */
	public record Ascent(Vec3 anchor, float ascendYaw, float slant, SoulAscensionMotion.Span span, double crownHeight,
			Vec3 soul) {}

	/**
	 * Writes an ascending soul's values into {@code out} from {@code base}. The shaders see its cloud in a frame of its own
	 * (SoulAscensionMotion's crown), out along the way, up the crown's axis and across, whose middle is {@code crownHeight}
	 * up that axis; every point below but AXIS and GROUND_AT is in that frame.
	 *
	 * @param middle how high over the soul's feet its glow stands
	 */
	public static void pack(float[] out, int base, Ascent ascent, double middle, float seed, Shot shot) {
		double crown = ascent.crownHeight();
		SoulAscensionMotion.Span span = ascent.span();
		CrownFrame frame = SoulAscensionMotion.crown(ascent.ascendYaw(), ascent.slant(), crown, span)
				.moved(ascent.anchor());
		Vec3 origin = frame.at(0.0, -crown, 0.0);
		Vec3 up = frame.turned(new Vec3(0.0, 1.0, 0.0));
		Vec3 anchor = frame.turned(ascent.anchor().subtract(origin));
		Vec3 soul = frame.turned(ascent.soul().subtract(origin));
		Vec3 foot = frame.turned(ascent.anchor().add(SoulAscensionMotion.lightFoot(ascent.ascendYaw(), ascent.slant()))
				.subtract(origin));
		Vec3 beam = new Vec3(0.0, crown, 0.0).subtract(foot);
		Shot near = shot.nearAxis((float) SoulAscensionMotion.axisDistance(Vec3.ZERO, ascent.anchor(), frame.middle()));
		shot(out, base, frame, crown, seed, near);
		out[base + Slot.CONE] *= Mth.lerp(shot.night(), 1.0F, BEAM_NIGHT);
		put(out, base + Slot.AXIS, origin.x, origin.y, origin.z);
		// down to the soul's feet too: its form keeps the clouds behind it off only inside the box (soul_common stopAt)
		out[base + Slot.LOW] = (float) (shot.wisps() > 0.0F ? STRANDS_LOW
				: Math.min(WALLS_HEM * crown - UNDER_WALLS, soul.y - 0.5));
		out[base + Slot.SLANT] = ascent.slant();
		Vec3 eye = ascent.anchor().reverse();
		put(out, base + Slot.WALLS, shot.skirt() * SoulAscensionMotion.wallShown(eye, WALLS_UP * crown, WALLS_SIDE,
				ascent.ascendYaw(), ascent.slant(), span), shot.skirt() * SoulAscensionMotion.wallShown(eye,
						WALLS_UP * crown, -WALLS_SIDE, ascent.ascendYaw(), ascent.slant(), span));
		put(out, base + Slot.ANCHOR, anchor.x, anchor.y);
		put(out, base + Slot.SOUL_LIGHT_AT, soul.x + up.x, soul.y + up.y);
		put(out, base + Slot.GLOW_AT, soul.x + up.x * middle, soul.y + up.y * middle);
		out[base + Slot.FLASH_Y] = 0.0F;
		put(out, base + Slot.GROUND_AT, ascent.anchor().x, ascent.anchor().y + GROUND_UP, ascent.anchor().z);
		put(out, base + Slot.BEAM_FOOT, foot.x, foot.y);
		put(out, base + Slot.BEAM, beam.x / beam.length(), beam.y / beam.length());
		out[base + Slot.BEAM_TOP] = (float) (beam.length() - BASE_BELOW);
		put(out, base + Slot.BEAM_WIDTHS, SoulAscensionMotion.VEIL_RADIUS_TOP * BEAM_OF_RADIUS,
				SoulAscensionMotion.VEIL_RADIUS_FOOT * BEAM_OF_RADIUS);
		for (int k = 0; k < PATH_NODES; k++) {
			out[base + Slot.PATH + k] = (float) SoulAscensionMotion.outAt(span.rise() * k / (PATH_NODES - 1),
					ascent.slant(), span);
		}
		out[base + Slot.RISE] = (float) span.rise();
		for (int i = 0; i < FILAMENTS; i++) {
			SoulAscensionMotion.Line line = SoulAscensionMotion.filament(i, ascent.ascendYaw(), ascent.slant(), crown,
					1.0, span);
			Vec3 top = frame.turned(line.top().add(ascent.anchor()).subtract(origin));
			Vec3 end = frame.turned(line.foot().add(ascent.anchor()).subtract(origin));
			put(out, base + Slot.FILAMENTS + 6 * i, top.x, top.y, top.z);
			put(out, base + Slot.FILAMENTS + 6 * i + 3, end.x, end.y, end.z);
		}
		filamentsOut(out, base);
	}

	// how far the packed filaments stand off the light's column at most (soul_lines.glsl's reachOut): a long life's
	// short ones hang farther out than its crown's height tells; each is straight, so one of its ends lies farthest
	private static void filamentsOut(float[] out, int base) {
		Vec3 foot = new Vec3(out[base + Slot.BEAM_FOOT], out[base + Slot.BEAM_FOOT + 1], 0.0);
		Vec3 beam = new Vec3(out[base + Slot.BEAM], out[base + Slot.BEAM + 1], 0.0);
		double most = 0.0;
		for (int end = 0; end < 2 * FILAMENTS; end++) {
			int at = base + Slot.FILAMENTS + 3 * end;
			most = Math.max(most, new Vec3(out[at], out[at + 1], out[at + 2]).subtract(foot).cross(beam).length());
		}
		out[base + Slot.FILAMENTS_OUT] = (float) most;
	}

	private static void put(float[] out, int at, double x, double y) {
		out[at] = (float) x;
		out[at + 1] = (float) y;
	}

	private static void put(float[] out, int at, double x, double y, double z) {
		put(out, at, x, y);
		out[at + 2] = (float) z;
	}

	// the shot, the cloud's own frame and what its seed and clock fix, the key light (fixed in the world) turned into that
	// frame
	private static void shot(float[] out, int base, CrownFrame frame, double crown, float seed, Shot shot) {
		put(out, base + Slot.OUT, frame.out().x, frame.out().y, frame.out().z);
		put(out, base + Slot.UP, frame.up().x, frame.up().y, frame.up().z);
		out[base + Slot.CROWN] = (float) crown;
		out[base + Slot.SEED] = seed;
		out[base + Slot.CLOCK] = shot.clock();
		out[base + Slot.NIGHT] = shot.night();
		out[base + Slot.COVERAGE] = shot.coverage();
		out[base + Slot.ERODE] = shot.erode();
		out[base + Slot.OPENING] = shot.opening();
		out[base + Slot.SKIRT] = shot.skirt();
		out[base + Slot.WISPS] = shot.wisps();
		out[base + Slot.WISP_HEAD] = shot.wispHead();
		out[base + Slot.KEY] = shot.key();
		out[base + Slot.PORTAL] = shot.portal();
		out[base + Slot.SOUL] = shot.soul();
		out[base + Slot.CORE] = shot.core();
		out[base + Slot.GLOW] = shot.glow();
		out[base + Slot.CONE] = shot.cone();
		out[base + Slot.FILAMENT] = shot.filament();
		out[base + Slot.RETRACT] = shot.retract();
		out[base + Slot.GROUND] = shot.ground();
		out[base + Slot.FLASH] = shot.flash();
		for (int i = 0; i < FILAMENTS; i++) {
			out[base + Slot.REACH + i] = shot.reach()[i];
		}
		out[base + Slot.LONG_FILAMENTS] = shot.longFilaments() ? 1.0F : 0.0F;
		double az = 2.0 * Math.PI * seed;
		Vec3 key = frame.turned(new Vec3(Math.cos(KEY_ELEVATION) * Math.cos(az), Math.sin(KEY_ELEVATION),
				Math.cos(KEY_ELEVATION) * Math.sin(az)));
		put(out, base + Slot.KEY_DIR, key.x, key.y, key.z);
		out[base + Slot.NOISE_OFFSET] = 97.3F * seed;
		out[base + Slot.NOISE_OFFSET + 1] = 13.1F * seed;
		out[base + Slot.NOISE_OFFSET + 2] = 41.7F * seed;
		out[base + Slot.NOISE_TURN] = (float) (NOISE_TURN * shot.clock());
		for (int k = 0; k < 3; k++) {
			out[base + Slot.PHASES + k] = (float) (2.0 * Math.PI * hash01(k, seed * 17.0 + 5.0));
		}
		out[base + Slot.PEAK_TURN] = (float) (PEAK_TURN * shot.clock());
	}

	/**
	 * The crown's six peaks round the ring before the clock turns them (that turn is the shader's, PEAK_TURN): at the
	 * middle of each of the {@link #PEAK_TABLE} entries, the highest of the peaks there (as the prototype's Cloud.peak).
	 */
	public static float[] peakTable(float seed) {
		double[] angle = new double[PEAKS];
		double[] height = new double[PEAKS];
		double[] width = new double[PEAKS];
		for (int k = 0; k < PEAKS; k++) {
			angle[k] = 2.0 * Math.PI * (k + 0.6 * (hash01(k, seed * 31.0 + 1.0) - 0.5)) / PEAKS;
			height[k] = 0.35 + 0.65 * hash01(k, seed * 31.0 + 2.0);
			width[k] = 0.42 + 0.22 * hash01(k, seed * 31.0 + 3.0);
		}
		float[] out = new float[PEAK_TABLE];
		for (int j = 0; j < PEAK_TABLE; j++) {
			double phi = 2.0 * Math.PI * (j + 0.5) / PEAK_TABLE;
			double best = 0.0;
			for (int k = 0; k < PEAKS; k++) {
				double d = phi - angle[k] + Math.PI;
				d = d - 2.0 * Math.PI * Math.floor(d / (2.0 * Math.PI)) - Math.PI;
				best = Math.max(best, height[k] * Math.exp(-(d / width[k]) * (d / width[k])));
			}
			out[j] = (float) best;
		}
		return out;
	}

	/**
	 * Everything an ascending soul draws: the crown's tilted box, the light on the ground round the place of death with the
	 * strands and the light's foot, and the soul's glow; a block more on every side for the soul's motion within the frame.
	 */
	public static AABB bounds(Vec3 anchor, float ascendYaw, float slant, SoulAscensionMotion.Span span,
			double crownHeight, Vec3 soul) {
		Vec3 crown = anchor.add(SoulAscensionMotion.crown(ascendYaw, slant, crownHeight, span).middle());
		double tilt = Math.toRadians(SoulAscensionMotion.CROWN_TILT * slant);
		double side = BOX_R + BOX_ABOVE * Math.sin(tilt) + 1.0;
		double sink = BOX_R * Math.sin(tilt);
		AABB cloud = new AABB(crown.x - side, crown.y - BOX_BELOW - sink - 1.0, crown.z - side, crown.x + side,
				crown.y + BOX_ABOVE + sink + 1.0, crown.z + side);
		double ground = GROUND_RADIUS + 1.0;
		return cloud.minmax(new AABB(anchor.x - ground, anchor.y + GROUND_UP - ground, anchor.z - ground,
				anchor.x + ground, anchor.y + GROUND_UP + ground, anchor.z + ground))
				.minmax(new AABB(soul, soul).inflate(4.0));
	}

	/**
	 * Everything a descent draws, round the ground point on its axis: the cloud's box, the light on the ground round it, and
	 * the glow at the soul's middle ({@code middle} over its feet, which stay under the crown); a block more on every side
	 * for the soul's motion within the frame. The bloom's reach beyond it depends on the camera (SoulRealSouls.seen).
	 */
	public static AABB bounds(double axisX, double groundY, double axisZ, double crown, double middle) {
		double side = Math.max(BOX_R, GROUND_RADIUS) + 1.0;
		double below = Math.min(GROUND_UP - GROUND_RADIUS, crown - BOX_BELOW - 0.5) - 1.0;
		double above = crown + Math.max(BOX_ABOVE, middle + 2.0) + 1.0;
		return new AABB(axisX - side, groundY + below, axisZ - side, axisX + side, groundY + above, axisZ + side);
	}

	/** How much coarser than the frame the volume is marched: by the frame's height, then a divisor more a step. */
	public static int volumeDivisor(int frameHeight, int step) {
		return (frameHeight >= TALL_FRAME ? VOLUME_DIVISOR_TALL : VOLUME_DIVISOR) + Mth.clamp(step, 0, MAX_STEP);
	}

	/** The pass's budget in ms a frame at a frame size: 1.0 at 1920 x 1080 and below, 2.5 at 3840 x 2400 and above. */
	public static float budgetMs(int width, int height) {
		double t = (width * (double) height - FULL_HD_PIXELS) / (WIDE_4K_PIXELS - FULL_HD_PIXELS);
		return (float) (BUDGET_FULL_HD_MS + (BUDGET_3840_2400_MS - BUDGET_FULL_HD_MS) * Mth.clamp(t, 0.0, 1.0));
	}
}
