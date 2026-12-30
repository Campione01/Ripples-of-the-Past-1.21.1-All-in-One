package rotp.core.mrpresident;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.StandPrecisionRay;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The rotp_mrpresident add-on's seven actions of a player who holds Mr. President (GPL-3.0, Gocimenya and inkegg), with
 * its numbers: done on the server at the press, its stamina taken there. Cooldowns are set in StandInitMrPresident.
 */
public abstract class MrPresidentAbility extends Ability {
	private final float staminaCost;

	protected MrPresidentAbility(AbilityType<?> abilityType, AbilityId abilityId, float staminaCost) {
		super(abilityType, abilityId);
		this.staminaCost = staminaCost;
	}

	@Override
	public float getStaminaCost(Power<?> context) {
		return staminaCost;
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		ConditionCheck stun = checkPerformerStun(context);
		if (!stun.isPositive()) {
			return stun;
		}
		if (staminaCost > 0) {
			ConditionCheck stamina = StandAbilityStamina.check(this, context, staminaCost, false);
			if (!stamina.isPositive()) {
				return stamina;
			}
		}
		LivingEntity user = context.getUser();
		return user != null ? checkUserConditions(user) : ConditionCheck.NEGATIVE;
	}

	protected ConditionCheck checkUserConditions(LivingEntity user) {
		return ConditionCheck.POSITIVE;
	}

