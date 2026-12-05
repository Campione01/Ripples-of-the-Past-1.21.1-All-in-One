package rotp.core.subsystems.time;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.EntityTimeRates.Channel;
import rotp.core.core.JojoMod;

/**
 * A player's rates in a time-flow field, on both sides. The server reads them from the fields and writes them into the
 * transient modifier {@code jojo_ripples:time_flow}; vanilla's attribute packets carry it, and a client reads its
 * players' rates back from it: movement speed carries the MOTION rate, block break speed the BEING rate (the server
 * grants STAND_ACTIONS on the same terms as BEING). One lookup serves the mixins of both sides, so a client moves its
 * own player exactly as the server would.
 */
@ApiStatus.Internal
public final class TimeFlowPlayerActions {
	private static final ResourceLocation FIELD_MODIFIER = JojoMod.resLoc("time_flow");
	private static final ResourceLocation PERSONAL_MODIFIER = JojoMod.resLoc("personal_time");
	private static volatile boolean syncedRatesSeen;

	private TimeFlowPlayerActions() {}

	/**
	 * A player body that is not a client's but moves from synced attributes all the same: the parity GameTests run one
	 * in a server level beside the server's player.
	 */
	public interface SyncedBody {}

	/** The field rate at the last ordinary position report, before another rate change or a vehicle handoff. */
	public interface ReportedMotion {
		float jojo_ripples$reportedMotionRate();
	}

	public static float motionRate(LivingEntity entity) {
		if (entity instanceof ServerPlayer) {
			return playerRate(Channel.MOTION, entity);
		}
		return usesSyncedRates(entity) ? syncedRate(entity, Attributes.MOVEMENT_SPEED) : 1.0F;
	}

	public static float actionRate(LivingEntity entity) {
		if (entity instanceof ServerPlayer) {
			return playerRate(Channel.BEING, entity);
		}
		return usesSyncedRates(entity) ? syncedRate(entity, Attributes.BLOCK_BREAK_SPEED) : 1.0F;
	}

	/** Whether this entity's field rates come from its synced modifiers: a client's players. */
	public static boolean usesSyncedRates(Entity entity) {
		return entity instanceof Player && !(entity instanceof ServerPlayer)
				&& (entity.level().isClientSide() || entity instanceof SyncedBody);
	}

	/**
	 * The rate the server settled for this channel of a synced player, {@link EntityTimeRates#NO_RATE} when no field
	 * governs it there.
	 */
	public static float syncedFieldRate(Channel channel, Entity entity) {
		if (!(entity instanceof Player player)) {
			return EntityTimeRates.NO_RATE;
		}
		Holder<Attribute> carrier = switch (channel) {
			case MOTION -> Attributes.MOVEMENT_SPEED;
			case BEING, STAND_ACTIONS -> Attributes.BLOCK_BREAK_SPEED;
			default -> null;
		};
		if (carrier == null) {
			return EntityTimeRates.NO_RATE;
		}
		AttributeModifier modifier = syncedModifier(player, carrier);
		return modifier == null ? EntityTimeRates.NO_RATE : carriedRate(modifier);
	}

	/**
	 * Whether a synced player has carried a field rate in this JVM. A client of a remote server keeps no field and
	 * maybe no provider of its own: TimeFlowFields counts this as having fields, so that the rates are asked at all.
	 */
	public static boolean syncedRatesSeen() {
		return syncedRatesSeen;
	}

	/** A client left its server: the next one starts without a rate seen. */
	public static void forgetSyncedRates() {
		syncedRatesSeen = false;
	}

	private static float playerRate(Channel channel, LivingEntity entity) {
		return PersonalTime.combine(fieldOrNormal(channel, entity), personalOrNormal(entity));
	}

	private static float personalOrNormal(Entity entity) {
		float personal = EntityTimeRates.personalRate(entity);
		// Zero is carried separately from the positive movement and action attributes.
		return personal == 0.0F ? 1.0F : personal;
	}

	private static float fieldOrNormal(Channel channel, Entity entity) {
		float field = EntityTimeRates.fieldRate(channel, entity);
		return Float.isNaN(field) ? 1.0F : field;
	}

	public static float syncedPersonalRate(Entity entity) {
		if (!(entity instanceof Player player)) return 1.0F;
		AttributeModifier modifier = modifier(player, Attributes.MOVEMENT_SPEED, PERSONAL_MODIFIER);
		if (modifier == null) return 1.0F;
		syncedRatesSeen = true;
		return carriedRate(modifier);
	}

	private static float syncedRate(LivingEntity entity, Holder<Attribute> carrier) {
		AttributeModifier field = syncedModifier(entity, carrier);
		AttributeModifier personal = modifier(entity, carrier, PERSONAL_MODIFIER);
		if (personal != null) syncedRatesSeen = true;
		return combinedModifiers(field, personal);
	}

	private static float combinedModifiers(@Nullable AttributeModifier field, @Nullable AttributeModifier personal) {
		return (field == null ? 1.0F : carriedRate(field)) * (personal == null ? 1.0F : carriedRate(personal));
	}

	@Nullable
	private static AttributeModifier syncedModifier(LivingEntity entity, Holder<Attribute> carrier) {
		AttributeModifier modifier = fieldModifier(entity, carrier);
		if (modifier != null && !syncedRatesSeen) {
			syncedRatesSeen = true;
		}
		return modifier;
	}

	@Nullable
	private static AttributeModifier fieldModifier(LivingEntity entity, Holder<Attribute> attribute) {
		return modifier(entity, attribute, FIELD_MODIFIER);
	}

