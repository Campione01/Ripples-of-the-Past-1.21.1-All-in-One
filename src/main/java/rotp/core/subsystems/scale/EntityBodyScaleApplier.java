package rotp.core.subsystems.scale;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import rotp.core.JojoModConfig;
import rotp.core.JojoModLivingVariables;
import rotp.core.api.stand.StandUserSize;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.powers.hamon.HamonBlastExplosion;
import rotp.core.mixin.entity_like_player.npc.LivingEntityAccessor;
import rotp.core.mixin.entity_like_player.npc.ServerPlayerAccessor;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

public final class EntityBodyScaleApplier {
	private static final ResourceLocation BASE = JojoMod.resLoc("body_scale_base");
	private static final ResourceLocation SPEED = JojoMod.resLoc("body_scale_attack_speed");
	private static final ResourceLocation MINING = JojoMod.resLoc("body_scale_mining");
	private static final TagKey<DamageType> MOMENTUM = TagKey.create(Registries.DAMAGE_TYPE, JojoMod.resLoc("momentum_damage"));

	private EntityBodyScaleApplier() {}

	public static void tickLiving(LivingEntity user) {
		if (user.level().isClientSide() || user instanceof StandEntity) return;
		var config = JojoModConfig.getCommonConfigInstance(false).standBodyScale;
		AttributeInstance mining = user.getAttribute(Attributes.BLOCK_BREAK_SPEED);
		boolean scaleMining = mining != null && config.enableBodyScale.get() && config.smallBodyBlockBreaking.get();
		var measured = config.scaleBodyBaseAttributes.get() || scaleMining ? StandUserSize.body(user) : StandUserSize.IDENTITY;
		var size = config.scaleBodyBaseAttributes.get() ? measured : StandUserSize.IDENTITY;
		var state = JojoModLivingVariables.getIfPresent(user);
		boolean active = size.bodyScale() != 1 || size.bodyHealthScale() != 1;
		if (mining != null) {
			float physical = scaleMining ? StandUserSize.physicalScale(user, measured) : 1;
			if (physical < 1) {
				// The rank rule works on the final BreakSpeed event. Cancel Pehkui's independent mining factor once.
				mining.removeModifier(BASE);
				modifier(mining, MINING, 1.0 / PehkuiScaleBridge.mining(user) - 1, Operation.ADD_MULTIPLIED_TOTAL);
			}
			else {
				mining.removeModifier(MINING);
				base(user, Attributes.BLOCK_BREAK_SPEED, size.bodyScale(), active ? PehkuiScaleBridge.mining(user) : 1);
			}
		}
		if (!active && (state == null || state.bodyScaleMaximum == 0 && state.loadedBodyHealthFraction < 0)) return;
		if (state == null) state = JojoModLivingVariables.get(user);

		float maxBeforeBody = user.getMaxHealth();
		float oldMax = state.bodyScaleMaximum > 0 ? state.bodyScaleMaximum : maxBeforeBody;
		double body = size.bodyScale();
		base(user, Attributes.MAX_HEALTH, size.bodyHealthScale(), active ? PehkuiScaleBridge.health(user) : 1);
		base(user, Attributes.ATTACK_DAMAGE, body, 1);
		base(user, Attributes.ATTACK_KNOCKBACK, body, active ? PehkuiScaleBridge.knockback(user) : 1);
		base(user, Attributes.ARMOR, body, 1);
		base(user, Attributes.ARMOR_TOUGHNESS, body, 1);
		base(user, Attributes.KNOCKBACK_RESISTANCE, body, 1);
		AttributeInstance speed = user.getAttribute(Attributes.ATTACK_SPEED);
		if (speed != null) {
			modifier(speed, SPEED, Math.max(config.attackSpeedFloor.get(), body) - 1, Operation.ADD_MULTIPLIED_TOTAL);
		}

		float newMax = user.getMaxHealth();
		if (state.loadedBodyHealthFraction >= 0) {
			user.setHealth(state.loadedBodyHealthFraction * newMax);
			state.loadedBodyHealthFraction = -1;
		}
		else if (newMax != oldMax) {
			float health = user.getHealth();
			user.setHealth(health / oldMax * newMax);
			if (newMax < maxBeforeBody && user.getHealth() < health && user instanceof ServerPlayer player) {
				shrinkShownHealth(player, maxBeforeBody, newMax);
			}
		}
		state.bodyScaleMaximum = active ? newMax : 0;
	}

	/**
	 * A client takes every fall of its player's health in ClientboundSetHealthPacket for a blow (LocalPlayer.hurtTo), but
	 * not one in the entity data. So the health this client knows shrinks with the body there first, and only what the
	 * player lost beyond that is left for the health packet.
	 */
	private static void shrinkShownHealth(ServerPlayer player, float oldMax, float newMax) {
		var sent = (ServerPlayerAccessor) player;
		float shown = sent.jojo_ripples$lastSentHealth();
		// not above zero: vanilla's mark that this client has been told no health yet
		if (shown <= 0 || player.connection == null) return;
		shown = shown / oldMax * newMax;
		player.connection.send(new ClientboundSetEntityDataPacket(player.getId(),
				List.of(SynchedEntityData.DataValue.create(LivingEntityAccessor.jojo_ripples$healthData(), shown))));
		sent.jojo_ripples$setLastSentHealth(shown);
	}

