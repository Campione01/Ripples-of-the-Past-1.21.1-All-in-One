package rotp.core.powersystem.playerpower;

import javax.annotation.Nullable;

import rotp.core.api.power.NativeGifts;
import rotp.core.mixin.statuseffect.LivingEntityMobEffectStuffAccessor;
import rotp.core.subsystems.nullification.StandStatusOrigins;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * The hidden vanilla effects that powers give whoever holds them (1.16 passive effects of a non-Stand power). Since R778 what
 * helps the holder is none of them ({@link NativeGifts}); the signs of a vampire's cure in its last stage are what is left. A
 * body has each effect once, so all held powers share it: the highest level any of them gives counts. It lies among the
 * layers of potions, beacons and commands and never ends. Server.
 */
public final class PassiveEffects {
	/** Without an end (it runs down for years of play), yet unlike the Integer.MAX_VALUE that others give for the same. */
	private static final int OWN_DURATION_TICKS = 1 << 30;

	private PassiveEffects() {}

	/** After {@code data} has come, or the levels it gives have changed; its native gifts go along (NativeGifts). */
	public static void refresh(PlayerPowerData data, LivingEntity user) {
		NativeGifts.refresh(user);
		for (Holder<MobEffect> effect : data.passiveEffects()) {
			setOwn(user, effect, highestLevel(user, effect));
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

	/** Whether the effect is nothing but what a held power gives at this moment, untouched by anything else. */
	public static boolean isKept(LivingEntity user, MobEffectInstance instance) {
		return isOwn(instance) && isHidden(instance)
				&& highestLevel(user, instance.getEffect()) == instance.getAmplifier();
	}

	/**
	 * 1.16 GameplayEventHandler.cancelPotionRemoval: milk, totems and clearing all effects leave what a power gives. What
	 * others gave goes. May be called while the entity's effects are walked through.
	 *
	 * @param instance an active effect of {@code user} that is about to be removed
	 * @return whether the effect stays, and the removal is to be cancelled
	 */
	public static boolean keepOwn(LivingEntity user, MobEffectInstance instance) {
		int amplifier = highestLevel(user, instance.getEffect());
		if (amplifier < 0) {
			return false;
		}
		if (!isKept(user, instance) || instance.hiddenEffect != null) {
			promote(user, instance, own(instance.getEffect(), amplifier));
		}
		return true;
	}

	/**
	 * What of an active effect others than the powers have given: for whoever takes an effect away to keep it or to hand
	 * it on. What a power gives is nobody else's. Either side; a client knows the top layer alone.
	 *
	 * @return a copy of their layers, or null when the whole effect is the powers' own
	 */
	@Nullable
	public static MobEffectInstance ofOthers(MobEffectInstance instance) {
		return layered(instance, instance.getEffect(), -1);
	}

	/**
	 * To be called after an effect somebody carried before has been put back on them from a copy: a power's own among it
	 * may be of a power that is gone by now, or of another level. Puts it right; does nothing where all is right. Server.
	 */
	public static void settle(LivingEntity user, Holder<MobEffect> effect) {
		setOwn(user, effect, highestLevel(user, effect));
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

	private static void setOwn(LivingEntity user, Holder<MobEffect> effect, int amplifier) {
		MobEffectInstance current = user.getEffect(effect);
		if (ownLevel(current) == amplifier) {
			return;
		}
		if (current != null && StandStatusOrigins.changeUntracked(user, current, others -> layered(others, effect, amplifier))) {
			return;
		}
		MobEffectInstance next = layered(current, effect, amplifier);
		if (next == null) {
			user.removeEffect(effect);
		}
		else if (current == null || isOwn(next)) {
			user.removeEffectNoUpdate(effect);
			user.addEffect(next);
		}
		else if (isOwn(current)) {
			promote(user, current, next);
		}
		else {
			current.hiddenEffect = next.hiddenEffect;
		}
	}

	/**
	 * A copy of the layers that others gave, with the powers' one of this level among them (-1: without it); null when
	 * nothing is left. An equal potion lies above it and runs out by itself. One that came after it at the same or a lower
	 * level has been merged into it by vanilla: its rest of time is not known any more, so it goes with it.
	 */
	@Nullable
	private static MobEffectInstance layered(@Nullable MobEffectInstance top, Holder<MobEffect> effect, int ownAmplifier) {
		if (top != null && (isOwn(top) || top.getDuration() == 0)) {
			return layered(top.hiddenEffect, effect, ownAmplifier);
		}
		MobEffectInstance layer;
		if (ownAmplifier >= 0 && (top == null || top.getAmplifier() < ownAmplifier)) {
			layer = own(effect, ownAmplifier);
			layer.hiddenEffect = layered(top, effect, -1);
		}
		else if (top != null) {
			layer = new MobEffectInstance(top);
			layer.hiddenEffect = layered(top.hiddenEffect, effect, ownAmplifier);
		}
		else {
			layer = null;
		}
		return layer;
	}

	private static MobEffectInstance own(Holder<MobEffect> effect, int amplifier) {
		return new MobEffectInstance(effect, OWN_DURATION_TICKS, amplifier, false, false, false);
	}

	// Its flags change once a potion touches it, its time does not: an endless effect of a command has none, one of an
	// add-on more, any other far less. Until R777 ours had Integer.MAX_VALUE too; such a one is known while it is hidden.
	private static boolean isOwn(MobEffectInstance instance) {
		int ticksLeft = instance.getDuration();
		return ticksLeft > OWN_DURATION_TICKS / 2 && (ticksLeft <= OWN_DURATION_TICKS || isHidden(instance));
	}

	private static boolean isHidden(MobEffectInstance instance) {
		return !instance.isVisible() && !instance.showIcon();
	}

	private static int ownLevel(@Nullable MobEffectInstance top) {
		for (MobEffectInstance layer = top; layer != null; layer = layer.hiddenEffect) {
			if (isOwn(layer)) {
				return layer.getAmplifier();
			}
		}
		return -1;
	}

	// A layer that was there already comes to the top: no event of a new effect, and the map keeps its keys.
	private static void promote(LivingEntity user, MobEffectInstance current, MobEffectInstance next) {
		next.copyBlendState(current);
		user.getActiveEffectsMap().put(next.getEffect(), next);
		((LivingEntityMobEffectStuffAccessor) user).invokeOnEffectUpdated(next, true, null);
	}
}
