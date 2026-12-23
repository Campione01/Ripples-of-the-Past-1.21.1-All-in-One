package rotp.core.impl.stands.hierophant;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/**
 * The user's own body while their eyes are in somebody else's: it stands where it was left. Somebody has to notice when it
 * begins to lose breath, to suffocate or to burn. What it suffered already as they left it calls nobody back. Server thread.
 */
final class HelplessBody {
	private int lastAirTicks;
	private boolean losesBreath;
	private boolean outOfBreath;
	private boolean inWall;
	private boolean burns;

	/** Takes how it is now as known. */
	HelplessBody(LivingEntity body) {
		lastAirTicks = body.getAirSupply();
		losesBreath = lastAirTicks < body.getMaxAirSupply();
		outOfBreath = lastAirTicks <= 0;
		inWall = body.isInWall();
		burns = burns(body);
	}

	/** Whether something has just begun that its owner should come back for; asked once a tick. */
	boolean hasGotIntoTrouble(LivingEntity body) {
		int airTicks = body.getAirSupply();
		boolean losing = losesBreath ? airTicks < body.getMaxAirSupply() : airTicks < lastAirTicks;
		boolean out = airTicks <= 0;
		boolean walled = body.isInWall();
		boolean burning = burns(body);
		boolean trouble = losing && !losesBreath || out && !outOfBreath || walled && !inWall || burning && !burns;
		lastAirTicks = airTicks;
		losesBreath = losing;
		outOfBreath = out;
		inWall = walled;
		burns = burning;
		return trouble;
	}

	private static boolean burns(LivingEntity body) {
		return body.isOnFire() && !body.fireImmune() && !body.hasEffect(MobEffects.FIRE_RESISTANCE);
	}
}