	public static void beforeHealthClamp(LivingEntity user) {
		if (user.level().isClientSide() || user instanceof StandEntity) return;
		var state = JojoModLivingVariables.getIfPresent(user);
		if (state != null && state.bodyScaleMaximum > 0 && state.bodyScaleMaximum != user.getMaxHealth()) {
			user.setHealth(user.getHealth() / state.bodyScaleMaximum * user.getMaxHealth());
			state.bodyScaleMaximum = user.getMaxHealth();
		}
	}

	private static void base(LivingEntity user, Holder<Attribute> attribute, double scale, float external) {
		AttributeInstance value = user.getAttribute(attribute);
		if (value == null) return;
		double amount = BodyScaleMath.baseDelta(value.getBaseValue(), scale);
		if (external != 1) {
			// Pehkui multiplies the total, including flat bonuses. Undo that factor on the whole additive sum.
			double fixed = value.getBaseValue();
			for (var m : value.getModifiers()) {
				if (m.operation() == Operation.ADD_VALUE && !m.id().equals(BASE)) fixed += m.amount();
			}
			amount = (fixed + amount) / external - fixed;
		}
		modifier(value, BASE, amount, Operation.ADD_VALUE);
	}

	private static void modifier(AttributeInstance value, ResourceLocation id, double amount, Operation operation) {
		if (amount == 0) {
			value.removeModifier(id);
			return;
		}
		AttributeModifier previous = value.getModifier(id);
		if (previous == null || previous.amount() != amount) {
			value.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
		}
	}

	/** How many times its amount a hit takes from the target because of the target's body size. Server side. */
	public static float bodyDamageTaken(LivingEntity target, DamageSource source) {
		var config = JojoModConfig.getCommonConfigInstance(false).standBodyScale;
		if (target instanceof StandEntity || !config.enableBodyScale.get() || !config.scaleIncomingDamage.get()
				|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return 1;
		boolean momentum = source.is(MOMENTUM) || HamonBlastExplosion.isMomentumDamage(source);
		return BodyScaleMath.incoming(StandUserSize.body(target).bodyScale(), momentum, false,
				config.enlargementSymmetricDamageTaken.get(), config.incomingDamageMaxMultiplier.get(),
				config.momentumDamageMaxMultiplier.get());
	}

	public static void incomingDamage(LivingIncomingDamageEvent event) {
		LivingEntity target = event.getEntity();
		if (target.level().isClientSide() || target instanceof StandEntity) return;
		var config = JojoModConfig.getCommonConfigInstance(false).standBodyScale;
		if (!config.enableBodyScale.get()) return;
		DamageSource source = event.getSource() instanceof StandLinkDamageSource link ? link.actualSource : event.getSource();
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
		float multiplier = bodyDamageTaken(target, source);
		if (config.scaleIncomingDamage.get() && StandUserSize.body(target).bodyScale() != 1) {
			multiplier *= PehkuiScaleBridge.defense(target);
		}
		// Pehkui applies attack / defense to the entire hit in getDamageAfterArmorAbsorb.
		// Compensating here leaves the attacker's weapon and the already-scaled skill bonus intact.
		if (source.getEntity() instanceof LivingEntity attacker && !(attacker instanceof StandEntity)
				&& config.scaleBodyBaseAttributes.get()) {
			float attack = PehkuiScaleBridge.attack(attacker);
			if (attack != 1 && StandUserSize.body(attacker).bodyScale() != 1) multiplier /= attack;
		}
		if (multiplier != 1) event.setAmount(event.getAmount() * multiplier);
	}

	public static void knockback(LivingKnockBackEvent event) {
		LivingEntity target = event.getEntity();
		if (target.level().isClientSide()) return;
		DamageSource source = DamageSourceModified.currentKnockbackSource(target);
		if (source == null || !(source.getDirectEntity() instanceof LivingEntity attacker)
				|| attacker instanceof StandEntity || attacker != source.getEntity()
				|| source.is(DamageTypeTags.IS_EXPLOSION) || HamonBlastExplosion.isMomentumDamage(source)) return;
		var config = JojoModConfig.getCommonConfigInstance(false).standBodyScale;
		if (!config.enableBodyScale.get() || !config.scaleBodyBaseAttributes.get()) return;
		float body = StandUserSize.body(attacker).bodyScale();
		if (body != 1) {
			float delta = config.meleeImpulse.get().floatValue() * (body / PehkuiScaleBridge.knockback(attacker) - 1);
			if (source instanceof DamageSourceModified modified) delta *= modified.jojo_ripples$knockbackMultiplier();
			event.setStrength(event.getStrength() + delta);
		}
	}
}
