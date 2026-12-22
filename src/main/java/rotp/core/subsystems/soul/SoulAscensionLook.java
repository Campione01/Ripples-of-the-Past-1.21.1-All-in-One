package rotp.core.subsystems.soul;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The golden ascension of a soul, after Bucciarati's in Vento Aureo and the art guide drawn from it: a sea of gold clouds
 * over the place of death, a dome of two rings with a warm light behind its opening, curtains of cloud round the soul's
 * path and two strands of gold vapour rising from the body at first; a faint warm veil and five thin filaments of light
 * from the opening to the ground; a soft glow round the soul and a few small motes and grains of mist. The clouds are
 * matter, blended over what lies behind them; the light is screened onto it, so that it never turns grey against a night
 * sky nor burns white against a bright one. As they fade in or out, the clouds give off light of their own, screened on
 * too: a thin cloud melts into light instead of greying the sky behind it.
 * This class is the arithmetic of that look on the soul's ticks and surroundings, kept free of client classes so that
 * the server's tests read it; the client draws it (SoulAscensionFx) and emits its particles (SoulAscensionParticles).
 */
public final class SoulAscensionLook {
	/** The soul body's tint, and the paler gold it reaches in the resolve-up. */
	public static final int SOUL_TINT = 0xFFEB7A;
	public static final int SOUL_TINT_RESOLVE_UP = 0xFFF8D6;

	/** The look's atlas, 128 texels square. */
	public static final String ATLAS_PATH = "textures/entity/soul/soul_ascension.png";
	/** The clouds' light: the atlas's cloud, curtain and strand cells again, premultiplied, nothing else. */
	public static final String GLOW_ATLAS_PATH = "textures/entity/soul/soul_ascension_glow.png";
	public static final int ATLAS_SIZE = 128;

	/** The atlas cells, in texels. */
	public enum Cell {
		GLOW(0, 0, 24, 32), GLOW_RESOLVE_UP(24, 0, 24, 32),
		SOURCE(48, 0, 32, 32), SOURCE_RESOLVE_UP(80, 0, 32, 32),
		VEIL(112, 0, 16, 32),
		SOURCE_BACK(0, 32, 32, 32),
		FILAMENT_0(32, 32, 8, 32), FILAMENT_1(40, 32, 8, 32), FILAMENT_2(48, 32, 8, 32), FILAMENT_3(56, 32, 8, 32),
		WISP_0(64, 32, 8, 32), WISP_1(72, 32, 8, 32),
		CLOUD_0(0, 64, 32, 16), CLOUD_1(32, 64, 32, 16), CLOUD_2(64, 64, 32, 16),
		CLOUD_BRIGHT_0(0, 80, 32, 16), CLOUD_BRIGHT_1(32, 80, 32, 16), CLOUD_BRIGHT_2(64, 80, 32, 16),
		CURTAIN_0(0, 96, 32, 22), CURTAIN_1(32, 96, 32, 22),
		CURTAIN_BRIGHT_0(64, 96, 32, 22), CURTAIN_BRIGHT_1(96, 96, 32, 22);

		public final int u;
		public final int v;
		public final int width;
		public final int height;

		Cell(int u, int v, int width, int height) {
			this.u = u;
			this.v = v;
			this.width = width;
			this.height = height;
		}

		private static final Cell[] CLOUDS = {CLOUD_0, CLOUD_1, CLOUD_2};
		private static final Cell[] BRIGHT_CLOUDS = {CLOUD_BRIGHT_0, CLOUD_BRIGHT_1, CLOUD_BRIGHT_2};
		private static final Cell[] CURTAINS = {CURTAIN_0, CURTAIN_1};
		private static final Cell[] BRIGHT_CURTAINS = {CURTAIN_BRIGHT_0, CURTAIN_BRIGHT_1};
		private static final Cell[] FILAMENTS = {FILAMENT_0, FILAMENT_1, FILAMENT_2, FILAMENT_3};

		public static Cell cloud(int cloud, boolean bright) {
			return (bright ? BRIGHT_CLOUDS : CLOUDS)[Math.floorMod(cloud, 3)];
		}

		public static Cell curtain(int curtain, boolean bright) {
			return (bright ? BRIGHT_CURTAINS : CURTAINS)[Math.floorMod(curtain, 2)];
		}

		public static Cell filament(int frame) {
			return FILAMENTS[Math.floorMod(frame, 4)];
		}
	}

