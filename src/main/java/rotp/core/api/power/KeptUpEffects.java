package rotp.core.api.power;

import rotp.core.init.ModStatusEffects;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * The two effects a power still keeps up on its own user because creatures, the game and other mods ask for them:
 * invisibility and the protection from the sun. The power gives them without icon and particles, a few ticks at a time,
 * so they are no potion the player has to read about.
 */
public final class KeptUpEffects {
	/** The longest any power gives at a time: Metallica's invisibility, in ticks. */
	public static final int LONGEST_TICKS = 40;

	private KeptUpEffects() {}

	/** Whether the inventory lists this effect, never null. Both sides; a potion of the same effect is listed as always. */
	public static boolean isListed(MobEffectInstance effect) {
		MobEffect kind = effect.getEffect().value();
		return effect.isVisible() || effect.showIcon() || !effect.endsWithin(LONGEST_TICKS)
				|| kind != MobEffects.INVISIBILITY.value() && kind != ModStatusEffects.SUN_RESISTANCE.value();
	}
}
