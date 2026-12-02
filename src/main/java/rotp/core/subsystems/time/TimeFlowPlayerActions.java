package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForgeMod;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.EntityTimeRates.Channel;
import rotp.core.core.JojoMod;

@ApiStatus.Internal
public final class TimeFlowPlayerActions {
	private static final ResourceLocation FIELD_MODIFIER = JojoMod.resLoc("time_flow");

	private TimeFlowPlayerActions() {}

	public static float motionRate(LivingEntity entity) {
		return entity instanceof ServerPlayer ? fieldRate(Channel.MOTION, entity) : 1.0F;
	}

	public static float actionRate(LivingEntity entity) {
		return entity instanceof ServerPlayer ? fieldRate(Channel.BEING, entity) : 1.0F;
	}

	private static float fieldRate(Channel channel, LivingEntity entity) {
		float rate = EntityTimeRates.fieldRate(channel, entity);
		return Float.isNaN(rate) ? 1.0F : rate;
	}

	/** These transient modifiers travel through vanilla's attribute packets. */
	public static void updateMotionAttributes(ServerPlayer player, float rate) {
		setMultiplier(player, Attributes.MOVEMENT_SPEED, rate);
		setMultiplier(player, NeoForgeMod.SWIM_SPEED, rate);
		double gravityMultiplier = (double) rate * rate;
		setMultiplier(player, Attributes.GRAVITY, gravityMultiplier);
		setMultiplier(player, Attributes.JUMP_STRENGTH, jumpMultiplier(player, gravityMultiplier));
	}

	public static float updateMiningAttribute(ServerPlayer player) {
		float rate = actionRate(player);
		setMultiplier(player, Attributes.BLOCK_BREAK_SPEED, rate);
		return rate;
	}

	public static float appliedMovementMultiplier(LivingEntity entity) {
		AttributeInstance movementSpeed = entity instanceof ServerPlayer
				? entity.getAttribute(Attributes.MOVEMENT_SPEED) : null;
		AttributeModifier modifier = movementSpeed == null ? null : movementSpeed.getModifier(FIELD_MODIFIER);
		return modifier == null ? 1.0F : (float) (1.0 + modifier.amount());
	}

	private static double jumpMultiplier(ServerPlayer player, double gravityMultiplier) {
		if (gravityMultiplier == 1.0) {
			return 1.0;
		}
		double gravity = player.getAttributeBaseValue(Attributes.GRAVITY);
		double power = player.getAttributeBaseValue(Attributes.JUMP_STRENGTH);
		if (gravity <= 0.0 || power <= 0.0) {
			return 1.0;
		}
		double scaledGravity = Attributes.GRAVITY.value().sanitizeValue(gravity * gravityMultiplier);
		double height = MotionTimeScale.jumpHeight(power, gravity);
		return MotionTimeScale.powerForHeight(height, scaledGravity) / power;
	}

	private static void setMultiplier(ServerPlayer player, Holder<Attribute> attribute, double multiplier) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier previous = instance.getModifier(FIELD_MODIFIER);
		if (multiplier == 1.0) {
			if (previous != null) {
				instance.removeModifier(FIELD_MODIFIER);
			}
		}
		else if (previous == null || previous.amount() != multiplier - 1.0) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(
					FIELD_MODIFIER, multiplier - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
