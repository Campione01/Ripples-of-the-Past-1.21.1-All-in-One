package rotp.core.subsystems.scale;

import java.math.BigDecimal;

/** The growth curve has unit slope at the knee. Zero overflow selects a hard cap. */
public final class BodyScaleMath {
	private BodyScaleMath() {}

	public static double largeSpecies(double species, double threshold) {
		return species >= threshold ? species : 1;
	}

	public static double growth(double size, double knee, double overflow) {
		if (size <= knee) return size;
		return overflow == 0 ? knee : knee - overflow * Math.expm1(-(size - knee) / overflow);
	}

	public static float stats(double direct, double species, double juvenile, double small,
			double floor, double knee, double overflow) {
		double up = species * Math.max(1, direct);
		double shrink = Math.clamp(direct, floor, 1);
		return (float) Math.max(floor, growth(up, knee, overflow) * shrink * juvenile * small);
	}

	public static float incoming(double body, boolean momentum, boolean bypass, boolean symmetric,
			double normalCap, double momentumCap) {
		if (bypass) return 1;
		if (momentum) return (float) Math.min(momentumCap, body);
		return body > 1 && !symmetric ? 1 : (float) Math.min(normalCap, 1 / body);
	}

	/** A size factor read from a save or a packet; 1 for one that is missing, zero, negative or not finite. */
	public static float readScale(float scale) {
		return scale > 0.0F && Float.isFinite(scale) ? scale : 1.0F;
	}

	public static double baseDelta(double base, double factor) {
		return base * (factor - 1);
	}

	public static float towardOne(float scale, float amount) {
		return towardOne(new BigDecimal(Float.toString(scale)), amount).floatValue();
	}

	public static double towardOne(double scale, float amount) {
		return towardOne(BigDecimal.valueOf(scale), amount).doubleValue();
	}

	// Size and recovery rate are decimal settings. Repeated float addition leaves 0.15 + 170 * 0.005
	// just short of one, charging an extra step and leaving the Little Feet lease alive.
	private static BigDecimal towardOne(BigDecimal scale, float amount) {
		BigDecimal step = new BigDecimal(Float.toString(amount));
		return scale.compareTo(BigDecimal.ONE) < 0
				? scale.add(step).min(BigDecimal.ONE)
				: scale.subtract(step).max(BigDecimal.ONE);
	}
}
