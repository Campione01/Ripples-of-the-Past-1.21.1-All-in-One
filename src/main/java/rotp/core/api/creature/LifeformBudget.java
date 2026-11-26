package rotp.core.api.creature;

public record LifeformBudget(int used, int cap) {
	public LifeformBudget {
		if (used < 0 || cap < 1 || cap > LifeformTier.MAX_POINT_CAP) {
			throw new IllegalArgumentException("Invalid lifeform budget");
		}
	}

	public int remaining() { return Math.max(0, cap - used); }
	public boolean over() { return used > cap; }
	public boolean fits(int points) { return points > 0 && points <= remaining(); }
}