	@Override
	public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
		if (level instanceof ServerLevel serverLevel && user instanceof ServerPlayer player) {
			StandPower power = StandPower.get(user);
			if (staminaCost > 0 && !StandAbilityStamina.consume(this, power, staminaCost, false)) {
				return;
			}
			perform(serverLevel, player);
		}
	}

	protected abstract void perform(ServerLevel level, ServerPlayer user);

	protected static ConditionCheck requireOutside(LivingEntity user) {
		return MrPresidentPlayerRooms.isRoomDimension(user) ? ConditionCheck.createNegative("mr_president_outside_only") : ConditionCheck.POSITIVE;
	}

	protected static ConditionCheck requireUnlocked(LivingEntity user) {
		return MrPresidentPlayerRooms.isLocked(user) ? ConditionCheck.createNegative("mr_president_room_locked") : ConditionCheck.POSITIVE;
	}

	/**
	 * Only the server knows who is in the room; it refuses before anything is paid. It says nothing while the room of
	 * somebody kidnapped still loads: it is not empty.
	 */
	protected static ConditionCheck requireOccupied(LivingEntity user) {
		if (!(user.level() instanceof ServerLevel level)
				|| !MrPresidentPlayerRooms.occupants(level.getServer(), user.getUUID()).isEmpty()) {
			return ConditionCheck.POSITIVE;
		}
		return MrPresidentPlayerRooms.rooms(level.getServer()).holdsUnreachedKidnapped(level.getServer(), user.getUUID())
				? ConditionCheck.NEGATIVE : ConditionCheck.createNegative("mr_president_room_empty");
	}

	protected static void sound(LivingEntity user, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, float volume, float pitch) {
		user.level().playSound(null, user.getX(), user.getY(), user.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}


	/** Enter Room, which inside the room is Exit Room. */
	public static class EnterExitRoom extends MrPresidentAbility {
		public EnterExitRoom(AbilityType<?> abilityType, AbilityId abilityId) {
			super(abilityType, abilityId, 0);
		}

		@Override
		protected ConditionCheck checkUserConditions(LivingEntity user) {
			return MrPresidentPlayerRooms.isRoomDimension(user) ? ConditionCheck.POSITIVE : requireUnlocked(user);
		}

		@Override
		protected void perform(ServerLevel level, ServerPlayer user) {
			if (MrPresidentPlayerRooms.isRoomDimension(user)) {
				MrPresidentPlayerRooms.leaveRoom(user);
			}
			else if (!MrPresidentPlayerRooms.isLocked(user)) {
				MrPresidentPlayerRooms.enterOwnRoom(user);
			}
		}

		@Override
		public Component getName(Power<?> context) {
			LivingEntity user = context != null ? context.getUser() : null;
			return user != null && MrPresidentPlayerRooms.isRoomDimension(user) ? abilityName(context, ".exit") : super.getName(context);
		}
	}


	/** Kidnap: the living thing aimed at within 4 blocks (by the user's size), for 20 seconds in the room. */
	public static class Kidnap extends MrPresidentAbility {
		public static final float STAMINA = 20;

		public Kidnap(AbilityType<?> abilityType, AbilityId abilityId) {
			super(abilityType, abilityId, STAMINA);
		}

		@Override
		protected ConditionCheck checkUserConditions(LivingEntity user) {
			ConditionCheck outside = requireOutside(user);
			if (!outside.isPositive()) {
				return outside;
			}
			ConditionCheck unlocked = requireUnlocked(user);
			if (!unlocked.isPositive()) {
				return unlocked;
			}
			Entity target = user instanceof Player player ? aimed(player) : null;
			if (target == null) {
				return ConditionCheck.NEGATIVE;
			}
			// 1.16 checkRangeAndTarget: 4 blocks, half that without a line of sight
			double range = user.hasLineOfSight(target) ? MrPresidentPlayerRooms.KIDNAP_RANGE : MrPresidentPlayerRooms.KIDNAP_RANGE / 2.0;
			range *= StandUserSize.stand(user).reachScale();
			return user.distanceToSqr(target) > range * range ? ConditionCheck.createNegative("target_too_far") : ConditionCheck.POSITIVE;
		}

		@Nullable
		static Entity aimed(Player user) {
			ActionTarget target = StandPrecisionRay.pickBySize(user);
			if (target == null || target.getType() != ActionTarget.TargetType.ENTITY) {
				return null;
			}
			Entity entity = target.copy().resolveEntityId(user.level()).getEntity();
			return entity != null && MrPresidentPlayerRooms.canKidnap(user, entity) ? entity : null;
		}

		@Override
		protected void perform(ServerLevel level, ServerPlayer user) {
			Entity target = aimed(user);
			if (target instanceof LivingEntity victim && !MrPresidentPlayerRooms.isLocked(user)) {
				user.swing(InteractionHand.MAIN_HAND, true);
				MrPresidentPlayerRooms.kidnap(user, victim);
			}
		}
	}


	/** Empty Room: everyone out, the owner too. */
	public static class EmptyRoom extends MrPresidentAbility {
		public EmptyRoom(AbilityType<?> abilityType, AbilityId abilityId) {
			super(abilityType, abilityId, 0);
		}

		@Override
		protected void perform(ServerLevel level, ServerPlayer user) {
			MrPresidentPlayerRooms.emptyRoom(user);
		}
	}


	/**
	 * Shake Key: everyone in the room takes 6 damage from an owner of natural size (the owner keeps 1 health) and is
	 * stunned for 3 seconds.
	 */
	public static class ShakeKey extends MrPresidentAbility {
		public static final float STAMINA = 40;
		public static final float DAMAGE = 6.0F;
		public static final int STUN_TICKS = 60;
		public static final int SHAKE_TICKS = 40;
		public static final float SHAKE_INTENSITY = 3.0F;

		public ShakeKey(AbilityType<?> abilityType, AbilityId abilityId) {
			super(abilityType, abilityId, STAMINA);
		}

		@Override
		protected ConditionCheck checkUserConditions(LivingEntity user) {
			return requireOccupied(user);
		}

		@Override
		protected void perform(ServerLevel level, ServerPlayer user) {
			shake(user);
		}

		public static void shake(ServerPlayer user) {
			DamageSource source = user.damageSources().playerAttack(user);
			float shake = DAMAGE * StandUserSize.stand(user).statScale();
			for (LivingEntity living : MrPresidentPlayerRooms.occupants(user.server, user.getUUID())) {
				float damage = living == user ? DamageUtil.amountLeavingHealth(living, source, shake, 1.0F) : shake;
				if (damage > 0.0F) {
					living.hurt(source, damage);
				}
				living.addEffect(new MobEffectInstance(ModStatusEffects.STUN, STUN_TICKS));
				if (living.level() instanceof ServerLevel roomLevel) {
					roomLevel.sendParticles(ParticleTypes.CRIT, living.getX(), living.getY(0.5), living.getZ(), 12, 0.4, 0.5, 0.4, 0.2);
					roomLevel.playSound(null, living.getX(), living.getY(), living.getZ(), ModSoundEvents.MR_PRESIDENT_SHAKE_HIT,
							SoundSource.PLAYERS, 0.8F, 0.6F);
				}
				if (living instanceof ServerPlayer player) {
					PacketDistributor.sendToPlayer(player, new MrPresidentShakePacket(SHAKE_TICKS, SHAKE_INTENSITY));
				}
			}
			sound(user, ModSoundEvents.MR_PRESIDENT_SHAKE, 1.0F, 0.7F);
		}
	}


	/** Restock Supplies: everyone in the room heals 8 and gets regeneration, absorption and saturation. */
	public static class Restock extends MrPresidentAbility {
		public static final float STAMINA = 30;
		public static final float HEAL = 8.0F;

		public Restock(AbilityType<?> abilityType, AbilityId abilityId) {
			super(abilityType, abilityId, STAMINA);
		}

		@Override
		protected ConditionCheck checkUserConditions(LivingEntity user) {
			return requireOccupied(user);
		}

		@Override
		protected void perform(ServerLevel level, ServerPlayer user) {
			for (LivingEntity living : MrPresidentPlayerRooms.occupants(user.server, user.getUUID())) {
				living.heal(HEAL);
				living.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 1));
				living.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 600, 0));
				living.addEffect(new MobEffectInstance(MobEffects.SATURATION, 1, 1));
				if (living.level() instanceof ServerLevel roomLevel) {
					roomLevel.sendParticles(ParticleTypes.HEART, living.getX(), living.getY(1.0), living.getZ(), 6, 0.4, 0.4, 0.4, 0.0);
					roomLevel.playSound(null, living.getX(), living.getY(), living.getZ(), ModSoundEvents.MR_PRESIDENT_RESTOCK,
							SoundSource.PLAYERS, 1.0F, 1.0F);
				}
			}
		}
	}


	/** Turtle Form, on for 45 seconds or off. */
	public static class TurtleForm extends MrPresidentAbility {
		public TurtleForm(AbilityType<?> abilityType, AbilityId abilityId) {
			super(abilityType, abilityId, 0);
		}

		@Override
		protected ConditionCheck checkUserConditions(LivingEntity user) {
			return requireOutside(user);
		}

		@Override
		protected void perform(ServerLevel level, ServerPlayer user) {
			if (user.hasEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM)) {
				user.removeEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM);
			}
			else {
				user.addEffect(new MobEffectInstance(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM, MrPresidentTurtleFormEffect.DURATION,
						0, false, false, true));
				sound(user, ModSoundEvents.MR_PRESIDENT_TURTLE_FORM, 1.0F, 0.6F);
			}
		}

		@Override
		public Component getName(Power<?> context) {
			LivingEntity user = context != null ? context.getUser() : null;
			return user != null && user.hasEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM) ? abilityName(context, ".off") : super.getName(context);
		}
	}


	/** Remove Key: the room locks, everyone else is put out, the key is the owner's; Insert Key puts it back. */
	public static class Key extends MrPresidentAbility {
		public Key(AbilityType<?> abilityType, AbilityId abilityId) {
			super(abilityType, abilityId, 0);
		}

		@Override
		protected ConditionCheck checkUserConditions(LivingEntity user) {
			ConditionCheck outside = requireOutside(user);
			if (!outside.isPositive()) {
				return outside;
			}
			return MrPresidentPlayerRooms.isLocked(user) && !MrPresidentPlayerRooms.keyFits(user.getMainHandItem(), user.getUUID())
					? ConditionCheck.createNegative("mr_president_no_key") : ConditionCheck.POSITIVE;
		}

		@Override
		protected void perform(ServerLevel level, ServerPlayer user) {
			if (MrPresidentPlayerRooms.isRoomDimension(user)) {
				return;
			}
			if (!MrPresidentPlayerRooms.isLocked(user)) {
				user.addEffect(new MobEffectInstance(ModStatusEffects.MR_PRESIDENT_KEY_REMOVED, MobEffectInstance.INFINITE_DURATION,
						0, false, false, false));
				MrPresidentPlayerRooms.expel(user.server, user.getUUID(), false);
				ItemStack key = MrPresidentPlayerRooms.makeKey(user);
				if (!user.getInventory().add(key)) {
					user.drop(key, false);
				}
				sound(user, ModSoundEvents.MR_PRESIDENT_KEY_OUT, 1.0F, 0.8F);
			}
			else if (MrPresidentPlayerRooms.keyFits(user.getMainHandItem(), user.getUUID())) {
				user.getMainHandItem().shrink(1);
				user.removeEffect(ModStatusEffects.MR_PRESIDENT_KEY_REMOVED);
				sound(user, ModSoundEvents.MR_PRESIDENT_KEY_IN, 1.0F, 0.8F);
			}
		}

		@Override
		public Component getName(Power<?> context) {
			LivingEntity user = context != null ? context.getUser() : null;
			return user != null && MrPresidentPlayerRooms.isLocked(user) ? abilityName(context, ".insert") : super.getName(context);
		}
	}
}
