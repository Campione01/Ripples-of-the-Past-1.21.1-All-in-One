package rotp.core.api.soul;

@FunctionalInterface
public interface SoulAscensionSuppressionProvider {
	/** True when this death takes the soul: none appears at all. */
	boolean suppresses(SoulAscensionQuery query);
}