	// the timeline, in ticks from the spawn (age) or before the end (left)
	/** The dome comes out of a haze to 0.55 of its opacity and 0.82 to its full size... */
	public static final int FORM_TICKS = 22;
	/** ...then gathers to its full opacity, the light behind it to its full brightness. */
	public static final int FULL_TICKS = 36;
	public static final int CURTAIN_FROM_TICK = 22;
	public static final int CURTAIN_TO_TICK = 52;
	public static final int WISP_PEAK_TICK = 14;
	public static final int WISP_FADE_FROM_TICK = 30;
	public static final int WISP_TICKS = 65;
	public static final int VEIL_FROM_TICK = 22;
	public static final int VEIL_TO_TICK = 40;
	/** The filaments' tick of setting out, thinnest first, and how long each takes to reach down. */
	private static final int[] FILAMENT_FROM_TICK = {16, 19, 26, 31, 36};
	public static final int FILAMENT_DROP_TICKS = 14;
	/** The last ticks, in which everything spreads, brightens and thins out to nothing. */
	public static final int DISSOLVE_TICKS = 25;
	/** The soul's tint reaches its paler gold over these first ticks of the resolve-up. */
	public static final int TINT_TICKS = 20;
	public static final int GLOW_BREATH_TICKS = 48;
	public static final int GLOW_BREATH_RESOLVE_UP_TICKS = 24;
	public static final int FILAMENT_FRAME_TICKS = 6;
	public static final int FILAMENT_FRAME_RESOLVE_UP_TICKS = 4;
	private static final int[] FILAMENT_BREATH_TICKS = {36, 44, 52, 40, 48};

	// opacities by day; the cloud sheets are near opaque inside, so these are the sheets' own
	public static final float INNER_CLOUD_ALPHA = 0.74F;
	public static final float OUTER_CLOUD_ALPHA = 0.64F;
	public static final float CURTAIN_ALPHA = 0.45F;
	public static final float WISP_ALPHA = 0.48F;
	public static final float FORMING_DOME_ALPHA = 0.55F;
	public static final float FORMING_DOME_SCALE = 0.82F;
	public static final float FORMING_SOURCE_ALPHA = 0.74F;
	public static final float FILAMENT_ALPHA = 0.55F;
	public static final float VEIL_ALPHA = 0.15F;
	public static final float RESOLVE_UP_VEIL_ALPHA = 0.20F;
	public static final float RESOLVE_UP_FILAMENT_BOOST = 1.25F;
	public static final float RESOLVE_UP_SOURCE_SCALE = 1.12F;
	public static final float DISSOLVE_SPREAD = 1.12F;
	// at night: the clouds a little deeper and fainter, the light warmer (GUIDE B.6); the filaments brighter and the veil
	// fainter than GUIDE's 0.34 and 0.11: faint warm light on a dark sky reads as brown or grey smoke, not as light
	public static final float NIGHT_CLOUD_ALPHA = 0.84F;
	public static final float NIGHT_FILAMENT_ALPHA = 0.90F;
	public static final float NIGHT_VEIL_ALPHA = 0.06F;
	public static final float NIGHT_SOURCE_FACTOR = 0.78F / 0.88F;
	public static final float NIGHT_GLOW_FACTOR = 0.38F / 0.42F;
	/** A fading cloud's light comes up over the first share of its opacity; above it, opacity and light add up to full. */
	public static final float CLOUD_GLOW_RAMP = 0.15F;
	/** Vertex colours at night: the clouds' and the sky light's (also the clouds' own light). */
	public static final Tint NIGHT_CLOUD_TINT = new Tint(1.0F, 0.94F, 0.80F);
	public static final Tint NIGHT_BEAM_TINT = new Tint(1.0F, 0.88F, 0.55F);
	/** Within this distance of the light's axis (SoulAscensionMotion.axisDistance) it keeps to {@link #NEAR_AXIS_BEAM_FACTOR}. */
	public static final float NEAR_AXIS_DISTANCE = 2.5F;
	public static final float NEAR_AXIS_BEAM_FACTOR = 0.32F;
	// the factor eases in over a block about that distance, so that walking past it does not switch the light
	private static final float NEAR_AXIS_EASE = 0.5F;

