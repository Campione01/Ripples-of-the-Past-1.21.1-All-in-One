package rotp.core.api.power;

import javax.annotation.Nullable;

import rotp.core.api.entity.PlayerVessels;
import rotp.core.init.ModStatusEffects;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/**
 * The two effects a power still keeps up because creatures, the game and other mods ask for them: invisibility and the
 * protection from the sun. The power gives them without icon and particles, to its own user a few ticks at a time and to
 * a player inside a vessel ({@link PlayerVessels}) for longer, so they are no potion the player has to read about.
 */
public final class KeptUpEffects {
	/** The longest any power gives its own user at a time: Metallica's invisibility, in ticks. */
	public static final int LONGEST_TICKS = 40;

	private KeptUpEffects() {}

	/**
	 * Whether the inventory lists this effect, never null, of its holder, null outside a world. Both sides; on a client
	 * only the player's own vessel is known. A potion of the same effect is listed as always.
	 */
	public static boolean isListed(@Nullable LivingEntity holder, MobEffectInstance effect) {
		MobEffect kind = effect.getEffect().value();
		return effect.isVisible() || effect.showIcon()
				|| kind != MobEffects.INVISIBILITY.value() && kind != ModStatusEffects.SUN_RESISTANCE.value()
				|| !effect.endsWithin(LONGEST_TICKS) && !PlayerVessels.isBound(holder);
	}
}
