package rotp.core.api.time;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

/** Motion supplied by abilities in vanilla blocks per tick, independently of the current time-flow field. */
public final class TimeFlowMotion {
	private TimeFlowMotion() {}

	/** Reads an attribute with every modifier except the core time-flow field's modifier. */
	public static double unscaledAttributeValue(LivingEntity entity, Holder<Attribute> attribute) {
		return TimeFlowPlayerActions.attributeValueWithoutField(entity, attribute);
	}

	/** Converts a vanilla-unit velocity to one world tick of displacement for travel an ability performs itself. */
	public static Vec3 travelDisplacement(LivingEntity entity, Vec3 velocity) {
		return velocity.scale(TimeFlowPlayerActions.motionRate(entity));
	}

	/** Converts this tick's custom travel displacement back to vanilla-unit velocity. */
	public static Vec3 velocityFromTravel(LivingEntity entity, Vec3 displacement) {
		return displacement.scale(1.0 / TimeFlowPlayerActions.motionRate(entity));
	}

	/** Reads stored motion in vanilla velocity units, including the vertical component. */
	public static Vec3 velocityInVanillaUnits(LivingEntity entity) {
		return entity.getDeltaMovement().multiply(1.0, 1.0 / TimeFlowPlayerActions.motionRate(entity), 1.0);
	}

	/** Reads inherited movement, using the rate at which the server received a player's position update. */
	public static Vec3 knownMovementInVanillaUnits(LivingEntity entity) {
		return TimeFlowPlayerActions.knownMovementWithoutField(entity);
	}

	/**
	 * Adds an instantaneous velocity in vanilla units in the entity's current coordinate frame.
	 * Horizontal velocity is stored in vanilla units for travel to integrate; vertical travel uses rate-scaled velocity.
	 * The caller owns any packet or effect needed to reproduce the ability on the controlling client.
	 */
	public static void applyImpulse(LivingEntity entity, Vec3 impulse) {
		addOrSetImpulse(entity, impulse, false);
	}

	/** Replaces velocity with an instantaneous velocity in the same units as {@link #applyImpulse}. */
	public static void setImpulse(LivingEntity entity, Vec3 impulse) {
		addOrSetImpulse(entity, impulse, true);
	}

	private static void addOrSetImpulse(LivingEntity entity, Vec3 impulse, boolean replace) {
		float rate = TimeFlowPlayerActions.motionRate(entity);
		Vec3 velocity = impulse.multiply(1.0, rate, 1.0);
		if (replace) {
			entity.setDeltaMovement(velocity);
		} else {
			entity.addDeltaMovement(velocity);
		}
	}
}
