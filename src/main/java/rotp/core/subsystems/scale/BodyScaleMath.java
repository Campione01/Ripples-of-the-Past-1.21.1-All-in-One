package rotp.core.subsystems.scale;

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

	public static double baseDelta(double base, double factor) {
		return base * (factor - 1);
	}

	public static float towardOne(float scale, float amount) {
		return scale + Math.clamp(1 - scale, -amount, amount);
	}
}
