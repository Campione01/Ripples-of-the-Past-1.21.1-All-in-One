package rotp.core.api.power;

import javax.annotation.Nullable;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * Turns off and on again the night vision that the user's own nature gives (NativeGift.NIGHT_VISION). It is the same switch
 * in every bar that has it: a player with two such powers sees one choice twice. An add-on puts ModPlayerPowers.NIGHT_VISION
 * into its moveset as {@link #NAME}; name and picture come from the core.
 */
public class NightVisionAbility extends Ability {
	public static final String NAME = "night_vision";
	private static final String SPRITE_ON = "night_vision_on";

	public NightVisionAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId);
		useAbilityTypeResourceNamespace();
	}

	@Override
	public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
		if (!level.isClientSide()) {
			NativeGifts.setNightVisionOn(user, !NativeGifts.isNightVisionOn(user));
		}
	}

	@Override
	public String getSpriteName(Power<?> context) {
		return isOn(context) ? SPRITE_ON : super.getSpriteName(context);
	}

	/** Whether the user of this power has it on; false where nobody's power is shown. */
	public static boolean isOn(@Nullable Power<?> context) {
		LivingEntity user = context != null ? context.getUser() : null;
		return user != null && NativeGifts.isNightVisionOn(user);
	}
}
