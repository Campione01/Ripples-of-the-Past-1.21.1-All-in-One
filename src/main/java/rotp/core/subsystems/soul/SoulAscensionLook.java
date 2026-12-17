package rotp.core.subsystems.soul;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;

/**
 * The golden ascension of a soul, after Bucciarati's in Vento Aureo: a pixel cloud crown above the place of death, stepped
 * light shafts from it to the ground, a star halo behind the soul and gold motes around it. This class is the arithmetic of
 * that look on the soul's ticks and surroundings, kept free of client classes so that the server's tests read it; the
 * client draws it (SoulAscensionFx) and emits its particles (SoulAscensionParticles).
 */
public final class SoulAscensionLook {
	/** The soul body's tint. */
	public static final int SOUL_TINT = 0xFFE866;

	public static final int OPEN_TICKS = 16;
	public static final int LIGHT_FROM_TICK = 16;
	public static final int LIGHT_TO_TICK = 40;
	public static final int CLOSE_TICKS = 25;
	public static final int HALO_BREATH_TICKS = 40;
	public static final int HALO_BREATH_RESOLVE_UP_TICKS = 16;
	public static final int CLOUD_FRAME_TICKS = 16;
	public static final int CROWN_FRAME_TICKS = 8;
	public static final int BEAM_FRAME_TICKS = 6;

	/** Light shafts never hide more than this of what lies behind them. */
	public static final float BEAM_MAX_ALPHA = 0.38F;
	/** Seen from the dying player's own soul. */
	public static final float OWN_VIEW_BEAM_MAX_ALPHA = 0.13F;
	/** Under a low ceiling. */
	public static final float LOW_CEILING_BEAM_MAX_ALPHA = 0.22F;
	static final float BEAM_ALPHA = 0.30F;
	static final float RESOLVE_UP_BOOST = 1.25F;
	/** Outer cloud ring and shafts under a dark sky (night, or a dimension without daylight). */
	public static final float DARK_SKY_FACTOR = 0.85F;

	public static final double CLOUD_HEIGHT = 10.5D;
	/** The crown stays this far above where the soul ends its rise, for souls that rise long. */
	public static final double CLOUD_ABOVE_LAST_RISE = 2.5D;
	public static final double RISE_PER_TICK = 0.04D;
	/** A ceiling lower than this puts the crown into its small form. */
	public static final double LOW_CEILING = 5.0D;

	public static final double NEAR_DISTANCE = 32.0D;
	public static final double MID_DISTANCE = 64.0D;