	@Nullable
	private static AttributeModifier modifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id) {
		AttributeInstance instance = entity.getAttribute(attribute);
		return instance == null ? null : instance.getModifier(id);
	}

	// The server wrote rate - 1 from a float, so the sum gives that float back exactly.
	private static float carriedRate(AttributeModifier modifier) {
		float rate = (float) (1.0 + modifier.amount());
		return Float.isFinite(rate) && rate > 0.0F ? rate : 1.0F;
	}

	/**
	 * These transient modifiers travel through vanilla's attribute packets. The player gets the changed ones at once:
	 * the entity tracker sends them a tick or two later, and until then its client would move at the old rate.
	 */
	public static void updateMotionAttributes(ServerPlayer player, float rate) {
		List<AttributeInstance> changed = new ArrayList<>(4);
		float field = personalOrNormal(player) == 1.0F ? rate : fieldOrNormal(Channel.MOTION, player);
		setClockMultipliers(player, Attributes.MOVEMENT_SPEED, field, rate, changed);
		setClockMultipliers(player, NeoForgeMod.SWIM_SPEED, field, rate, changed);
		double gravityMultiplier = (double) rate * rate;
		setMultiplier(player, Attributes.GRAVITY, gravityMultiplier, changed);
		setMultiplier(player, Attributes.JUMP_STRENGTH, jumpMultiplier(player, gravityMultiplier), changed);
		sendNow(player, changed);
	}

	public static float updateMiningAttribute(ServerPlayer player) {
		float rate = actionRate(player);
		List<AttributeInstance> changed = new ArrayList<>(1);
		setClockMultipliers(player, Attributes.BLOCK_BREAK_SPEED, fieldOrNormal(Channel.BEING, player), rate, changed);
		sendNow(player, changed);
		return rate;
	}

	/** The field's factor in the entity's movement speed, on either side: 1 without the modifier. */
	public static float appliedMovementMultiplier(LivingEntity entity) {
		return entity instanceof Player ? combinedModifiers(fieldModifier(entity, Attributes.MOVEMENT_SPEED),
				modifier(entity, Attributes.MOVEMENT_SPEED, PERSONAL_MODIFIER)) : 1.0F;
	}

	public static double attributeValueWithoutField(LivingEntity entity, Holder<Attribute> attribute) {
		AttributeInstance applied = entity.getAttribute(attribute);
		if (applied == null || !applied.hasModifier(FIELD_MODIFIER) && !applied.hasModifier(PERSONAL_MODIFIER)) {
			return entity.getAttributeValue(attribute);
		}
		// A capped value cannot be recovered by division. Reuse vanilla's modifier order and attribute bounds.
		AttributeInstance unscaled = new AttributeInstance(attribute, ignored -> {});
		unscaled.replaceFrom(applied);
		unscaled.removeModifier(FIELD_MODIFIER);
		unscaled.removeModifier(PERSONAL_MODIFIER);
		return unscaled.getValue();
	}

	public static Vec3 knownMovementWithoutField(LivingEntity entity) {
		if (entity instanceof ServerPlayer player) {
			Vec3 movement = player.getKnownMovement();
			return !player.isPassenger() && player instanceof ReportedMotion sample
					? movement.scale(1.0 / sample.jojo_ripples$reportedMotionRate()) : movement;
		}
		Vec3 movement = entity.getKnownMovement();
		return movement.multiply(1.0, 1.0 / motionRate(entity), 1.0);
	}

	/** Whether this gravity instance has the field's speeding-up modifier, on either side. */
	public static boolean hasAcceleratedGravity(AttributeInstance gravity) {
		AttributeModifier modifier = gravity.getModifier(FIELD_MODIFIER);
		return modifier != null && modifier.amount() > 0.0;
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
		double scaledGravity = gravity * gravityMultiplier;
		double height = MotionTimeScale.jumpHeight(power, gravity);
		return MotionTimeScale.powerForHeight(height, scaledGravity) / power;
	}

	private static void setMultiplier(ServerPlayer player, Holder<Attribute> attribute, double multiplier,
			List<AttributeInstance> changed) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance != null && setMultiplier(instance, multiplier)) {
			changed.add(instance);
		}
	}

	private static void setClockMultipliers(ServerPlayer player, Holder<Attribute> attribute, float field, float total,
			List<AttributeInstance> changed) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance != null && (setMultiplier(instance, field) | setMultiplier(instance, PERSONAL_MODIFIER, (double) total / field))) {
			changed.add(instance);
		}
	}

	private static boolean setMultiplier(AttributeInstance instance, double multiplier) {
		return setMultiplier(instance, FIELD_MODIFIER, multiplier);
	}

	private static boolean setMultiplier(AttributeInstance instance, ResourceLocation id, double multiplier) {
		AttributeModifier previous = instance.getModifier(id);
		if (multiplier == 1.0) {
			if (previous == null) {
				return false;
			}
			instance.removeModifier(id);
			return true;
		}
		if (previous != null && previous.amount() == multiplier - 1.0) {
			return false;
		}
		instance.addOrUpdateTransientModifier(new AttributeModifier(
				id, multiplier - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		return true;
	}

	private static void sendNow(ServerPlayer player, List<AttributeInstance> changed) {
		if (!changed.isEmpty() && player.connection != null) {
			player.connection.send(new ClientboundUpdateAttributesPacket(player.getId(), changed));
		}
	}
}
