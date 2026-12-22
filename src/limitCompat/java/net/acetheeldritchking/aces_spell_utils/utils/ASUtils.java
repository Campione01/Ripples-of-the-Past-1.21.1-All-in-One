package net.acetheeldritchking.aces_spell_utils.utils;

import net.minecraft.util.Mth;

public final class ASUtils {
	private ASUtils() {}

	public static float basicDamageCap(float amount, float min, float max) { return Mth.clamp(amount, min, max); }
}
