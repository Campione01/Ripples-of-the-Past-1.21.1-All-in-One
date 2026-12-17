package rotp.core.subsystems.soul;

import net.minecraft.util.Mth;

/**
 * The golden descent of a soul onto its body (rotp.core.api.soul.SoulDescent): the golden ascension played backward and
 * faster. The crown of gold clouds opens over the body, the warm light behind it and its filaments shine down, and the
 * soul comes down the light from {@link #START_HEIGHT} blocks up, slowing as it lands; over its last ticks it fades
 * into the body, which fades in under one warm flash; then the clouds and the light thin out as they do at the end of an
 * ascension. Ticks count from the descent's start; {@code ticks} is its length, landing included. Kept free of client
 * classes so that the client's smoke tests and the server read the same numbers.
 */
public final class SoulDescentLook {
	/** The soul's height over the body's feet as it comes out of the light. */
	public static final double START_HEIGHT = 9.0D;
	/** The soul stays at least this far under the crown. */
	public static final double UNDER_THE_CROWN = 1.5D;
	/** The crown and its light open over these first ticks. */
	public static final int OPEN_TICKS = 8;
	/** The soul shows over its first ticks... */
	public static final int APPEAR_TICKS = 6;
	/** ...and hands over to the body over its last before landing. */
	public static final int CROSS_FADE_TICKS = 6;
	/** The flash rises over the last ticks before landing and falls after it. */
	public static final int FLASH_RISE_TICKS = 3;
	public static final int FLASH_FALL_TICKS = 8;
	/** After landing, the clouds and the light thin out over these ticks. */
	public static final int AFTER_TICKS = 20;
	public static final float SOUL_ALPHA = 0.75F;
	public static final float WISP_ALPHA = SoulAscensionLook.WISP_ALPHA;
	private static final int CURTAIN_FROM_TICK = 3;
	private static final int CURTAIN_TICKS = 10;
	private static final int SOURCE_FROM_TICK = 2;
	private static final int SOURCE_TICKS = 10;
	private static final int VEIL_FROM_TICK = 5;
	private static final int VEIL_TICKS = 10;
	/** The filaments' tick of setting out, and how long each takes to reach down: twice as fast as an ascension's. */
	private static final int[] FILAMENT_FROM_TICK = {3, 5, 7, 9, 11};
	private static final int FILAMENT_DROP_TICKS = 7;

	private SoulDescentLook() {}

