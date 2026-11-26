package rotp.core.api.creature;

/** Compatibility display type for the existing picker. Gameplay uses {@link LifeformBudgets}. */
@Deprecated
public final class LifeformCaps {
	private LifeformCaps() {}

	public enum Cap { POINTS, HUMANOID }

	public record Excess(Cap cap, double value, double limit) {}
}
