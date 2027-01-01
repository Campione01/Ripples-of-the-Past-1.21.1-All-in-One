package rotp.core.api.power;

import java.util.List;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.control.LivingSwingDurationQuery;
import rotp.core.api.power.NativeGiftState.ModifierLoan;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mixin.statuseffect.LivingEntityMobEffectStuffAccessor;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * What a being has by its own nature: strength, speed, healing and the like from its powers, its Stand, a form or a thing it
 * carries. No potion effects: they show no icon, and milk, beacons and thefts do not touch them. A held power says itself
 * what it gives (PlayerPowerData.nativeGiftLevel); anything else lends it, again and again while it lasts ({@link #lend}).
 * <p>
 * Of several givers of one gift the strongest counts alone. A potion or a beacon adds to it, except Resistance, where the
 * stronger of the two counts alone. The server knows all of it; the attributes reach the clients by themselves, and with
 * them whether a being sees in the dark and whether it is fire proof.
 */
public final class NativeGifts {
	private static final byte NOTHING_SEEN = 0;
	private static final int SEEN_NIGHT_VISION = 1;
	private static final int SEEN_FIRE_PROOF = 1 << 1;
	/** LivingEntity.getCurrentSwingDuration without an effect; each level of Haste takes 1 off. */
	private static final int VANILLA_SWING_TICKS = 6;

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
		checkLoan(source, gift, level, ticks);
		if (!user.level().isClientSide()) {
			user.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).lend(source, gift, level, ticks);
			refresh(user);
		}
	}

	/**
	 * Lends what this effect does to its holder's attributes, without the effect: for an effect of a Stand's own whose
	 * numbers none of the gifts has. It adds to every gift and to every potion, as the effect would. Renewed, run out and
	 * taken back by its source as a gift is; not saved. Server; does nothing on a client.
	 *
	 * @param level 1 or more, 1 being the effect's level I
	 * @param ticks 1 or more, counted by the being's own ticks as an effect's time is
	 */
	public static void lendModifiers(LivingEntity user, ResourceLocation source, Holder<MobEffect> effect, int level, int ticks) {
		checkLoan(source, effect.getRegisteredName(), level, ticks);
		if (user.level().isClientSide()) {
			return;
		}
		ModifierLoan loan = new ModifierLoan(source, effect);
		if (user.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).lendModifiers(loan, level, ticks)) {
			putOn(user, loan, level);
		}
	}

	/**
	 * Lends a likeness of a being, made from its saved data, what is lent to the being itself at this moment, for the time that
	 * is left: saved data does not hold that. What powers give, the likeness has by its own. Server; does nothing on a client.
	 */
	public static void copyLoans(LivingEntity original, LivingEntity likeness) {
		NativeGiftState lent = existing(original);
		if (lent != null && !likeness.level().isClientSide()) {
			likeness.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).copyLoans(lent)
					.forEach((loan, level) -> putOn(likeness, loan, level));
			refresh(likeness);
		}
	}

	private static void putOn(LivingEntity user, ModifierLoan loan, int level) {
		loan.effect().value().createModifiers(level - 1, (attribute, modifier) -> {
			AttributeInstance instance = user.getAttribute(attribute);
			if (instance != null) {
				instance.addOrUpdateTransientModifier(new AttributeModifier(modifierId(loan), modifier.amount(), modifier.operation()));
			}
		});
	}

	/**
	 * The highest level at which this effect's modifiers are lent to the being at this moment, 0 for none. It also answers for an
	 * effect that has no modifiers and only means something to its own add-on. The effect itself is not asked. Server.
	 */
	public static int lentLevel(LivingEntity user, Holder<MobEffect> effect) {
		NativeGiftState state = existing(user);
		return state != null ? state.lentLevel(effect) : 0;
	}

	private static void checkLoan(ResourceLocation source, Object what, int level, int ticks) {
		if (level < 1 || ticks < 1) {
			throw new IllegalArgumentException(source + " lends " + what + " of level " + level + " for " + ticks + " ticks");
		}
	}

	// not the effect's own ids: an effect of the same kind that ends beside the loan would take the loan's modifiers off
	private static ResourceLocation modifierId(ModifierLoan loan) {
		return loan.source().withSuffix("/" + loan.effect().unwrapKey().orElseThrow().location().getPath());
	}

	private static void takeOff(LivingEntity user, List<ModifierLoan> loans) {
		for (ModifierLoan loan : loans) {
			loan.effect().value().createModifiers(0, (attribute, modifier) -> {
				AttributeInstance instance = user.getAttribute(attribute);
				if (instance != null) {
					instance.removeModifier(modifierId(loan));
				}
			});
		}
	}

	/** Takes back at once everything this source has lent; false when there was nothing. Server. */
	public static boolean takeBack(LivingEntity user, ResourceLocation source) {
		NativeGiftState state = existing(user);
		if (state == null) {
			return false;
		}
		List<ModifierLoan> modifiers = state.takeBackModifiers(source);
		takeOff(user, modifiers);
		if (state.takeBack(source)) {
			refresh(user);
			return true;
		}
		return !modifiers.isEmpty();
	}

	/**
	 * Lets a being be without this gift for some of its ticks, whoever gives it: a blow that breaks a protection until it
	 * closes again. 1 is until the being's next tick; what keeps a gift away for longer calls this every tick with 2. A potion
	 * of the same is not touched. Server; does nothing on a client.
	 */
	public static void withhold(LivingEntity user, NativeGift gift, int ticks) {
		if (user.level().isClientSide()) {
			return;
		}
		NativeGiftState state = existing(user);
		if (level(user, gift) > 0 || state != null && state.isWithheld(gift)) {
			user.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).withhold(gift, ticks);
			refresh(user);
		}
	}

	/** The level at which the being has this gift at this moment, 1 being an effect's level I; 0 for not at all. Server. */
	public static int level(LivingEntity user, NativeGift gift) {
		if (gift == NativeGift.NIGHT_VISION && !isNightVisionOn(user)) {
			return 0;
		}
		PlayerPower power = PlayerPower.get(user);
		NativeGiftState state = existing(user);
		if (state != null && state.isWithheld(gift)) {
			return 0;
		}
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

	/**
	 * For LivingSwingDurationModifiers, before every other modifier there: vanilla's answer, which knows the effects of haste
	 * alone, or the native haste's if that swings the arm faster. A client knows the level of anybody it sees by the modifier
	 * of their attack speed; a creature without that attribute keeps vanilla's answer. Ticks; both sides.
	 */
	@ApiStatus.Internal
	public static int swingDuration(LivingSwingDurationQuery query) {
		AttributeInstance attackSpeed = query.entity().getAttribute(Attributes.ATTACK_SPEED);
		if (attackSpeed == null) {
			return query.currentDuration();
		}
		int[] duration = {query.currentDuration()};
		NativeGift.HASTE.modifiers(1, (attribute, ofOneLevel) -> {
			AttributeModifier haste = attackSpeed.getModifier(ofOneLevel.id());
			if (attribute.equals(Attributes.ATTACK_SPEED) && haste != null) {
				int level = (int) Math.round(haste.amount() / ofOneLevel.amount());
				duration[0] = Math.min(duration[0], Math.max(VANILLA_SWING_TICKS - level, 1));
			}
		});
		return duration[0];
	}

	/** Whether fire does nothing to the being, by a potion or by nature; what is immune by its kind is not asked. Both sides. */
	public static boolean isFireProof(LivingEntity user) {
		return user.hasEffect(MobEffects.FIRE_RESISTANCE) || has(user, NativeGift.FIRE_PROOF, SEEN_FIRE_PROOF);
	}

	/** Whether the being sees in the dark by its own nature and has not turned that off; a potion is not asked. Both sides. */
	public static boolean seesInTheDark(LivingEntity user) {
		return has(user, NativeGift.NIGHT_VISION, SEEN_NIGHT_VISION);
	}

	/**
	 * Whether the being wants the night vision its nature gives it, whichever power, Stand or form that is: one choice for
	 * all of them, on until a player turns it off. The server, and the client of the player themselves.
	 */
	public static boolean isNightVisionOn(LivingEntity user) {
		return !user.getExistingData(ModDataAttachmentTypes.NIGHT_VISION_OFF.get()).orElse(false);
	}

	/** Saved with the being, through death and into every level. Server; does nothing on a client. */
	public static void setNightVisionOn(LivingEntity user, boolean on) {
		if (!user.level().isClientSide() && isNightVisionOn(user) != on) {
			user.setData(ModDataAttachmentTypes.NIGHT_VISION_OFF.get(), !on);
			refresh(user);
		}
	}

	private static boolean has(LivingEntity user, NativeGift gift, int seenAs) {
		return user.level().isClientSide()
				? (user.getExistingData(ModDataAttachmentTypes.NATIVE_GIFTS_SEEN.get()).orElse(NOTHING_SEEN) & seenAs) != 0
				: level(user, gift) > 0;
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
			// before that no client knows the being, and a respawned player has not got its id yet
			if (user.isAddedToLevel()) {
				tellClients(user, state);
			}
		}
	}

	private static void tellClients(LivingEntity user, NativeGiftState state) {
		byte seen = (byte) ((state.applied[NativeGift.NIGHT_VISION.ordinal()] > 0 ? SEEN_NIGHT_VISION : 0)
				| (state.applied[NativeGift.FIRE_PROOF.ordinal()] > 0 ? SEEN_FIRE_PROOF : 0));
		if (user.getExistingData(ModDataAttachmentTypes.NATIVE_GIFTS_SEEN.get()).orElse(NOTHING_SEEN) != seen) {
			user.setData(ModDataAttachmentTypes.NATIVE_GIFTS_SEEN.get(), seen);
		}
	}

	/** A being comes into the world: its saved health modifier may be of a power that is gone. Server. */
	@ApiStatus.Internal
	public static void onJoin(LivingEntity user) {
		NativeGiftState before = existing(user);
		if ((before == null || before.applied[NativeGift.HEALTH.ordinal()] == 0) && hasSavedHealth(user)) {
			user.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).applied[NativeGift.HEALTH.ordinal()] = NativeGiftState.UNKNOWN;
		}
		refresh(user);
		OldSaveEffects.takeOver(user);
		NativeGiftState state = existing(user);
		if (state != null) {
			tellClients(user, state);
		}
	}

	/**
	 * A being already in the world has had its modifiers taken off and other saved data loaded: puts on again what its nature
	 * gives by that data, and what is lent to it. Server.
	 */
	@ApiStatus.Internal
	public static void onModifiersGone(LivingEntity user) {
		PlayerPower power = PlayerPower.get(user);
		if (power != null) {
			power.onNewBody();
		}
		NativeGiftState state = existing(user);
		if (state != null) {
			state.forgetApplied();
			state.lentModifiers().forEach((loan, level) -> putOn(user, loan, level));
		}
		onJoin(user);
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
			state.tick();
			takeOff(user, state.tickModifiers());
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
