package rotp.core.powersystem.standpower.entity;

import net.minecraft.util.Mth;

/**
 * How the arms of the arms' mode (owner, R778 #802: the Stand's bar opened with the Stand HUD key while the Stand is away)
 * come and go: out of the shoulders with the blow, a short rest once it is over, so that quick clicks do not flicker, then
 * back to the shoulders, a little smaller and fainter with every tick. Arms a skill brings out keep 1.16's times. No client
 * class here, so server gametests can run it.
 */
public final class ArmsModeMotion {
	public static final int OUT_TICKS = 3;
	public static final int REST_TICKS = 4;
	public static final int BACK_TICKS = 6;
	/** The arms' size at the shoulder, where they come from and go to. */
	public static final float SCALE_AT_SHOULDER = 0.8F;

	private ArmsModeMotion() {}

	/** How far the arms are out after another client tick: 0 at the shoulder and unseen, 1 all out. */
	public static float next(float extent, boolean goingBack) {
		return Mth.clamp(goingBack ? extent - 1.0F / BACK_TICKS : extent + 1.0F / OUT_TICKS, 0.0F, 1.0F);
	}

	public static float scale(float extent) {
		return Mth.lerp(extent, SCALE_AT_SHOULDER, 1.0F);
	}
}
