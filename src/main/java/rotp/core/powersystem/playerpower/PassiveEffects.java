package rotp.core.powersystem.playerpower;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * The hidden vanilla effects that powers give whoever holds them (1.16 passive effects of a non-Stand power). A body has
 * each effect once, so all held powers share it: the highest level any of them gives counts. Server.
 */
public final class PassiveEffects {
	private PassiveEffects() {}

	/** After {@code data} has come, or the levels it gives have changed. */
	public static void refresh(PlayerPowerData data, LivingEntity user) {
		for (Holder<MobEffect> effect : data.passiveEffects()) {
			setHidden(user, effect, highestLevel(user, effect));
		}
	}

	/** {@code data} goes: what it gave stays only as far as another held power gives it. */
	public static void withdraw(PlayerPowerData data, LivingEntity user) {
		// it may still be held at this moment
		data.passiveEffectsWithdrawn = true;
		try {
			refresh(data, user);
		}
		finally {
			data.passiveEffectsWithdrawn = false;
		}
	}

	/** 1.16 GameplayEventHandler.cancelPotionRemoval: milk, totems and clearing all effects leave what a power gives. */
	public static boolean isKept(LivingEntity user, MobEffectInstance instance) {
		return isHidden(instance) && highestLevel(user, instance.getEffect()) == instance.getAmplifier();
	}

	private static int highestLevel(LivingEntity user, Holder<MobEffect> effect) {
		PlayerPower power = PlayerPower.get(user);
		int highest = -1;
		if (power != null) {
			for (PlayerPowerType<?> type : power.heldTypes()) {
				PlayerPowerData held = (PlayerPowerData) power.getPowerTypeData(type);
				if (!held.passiveEffectsWithdrawn && held.passiveEffects().contains(effect)) {
					highest = Math.max(highest, held.passiveEffectLevel(user, effect));
				}
			}
		}
		return highest;
	}

	private static void setHidden(LivingEntity user, Holder<MobEffect> effect, int amplifier) {
		MobEffectInstance current = user.getEffect(effect);
		boolean hidden = current != null && isHidden(current);
		if (amplifier < 0) {
			if (hidden) {
				user.removeEffect(effect);
			}
		}
		else if (current == null || hidden && current.getAmplifier() != amplifier || !hidden && current.getAmplifier() < amplifier) {
			user.removeEffectNoUpdate(effect);
			user.addEffect(new MobEffectInstance(effect, Integer.MAX_VALUE, amplifier, false, false, false));
		}
	}

	private static boolean isHidden(MobEffectInstance instance) {
		return !instance.isVisible() && !instance.showIcon();
	}
}
