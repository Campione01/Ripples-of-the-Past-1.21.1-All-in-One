package rotp.core.powersystem.ability;

import java.util.function.DoubleSupplier;

/**
 * What breaks a held charge (the owner, 2026-11-26): one hit that takes at least a share of the user's max health, a
 * push of his body that his knockback resistance does not cancel, or a stun of him or of his summoned Stand. The
 * knockback every hit carries (vanilla's 0.4 from LivingEntity.hurt) is being hit, not a push, and never counts. A break
 * inside the charge's wind-up ends it with nothing done; after the wind-up the charge fires as if let go
 * ({@link EntityActionAbility#windupTicks}).
 *
 * @param damageShare the share of max health one hit must take; 0 or less for no damage rule
 * @param push the push, in blocks per tick after the user's resistance, that breaks the charge: 0 for any push that
 *             moves him, below 0 for no push rule
 * @param stun whether a stun (ModStatusEffects#isStunned) breaks the charge as it is put on
 */
public record WindupBreak(float damageShare, DoubleSupplier push, boolean stun) {
	public static final WindupBreak NONE = new WindupBreak(0, () -> -1, false);
	// float damage of an exact share (2.0 of 20) is not lost to rounding
	private static final float DAMAGE_EPSILON = 1.0E-4F;
	// below this a push moves nothing a player could see
	private static final double MIN_PUSH = 1.0E-6D;

	public boolean breaksOnDamage(float damage, float maxHealth) {
		return damageShare > 0 && maxHealth > 0 && damage > 0 && damage + DAMAGE_EPSILON >= damageShare * maxHealth;
	}

	public boolean breaksOnPush(double pushed) {
		double threshold = push.getAsDouble();
		return threshold >= 0 && pushed > MIN_PUSH && pushed >= threshold;
	}

	public boolean breaksOnStun() {
		return stun;
	}

	public boolean isNone() {
		return damageShare <= 0 && push.getAsDouble() < 0 && !stun;
	}
}