	private static float smooth(float t) {
		float c = Mth.clamp(t, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	public static boolean landed(float tick, int ticks) {
		return tick >= ticks;
	}

	/** Whether the look is over, the clouds and the light gone. */
	public static boolean over(float tick, int ticks) {
		return tick >= ticks + AFTER_TICKS;
	}

	/** How far the clouds and the light have thinned out after the landing, 1 before it to 0 when they are gone. */
	public static float afterFade(float tick, int ticks) {
		return 1.0F - smooth((tick - ticks) / AFTER_TICKS);
	}

	/** Where the soul starts: {@link #START_HEIGHT} over the feet, under a low crown less. */
	public static double startHeight(double crownHeight) {
		return Math.max(0.0D, Math.min(START_HEIGHT, crownHeight - UNDER_THE_CROWN));
	}

	/** The soul's height over the feet: easing out of the light and slowing down to land at the descent's end. */
	public static double soulHeight(float tick, int ticks, double crownHeight) {
		return startHeight(crownHeight) * (1.0D - smooth(tick / ticks));
	}

	/** The soul form's opacity: it shows as it comes out of the light and fades into the body over its last ticks. */
	public static float soulAlpha(float tick, int ticks) {
		if (tick >= ticks) {
			return 0.0F;
		}
		float in = Mth.clamp(tick / APPEAR_TICKS, 0.0F, 1.0F);
		float out = 1.0F - smooth((tick - (ticks - CROSS_FADE_TICKS)) / CROSS_FADE_TICKS);
		return SOUL_ALPHA * Math.min(in, out);
	}

	/** The body's opacity: hidden while its soul comes down, fading in over the last ticks, whole from the landing. */
	public static float bodyAlpha(float tick, int ticks) {
		return tick >= ticks ? 1.0F : smooth((tick - (ticks - CROSS_FADE_TICKS)) / CROSS_FADE_TICKS);
	}

	/** The warm flash at the landing, 0 to 1: up over its last ticks, down after it. */
	public static float flash(float tick, int ticks) {
		if (tick < ticks) {
			return smooth((tick - (ticks - FLASH_RISE_TICKS)) / FLASH_RISE_TICKS);
		}
		return 1.0F - smooth((tick - ticks) / FLASH_FALL_TICKS);
	}

	/** The soul form's tint: its warm gold, paling to the resolve-up's as it reaches the body. */
	public static int soulTint(float tick, int ticks) {
		float t = smooth((tick - (ticks - CROSS_FADE_TICKS - 4)) / (CROSS_FADE_TICKS + 4));
		int from = SoulAscensionLook.SOUL_TINT;
		int to = SoulAscensionLook.SOUL_TINT_RESOLVE_UP;
		int r = Math.round(Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF));
		int b = Math.round(Mth.lerp(t, from & 0xFF, to & 0xFF));
		return r << 16 | g << 8 | b;
	}

	/** The crown's opacity against its full one: open within {@link #OPEN_TICKS}, thinning out after the landing. */
	public static float domeFade(float tick, int ticks) {
		return smooth(tick / OPEN_TICKS) * afterFade(tick, ticks);
	}

	/** The crown's size: it opens from 0.82 of it, and spreads by 1.12 as it thins out. */
	public static float domeScale(float tick, int ticks) {
		float open = SoulAscensionLook.FORMING_DOME_SCALE + (1.0F - SoulAscensionLook.FORMING_DOME_SCALE) * smooth(tick / OPEN_TICKS);
		return open * (1.0F + (SoulAscensionLook.DISSOLVE_SPREAD - 1.0F) * (1.0F - afterFade(tick, ticks)));
	}

	public static float curtainFade(float tick, int ticks) {
		return smooth((tick - CURTAIN_FROM_TICK) / CURTAIN_TICKS) * afterFade(tick, ticks);
	}

	/** The light behind the opening: up within ten ticks, going out a little ahead of the clouds after the landing. */
	public static float sourceFade(float tick, int ticks) {
		float after = afterFade(tick, ticks);
		return smooth((tick - SOURCE_FROM_TICK) / SOURCE_TICKS) * after * after;
	}

	/** The veil: up within fifteen ticks, going out with the light after the landing. */
	public static float veilFade(float tick, int ticks) {
		float after = afterFade(tick, ticks);
		return smooth((tick - VEIL_FROM_TICK) / VEIL_TICKS) * after * after;
	}

	public static int filaments() {
		return FILAMENT_FROM_TICK.length;
	}

	/** How far filament {@code index} reaches down, 0 to 1: one after another from tick 3, back up after the landing. */
	public static float filamentReach(float tick, int ticks, int index) {
		float drop = smooth((tick - FILAMENT_FROM_TICK[index]) / FILAMENT_DROP_TICKS);
		return Math.min(drop, 1.0F - Mth.clamp((tick - ticks) / AFTER_TICKS, 0.0F, 1.0F));
	}

	/** The strands of gold vapour: they come down beside the soul and sink into the body as it lands. */
	public static float wispAlpha(float tick, int ticks) {
		float in = Mth.clamp(tick / OPEN_TICKS, 0.0F, 1.0F);
		float out = 1.0F - smooth((tick - (ticks - CROSS_FADE_TICKS)) / (CROSS_FADE_TICKS + 4));
		return WISP_ALPHA * Math.min(in, out);
	}

	/** How high the strands hang, 1 under the curtains to 0 at the body: the ascension's rise, backward. */
	public static float wispRise(float tick, int ticks) {
		return 1.0F - smooth(tick / ticks);
	}

	/** The clouds take their brighter sheets as they thin out, as at the end of an ascension. */
	public static boolean brightClouds(float tick, int ticks) {
		return tick >= ticks;
	}

	/** Motes the descent sheds this tick: one every other tick round the soul, ten at the landing. */
	public static int motesThisTick(int tick, int ticks) {
		if (tick == ticks) {
			return 10;
		}
		return tick < ticks && tick % 2 == 0 ? 1 : 0;
	}
}