	public static final int MOTE_LIFETIME = 24;
	public static final int PUFF_LIFETIME = 36;
	public static final int PUFF_INTERVAL = 6;
	public static final int SOUL_PARTICLE_CAP = 30;
	public static final int SOUL_MOTE_CAP = 24;
	public static final int GLOBAL_PARTICLE_CAP = 120;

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
		/** A ceiling lower than {@link #LOW_CEILING}: a small ring under it and one narrow shaft. */
		LOW_CEILING
	}

	/** Where the crown hangs over the place of death and how bright the sky lets it be. */
	public record Site(Mode mode, double cloudHeight, float skyFactor) {}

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

	/** The crown's scale as it spreads over its first ticks. */
	public static float cloudScale(float age) {
		return 0.25F + 0.75F * Mth.clamp(age / OPEN_TICKS, 0.0F, 1.0F);
	}

	/** The crown's opacity: it forms, holds, and dissolves over the soul's last ticks. */
	public static float cloudFade(float age, float left) {
		return Math.min(Mth.clamp(age / OPEN_TICKS, 0.0F, 1.0F), Mth.clamp(left / CLOSE_TICKS, 0.0F, 1.0F));
	}

	/**
	 * How far a cloud of the rings has broken into its pixels for its opacity ({@link #cloudFade}): 0 whole, 1 half its
	 * pixels gone, 2 three quarters gone, -1 gone. Clouds form and dissolve in these dithered steps and stay opaque, since
	 * gold drawn faint over a blue sky turns grey.
	 */
	public static int cloudDissolve(float fade) {
		return fade >= 0.75F ? 0 : fade >= 0.45F ? 1 : fade >= 0.15F ? 2 : -1;
	}

	/** The glow at the crown's heart, against its full size: it opens with the clouds and closes as they dissolve. */
	public static float crownOpening(float fade) {
		return Mth.clamp(fade / 0.75F, 0.0F, 1.0F);
	}

	/** How far the shafts reach from the crown to the ground: down while they pour, back up as the soul ends. */
	public static float beamReach(float age, float left) {
		float pour = Mth.clamp((age - LIGHT_FROM_TICK) / (LIGHT_TO_TICK - LIGHT_FROM_TICK), 0.0F, 1.0F);
		return Math.min(pour, Mth.clamp(left / CLOSE_TICKS, 0.0F, 1.0F));
	}

	public static float beamAlpha(Site site, boolean ownView, boolean resolveUp) {
		float cap = ownView ? OWN_VIEW_BEAM_MAX_ALPHA
				: site.mode() == Mode.LOW_CEILING ? LOW_CEILING_BEAM_MAX_ALPHA : BEAM_MAX_ALPHA;
		return Math.min(cap, BEAM_ALPHA * (resolveUp ? RESOLVE_UP_BOOST : 1.0F) * site.skyFactor());
	}

	public static int haloBreathTicks(boolean resolveUp) {
		return resolveUp ? HALO_BREATH_RESOLVE_UP_TICKS : HALO_BREATH_TICKS;
	}

	/** Where the halo is in its breath, 0 to 1. */
	public static float haloBreath(float age, boolean resolveUp) {
		int period = haloBreathTicks(resolveUp);
		return (age % period) / period;
	}

	private static final int[] HALO_FRAMES = {0, 1, 0, 3};
	private static final int[] HALO_RESOLVE_UP_FRAMES = {2, 0, 2, 1};

	public static int haloFrame(float age, boolean resolveUp) {
		int[] frames = resolveUp ? HALO_RESOLVE_UP_FRAMES : HALO_FRAMES;
		return frames[Math.min(frames.length - 1, (int) (haloBreath(age, resolveUp) * frames.length))];
	}

	/** The halo's size against its full one, swelling and easing with its breath. */
	public static float haloScale(float age, boolean resolveUp) {
		float swell = 0.5F - 0.5F * Mth.cos(haloBreath(age, resolveUp) * Mth.TWO_PI);
		return (resolveUp ? 1.1F : 1.0F) + 0.06F * swell;
	}

	public static float haloAlpha(float soulFadeAlpha, boolean resolveUp) {
		return Mth.clamp(soulFadeAlpha / 0.75F, 0.0F, 1.0F) * (resolveUp ? 1.0F : 0.85F);
	}

	private static final int[] CROWN_FRAMES = {0, 1, 0, 3};
	private static final int[] CROWN_RESOLVE_UP_FRAMES = {2, 1, 2, 2};

	public static int crownFrame(float age, boolean resolveUp) {
		int[] frames = resolveUp ? CROWN_RESOLVE_UP_FRAMES : CROWN_FRAMES;
		return frames[Math.floorMod((int) (age / CROWN_FRAME_TICKS), frames.length)];
	}

	public static int beamFrame(float age) {
		return Math.floorMod((int) (age / BEAM_FRAME_TICKS), 4);
	}

	/** One of the two frames of a cloud of the ring; the clouds change frames out of step. */
	public static int cloudFrame(float age, int cloud) {
		return Math.floorMod((int) (age / CLOUD_FRAME_TICKS) + cloud, 2);
	}

	/** Turns of the outer and inner cloud rings, in degrees: they turn against each other. */
	public static float outerRingTurn(float age) {
		return age * 0.6F;
	}

	public static float innerRingTurn(float age) {
		return -age * 0.9F;
	}

	/** The crown's height over the place of death under an open sky. */
	public static double cloudHeight(int initialLifeSpan) {
		return Math.max(CLOUD_HEIGHT, RISE_PER_TICK * initialLifeSpan + CLOUD_ABOVE_LAST_RISE);
	}

	/**
	 * How high the first block that light does not pass stands over the place of death, searched up to {@code maxHeight};
	 * {@code Double.POSITIVE_INFINITY} without one.
	 */
	public static double ceilingHeight(BlockGetter level, double x, double anchorY, double z, double maxHeight) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(anchorY) + 1, Mth.floor(z));
		int top = Mth.floor(anchorY + maxHeight);
		for (; pos.getY() <= top; pos.move(0, 1, 0)) {
			if (level.isOutsideBuildHeight(pos)) {
				break;
			}
			if (level.getBlockState(pos).canOcclude()) {
				return pos.getY() - anchorY;
			}
		}
		return Double.POSITIVE_INFINITY;
	}

	/**
	 * @param ceiling  {@link #ceilingHeight}
	 * @param skyless  the dimension has no daylight (the Nether, the End)
	 * @param daylight 0 at night to 1 at noon
	 */
	public static Site site(double ceiling, int initialLifeSpan, boolean skyless, float daylight) {
		float sky = skyless ? DARK_SKY_FACTOR
				: 1.0F - (1.0F - DARK_SKY_FACTOR) * (1.0F - Mth.clamp(daylight, 0.0F, 1.0F));
		double open = cloudHeight(initialLifeSpan);
		if (ceiling < LOW_CEILING) {
			return new Site(Mode.LOW_CEILING, Math.max(0.6D, ceiling - 0.3D), sky);
		}
		if (ceiling < open + 1.0D) {
			return new Site(Mode.UNDER_CEILING, ceiling - 0.6D, sky);
		}
		return new Site(Mode.OPEN_SKY, open, sky);
	}

	/** Whether a soul emits a mote this tick: every other tick, every tick in its resolve-up; fewer far away, none farther. */
	public static boolean emitsMote(int tick, boolean resolveUp, Lod lod) {
		int every = (resolveUp ? 1 : 2) * (lod == Lod.MID ? 2 : 1);
		return lod != Lod.FAR && Math.floorMod(tick, every) == 0;
	}

	/** Whether the crown sheds a gold flake this tick. */
	public static boolean emitsPuff(int tick, float cloudFade, Lod lod) {
		int every = PUFF_INTERVAL * (lod == Lod.MID ? 2 : 1);
		return lod != Lod.FAR && cloudFade > 0.3F && Math.floorMod(tick, every) == 0;
	}
}