	public static final double CLOUD_HEIGHT = 10.5D;
	/** A ceiling lower than this puts the crown into its small form. */
	public static final double LOW_CEILING = 5.0D;
	/** How far the crown reaches out from its axis: the outer ring (2.35 out, sheets 4.4 wide), spread at the end. */
	public static final double CROWN_REACH = (2.35D + 2.2D) * DISSOLVE_SPREAD + 0.4D;

	public static final double NEAR_DISTANCE = 32.0D;
	public static final double MID_DISTANCE = 64.0D;

	public static final int MOTE_LIFETIME = 24;
	public static final int DUST_LIFETIME = 36;
	public static final int DUST_INTERVAL = 3;
	public static final int SOUL_PARTICLE_CAP = 36;
	public static final int SOUL_MOTE_CAP = 24;
	public static final int GLOBAL_PARTICLE_CAP = 120;
	/** The motes and grains of mist the soul leaves as it ends. */
	public static final int END_MOTES = 14;
	public static final int END_DUST = 6;

	private SoulAscensionLook() {}

	public enum Lod {
		NEAR, MID, FAR;

		public static Lod of(double distance) {
			return distance <= NEAR_DISTANCE ? NEAR : distance <= MID_DISTANCE ? MID : FAR;
		}
	}

	public enum Mode {
		/** The full crown at its height. */
		OPEN_SKY,
		/** A ceiling below the crown's height: the crown hangs just under it. */
		UNDER_CEILING,
		/** A ceiling lower than {@link #LOW_CEILING}: a small ring under it and one filament. */
		LOW_CEILING
	}

	/**
	 * Where the crown hangs over the place of death and how dark the sky is behind it.
	 *
	 * @param night 0 by day to 1 at night or in a dimension without daylight
	 */
	public record Site(Mode mode, double cloudHeight, float night) {}

	/** A vertex colour. */
	public record Tint(float r, float g, float b) {
		public static final Tint WHITE = new Tint(1.0F, 1.0F, 1.0F);

		Tint toward(Tint night, float t) {
			return new Tint(Mth.lerp(t, r, night.r), Mth.lerp(t, g, night.g), Mth.lerp(t, b, night.b));
		}
	}

	/**
	 * The clouds' colour: a deeper gold at night, kept as they fade (a paler gold would read as grey smoke in the dark; the
	 * light they give off as they fade brightens them instead, {@link #cloudGlow}).
	 */
	public static Tint cloudTint(Site site) {
		return Tint.WHITE.toward(NIGHT_CLOUD_TINT, site.night());
	}

	/**
	 * The veil's, the filaments' and the fading clouds' light: warmer against a night sky, so that it never reads as a grey
	 * beam or brown smoke.
	 */
	public static Tint beamTint(Site site) {
		return Tint.WHITE.toward(NIGHT_BEAM_TINT, site.night());
	}

	/**
	 * The light a cloud gives off at {@code fade} of its full opacity, against that opacity: none at full strength nor
	 * once gone; from {@link #CLOUD_GLOW_RAMP} up, what the cloud has lost in opacity, so that a fading cloud keeps its
	 * brightness and turns into light rather than into a thin veil over the sky; below, it goes out with the cloud.
	 */
	public static float cloudGlow(float fade) {
		float f = Mth.clamp(fade, 0.0F, 1.0F);
		return Math.min(1.0F, f / CLOUD_GLOW_RAMP) * (1.0F - f);
	}

	/**
	 * Quads of each part of the look at a distance (26 near, 12 at middle distance, 2 far): the dome's inner and outer
	 * ring, the curtains, the rising strands, the light and its backing, the veil's planes, the filaments, the glow.
	 */
	public record Layout(int innerClouds, int outerClouds, int curtains, int wisps, int sourceQuads, int veilPlanes,
			int filaments, int glow) {
		public int quads() {
			return innerClouds + outerClouds + curtains + wisps + sourceQuads + veilPlanes + filaments + glow;
		}
	}

	private static final Layout NEAR_LAYOUT = new Layout(5, 5, 4, 2, 2, 2, 5, 1);
	private static final Layout MID_LAYOUT = new Layout(3, 3, 0, 0, 1, 1, 3, 1);
	private static final Layout FAR_LAYOUT = new Layout(0, 1, 0, 0, 1, 0, 0, 0);
	private static final Layout LOW_CEILING_LAYOUT = new Layout(5, 0, 0, 0, 1, 0, 1, 1);

