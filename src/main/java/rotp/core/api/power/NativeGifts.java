package rotp.core.api.power;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mixin.statuseffect.LivingEntityMobEffectStuffAccessor;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * What a being has by its own nature: strength, speed, healing and the like from its powers, its Stand, a form or a thing it
 * carries. No potion effects: they show no icon, and milk, beacons and thefts do not touch them. A held power says itself
 * what it gives (PlayerPowerData.nativeGiftLevel); anything else lends it, again and again while it lasts ({@link #lend}).
 * <p>
 * Of several givers of one gift the strongest counts alone. A potion or a beacon adds to it, except Resistance, where the
 * stronger of the two counts alone. Everything here belongs to the server; the attributes reach the clients by themselves.
 */
public final class NativeGifts {
	private NativeGifts() {}

	/**
	 * Gives a being a gift for some ticks of its own, or renews it. What the same source lent before of this gift is
	 * replaced, so whoever holds it up calls this every tick with a short time. Not saved. Server; does nothing on a client.
	 *
	 * @param source who lends it, to renew it and to take it back by
	 * @param level  1 or more, 1 being an effect's level I
	 * @param ticks  1 or more, counted by the being's own ticks as an effect's time is
	 */
	public static void lend(LivingEntity user, ResourceLocation source, NativeGift gift, int level, int ticks) {
		if (level < 1 || ticks < 1) {
			throw new IllegalArgumentException(source + " lends " + gift + " of level " + level + " for " + ticks + " ticks");
		}
		if (!user.level().isClientSide()) {
			user.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).lend(source, gift, level, ticks);
			refresh(user);
		}
	}

	/** Takes back at once everything this source has lent; false when there was nothing. Server. */
	public static boolean takeBack(LivingEntity user, ResourceLocation source) {
		NativeGiftState state = existing(user);
		if (state == null || !state.takeBack(source)) {
			return false;
		}
		refresh(user);
		return true;
	}

	/** The level at which the being has this gift at this moment, 1 being an effect's level I; 0 for not at all. Server. */
	public static int level(LivingEntity user, NativeGift gift) {
		PlayerPower power = PlayerPower.get(user);
		NativeGiftState state = existing(user);
		return Math.max(power != null ? power.nativeGiftLevel(gift) : 0, state != null ? state.lentLevel(gift) : 0);
	}

	/**
	 * The level of Resistance that counts for the being, 20 % less damage each: the potion's or the native one, whichever is
	 * stronger. 0 for none. Server.
	 */
	public static int resistanceLevel(LivingEntity user) {
		MobEffectInstance potion = user.getEffect(MobEffects.DAMAGE_RESISTANCE);
		return Math.max(potion != null ? potion.getAmplifier() + 1 : 0, level(user, NativeGift.RESISTANCE));
	}

	/** Whether fire does nothing to the being, by a potion or by nature; what is immune by its kind is not asked. Server. */
	public static boolean isFireProof(LivingEntity user) {
		return user.hasEffect(MobEffects.FIRE_RESISTANCE) || level(user, NativeGift.FIRE_PROOF) > 0;
	}

	/** Puts on and takes off what has changed since the last time. For whoever changes what a power gives. Server. */
	public static void refresh(LivingEntity user) {
		if (user.level().isClientSide()) {
			return;
		}
		NativeGiftState state = existing(user);
		boolean changed = false;
		for (NativeGift gift : NativeGift.values()) {
			int level = level(user, gift);
			if (state == null) {
				if (level == 0) {
					continue;
				}
				state = user.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get());
			}
			if (state.applied[gift.ordinal()] != level) {
				state.applied[gift.ordinal()] = level;
				apply(user, gift, level);
				changed = true;
			}
		}
		if (changed) {
			// as the end of an effect does it: no more health than the new most
			((LivingEntityMobEffectStuffAccessor) user).invokeRefreshDirtyAttributes();
		}
	}

	/** A being comes into the world: its saved health modifier may be of a power that is gone. Server. */
	@ApiStatus.Internal
	public static void onJoin(LivingEntity user) {
		if (existing(user) == null && hasSavedHealth(user)) {
			user.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).applied[NativeGift.HEALTH.ordinal()] = NativeGiftState.UNKNOWN;
		}
		refresh(user);
	}

	/** With the being's own effects, so that whatever stops or slows their time does the same here. Server. */
	@ApiStatus.Internal
	public static void tick(LivingEntity user) {
		NativeGiftState state = existing(user);
		PlayerPower power = PlayerPower.get(user);
		if (state == null && (power == null || !power.hasPower())) {
			return;
		}
		if (state != null) {
			state.tickLoans();
		}
		refresh(user);
		state = existing(user);
		int healing = state != null ? state.applied[NativeGift.HEALING.ordinal()] : 0;
		if (healing > 0) {
			MobEffect regeneration = MobEffects.REGENERATION.value();
			// whom Regeneration cannot touch, an undead creature or a dying body, has none of this either
			if (regeneration.shouldApplyEffectTickThisTick(++state.healingTicks, healing - 1)
					&& CommonHooks.canMobEffectBeApplied(user, new MobEffectInstance(MobEffects.REGENERATION, 1, healing - 1), null)) {
				regeneration.applyEffectTick(user, healing - 1);
			}
		}
	}

	private static void apply(LivingEntity user, NativeGift gift, int level) {
		gift.modifiers(Math.max(level, 1), (attribute, modifier) -> {
			// a creature has no digging and no attack speed
			AttributeInstance instance = user.getAttribute(attribute);
			if (instance == null) {
				return;
			}
			if (level == 0) {
				instance.removeModifier(modifier.id());
			}
			else if (gift == NativeGift.HEALTH) {
				instance.addOrReplacePermanentModifier(modifier);
			}
			else {
				instance.addOrUpdateTransientModifier(modifier);
			}
		});
	}

	private static boolean hasSavedHealth(LivingEntity user) {
		boolean[] found = new boolean[1];
		NativeGift.HEALTH.modifiers(1, (attribute, modifier) -> {
			AttributeInstance instance = user.getAttribute(attribute);
			found[0] |= instance != null && instance.hasModifier(modifier.id());
		});
		return found[0];
	}

	@Nullable
	private static NativeGiftState existing(LivingEntity user) {
		return user.getExistingData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).orElse(null);
	}
}
