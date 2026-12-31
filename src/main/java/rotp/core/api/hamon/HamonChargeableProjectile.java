package rotp.core.api.hamon;

/**
 * Implemented by a Projectile of an add-on's that its shooter's Hamon charges as it leaves them, as an arrow, a snowball
 * or an egg is: with the skill for throwables, while the shooter has energy left.
 */
public interface HamonChargeableProjectile {
	/** The charge's damage as a share of an arrow's; 0 for a projectile that takes none. */
	float hamonChargeOfArrow();

	/** What the charge costs the shooter; an arrow's costs 1000. */
	float hamonChargeEnergy();
}