	public static Layout layout(Lod lod, boolean lowCeiling) {
		return lowCeiling ? LOW_CEILING_LAYOUT : lod == Lod.NEAR ? NEAR_LAYOUT : lod == Lod.MID ? MID_LAYOUT : FAR_LAYOUT;
	}

	/** Ticks since the soul's spawn, partial ticks in. */
	public static float age(int initialLifeSpan, int lifeSpanLeft, float partialTick) {
		return Math.max(0.0F, initialLifeSpan - lifeSpanLeft + partialTick);
	}

	/** Ticks left of the soul's life, partial ticks in. */
	public static float left(int lifeSpanLeft, float partialTick) {
		return Math.max(0.0F, lifeSpanLeft - partialTick);
	}

	public static boolean isResolveUp(float left) {
		return left > 0.0F && left <= SoulEntity.RESOLVE_UP_DURATION;
	}

	private static float smooth(float t) {
		float c = Mth.clamp(t, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	/** Everything thins out smoothly over the last ticks, 1 to 0: never broken into pixels. */
	public static float dissolveFade(float left) {
		return smooth(left / DISSOLVE_TICKS);
	}

	/** How far into the dissolve, 0 before it to 1 at the end. */
	public static float dissolve(float left) {
		return 1.0F - Mth.clamp(left / DISSOLVE_TICKS, 0.0F, 1.0F);
	}

	/** The crown's size: it unfolds from a haze a little smaller, and spreads a little as it dissolves. */
	public static float domeScale(float age, float left) {
		float open = FORMING_DOME_SCALE + (1.0F - FORMING_DOME_SCALE) * smooth(age / FORM_TICKS);
		return open * (1.0F + (DISSOLVE_SPREAD - 1.0F) * dissolve(left));
	}

	/** The dome's opacity against its full one: 0.55 as it forms, full after, thinning out at the end. */
	public static float domeFade(float age, float left) {
		float form = age < FORM_TICKS ? FORMING_DOME_ALPHA * age / FORM_TICKS
				: Mth.lerp(Mth.clamp((age - FORM_TICKS) / (FULL_TICKS - FORM_TICKS), 0.0F, 1.0F), FORMING_DOME_ALPHA, 1.0F);
		return form * dissolveFade(left);
	}

	/** The curtains' opacity against their full one: they come round the soul's path once the dome stands. */
	public static float curtainFade(float age, float left) {
		return smooth((age - CURTAIN_FROM_TICK) / (CURTAIN_TO_TICK - CURTAIN_FROM_TICK)) * dissolveFade(left);
	}

	/** The rising strands' opacity: up by tick 14, handing over to the curtains after tick 30, gone at 65. */
	public static float wispAlpha(float age) {
		if (age >= WISP_TICKS) {
			return 0.0F;
		}
		float in = Mth.clamp(age / WISP_PEAK_TICK, 0.0F, 1.0F);
		float out = 1.0F - smooth((age - WISP_FADE_FROM_TICK) / (WISP_TICKS - WISP_FADE_FROM_TICK));
		return WISP_ALPHA * Math.min(in, out);
	}

	/** How far the strands have risen, 0 at the body to 1 under the curtains. */
	public static float wispRise(float age) {
		return smooth(age / WISP_TICKS);
	}

	/**
	 * The light behind the opening against its full brightness: it comes up with the dome and goes out with it, a little
	 * ahead (the square of the dome's fade), so that it never shines on alone in a thinning crown.
	 */
	public static float sourceFade(float age, float left) {
		float form = age < FORM_TICKS ? FORMING_SOURCE_ALPHA * age / FORM_TICKS
				: Mth.lerp(Mth.clamp((age - FORM_TICKS) / (FULL_TICKS - FORM_TICKS), 0.0F, 1.0F), FORMING_SOURCE_ALPHA,
						1.0F);
		float fade = dissolveFade(left);
		return form * fade * fade;
	}

	/** The light's size: its heart widens in the resolve-up. */
	public static float sourceScale(float left) {
		if (!isResolveUp(left)) {
			return 1.0F;
		}
		return 1.0F + (RESOLVE_UP_SOURCE_SCALE - 1.0F) * smooth((SoulEntity.RESOLVE_UP_DURATION - left) / 10.0F);
	}

	public static float sourceNightFactor(Site site) {
		return Mth.lerp(site.night(), 1.0F, NIGHT_SOURCE_FACTOR);
	}

	/** How much of the cloud opacity the sky leaves: a little less against a night sky. */
	public static float cloudNightFactor(Site site) {
		return Mth.lerp(site.night(), 1.0F, NIGHT_CLOUD_ALPHA);
	}

	/** The sky light near the crown's axis, 0.32 within 2.5 blocks of it (and from the soul itself), 1 beyond. */
	public static float nearAxisFactor(float axisDistance) {
		float t = Mth.clamp((axisDistance - (NEAR_AXIS_DISTANCE - NEAR_AXIS_EASE)) / (2.0F * NEAR_AXIS_EASE), 0.0F, 1.0F);
		return Mth.lerp(t, NEAR_AXIS_BEAM_FACTOR, 1.0F);
	}

	public static int filaments() {
		return FILAMENT_FROM_TICK.length;
	}

	/** How far filament {@code index} reaches down, 0 to 1: one after another from tick 16, back up as the soul ends. */
	public static float filamentReach(float age, float left, int index) {
		float drop = smooth((age - FILAMENT_FROM_TICK[index]) / FILAMENT_DROP_TICKS);
		return Math.min(drop, Mth.clamp(left / DISSOLVE_TICKS, 0.0F, 1.0F));
	}

	/** A filament's opacity: up to 0.55 by day, 0.90 at night, each breathing at its own pace. */
	public static float filamentAlpha(Site site, boolean resolveUp, float age, float left, int index,
			float axisDistance) {
		float peak = Math.min(1.0F, Mth.lerp(site.night(), FILAMENT_ALPHA, NIGHT_FILAMENT_ALPHA)
				* (resolveUp ? RESOLVE_UP_FILAMENT_BOOST : 1.0F));
		int period = FILAMENT_BREATH_TICKS[index];
		float breath = 0.85F + 0.15F * Mth.sin((age / period + index * 0.37F) * Mth.TWO_PI);
		return peak * breath * dissolveFade(left) * nearAxisFactor(axisDistance) * fadeOfLowCeiling(site);
	}

	/**
	 * The veil's opacity: 0.15 by day, 0.06 at night, 0.20 (0.08) in the resolve-up; at the end it goes out with the light,
	 * ahead of the clouds and the filaments, which draw back up: left alone in the dark it would read as smoke.
	 */
	public static float veilAlpha(Site site, boolean resolveUp, float age, float left, float axisDistance) {
		float day = resolveUp ? RESOLVE_UP_VEIL_ALPHA : VEIL_ALPHA;
		float alpha = Mth.lerp(site.night(), day, day * NIGHT_VEIL_ALPHA / VEIL_ALPHA);
		float fade = dissolveFade(left);
		return alpha * smooth((age - VEIL_FROM_TICK) / (VEIL_TO_TICK - VEIL_FROM_TICK)) * fade * fade
				* nearAxisFactor(axisDistance);
	}

	private static float fadeOfLowCeiling(Site site) {
		return site.mode() == Mode.LOW_CEILING ? 0.7F : 1.0F;
	}

	public static int filamentFrame(float age, int index, boolean resolveUp) {
		return Math.floorMod((int) (age / (resolveUp ? FILAMENT_FRAME_RESOLVE_UP_TICKS : FILAMENT_FRAME_TICKS)) + index, 4);
	}

	/**
	 * Whether a cloud shows its brighter sheet: the inner ring one cloud after another as the resolve-up begins, all of
	 * them as the dissolve begins, so the gold steps up to cream instead of jumping.
	 */
	public static boolean brightCloud(float left, int cloud, boolean innerRing) {
		if (innerRing && left <= SoulEntity.RESOLVE_UP_DURATION - 2 * cloud) {
			return true;
		}
		return left <= DISSOLVE_TICKS - 2 * cloud;
	}

	/** The soul body's tint at {@code left}: its warm gold, paling over the resolve-up's first ticks. */
	public static int soulTint(float left) {
		float t = isResolveUp(left) ? smooth((SoulEntity.RESOLVE_UP_DURATION - left) / TINT_TICKS) : 0.0F;
		int r = Math.round(Mth.lerp(t, SOUL_TINT >> 16 & 0xFF, SOUL_TINT_RESOLVE_UP >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, SOUL_TINT >> 8 & 0xFF, SOUL_TINT_RESOLVE_UP >> 8 & 0xFF));
		int b = Math.round(Mth.lerp(t, SOUL_TINT & 0xFF, SOUL_TINT_RESOLVE_UP & 0xFF));
		return r << 16 | g << 8 | b;
	}

	public static int glowBreathTicks(boolean resolveUp) {
		return resolveUp ? GLOW_BREATH_RESOLVE_UP_TICKS : GLOW_BREATH_TICKS;
	}

	/** The glow's size against its full one: 0.95 to 1.05 at rest, 1.00 to 1.12 in the resolve-up. */
	public static float glowScale(float age, boolean resolveUp) {
		float wave = Mth.sin(age / glowBreathTicks(resolveUp) * Mth.TWO_PI);
		return resolveUp ? 1.06F + 0.06F * wave : 1.0F + 0.05F * wave;
	}

	public static float glowAlpha(float soulFadeAlpha, Site site) {
		return Mth.clamp(soulFadeAlpha / 0.75F, 0.0F, 1.0F) * Mth.lerp(site.night(), 1.0F, NIGHT_GLOW_FACTOR);
	}

	/** Turns of the dome's inner and outer rings, in degrees: they turn slowly against each other. */
	public static float innerRingTurn(float age) {
		return age * 0.18F;
	}

	public static float outerRingTurn(float age) {
		return -age * 0.12F;
	}

	/**
	 * Whether light does not pass a block: one that occludes (slabs and stairs too, whose light block is less) or that
	 * stops all light (tinted glass, which does not occlude).
	 */
	static boolean stopsLight(BlockGetter level, BlockPos pos) {
		if (level.isOutsideBuildHeight(pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		return state.canOcclude() || state.getLightBlock(level, pos) >= level.getMaxLightLevel();
	}

	/**
	 * How high the first block that light does not pass stands over the place of death, searched up to {@code maxHeight};
	 * {@code Double.POSITIVE_INFINITY} without one.
	 */
	public static double ceilingHeight(BlockGetter level, double x, double anchorY, double z, double maxHeight) {
		return SoulAscensionMotion.ceiling(SoulAscensionMotion.Obstacles.in(level), x, anchorY, z, anchorY, maxHeight);
	}

	private static float night(boolean skyless, float daylight) {
		return skyless ? 1.0F : 1.0F - Mth.clamp(daylight, 0.0F, 1.0F);
	}

	/**
	 * Where a crown hangs right over a body (a soul's descent).
	 *
	 * @param ceiling  {@link #ceilingHeight}
	 * @param skyless  the dimension has no daylight (the Nether, the End)
	 * @param daylight 0 at night to 1 at noon
	 */
	public static Site site(double ceiling, boolean skyless, float daylight) {
		float night = night(skyless, daylight);
		if (ceiling < LOW_CEILING) {
			return new Site(Mode.LOW_CEILING, Math.max(0.6D, ceiling - 0.3D), night);
		}
		if (ceiling < CLOUD_HEIGHT + 1.0D) {
			return new Site(Mode.UNDER_CEILING, ceiling - 0.6D, night);
		}
		return new Site(Mode.OPEN_SKY, CLOUD_HEIGHT, night);
	}

	/**
	 * Where an ascending soul's crown hangs: in the form its course chose, {@code crownHeight} over the place of death
	 * ({@link SoulAscensionMotion#mode}, {@link SoulAscensionMotion#crownHeight}).
	 */
	public static Site ascensionSite(Mode mode, double crownHeight, boolean skyless, float daylight) {
		return new Site(mode, crownHeight, night(skyless, daylight));
	}

	/**
	 * Whether a soul emits a mote this tick: two ticks in three (16 alive), every tick in its resolve-up (24 alive); half
	 * as many at middle distance, none far.
	 */
	public static boolean emitsMote(int tick, boolean resolveUp, Lod lod) {
		if (lod == Lod.FAR) {
			return false;
		}
		boolean near = resolveUp || Math.floorMod(tick, 3) != 2;
		return lod == Lod.MID ? near && Math.floorMod(tick, 2) == 0 : near;
	}

	/** Grains of mist the clouds shed this tick: one every third tick while they stand, two as they dissolve. */
	public static int dustThisTick(int tick, float domeFade, boolean dissolving, Lod lod) {
		int every = DUST_INTERVAL * (lod == Lod.MID ? 2 : 1);
		if (lod == Lod.FAR || domeFade <= 0.3F && !dissolving || Math.floorMod(tick, every) != 0) {
			return 0;
		}
		return dissolving ? 2 : 1;
	}
}
