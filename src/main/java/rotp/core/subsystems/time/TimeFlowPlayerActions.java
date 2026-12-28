package rotp.core.subsystems.time;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.EntityTimeRates.Channel;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.directional_gravity.DirectionalGravityRuntime;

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

	/**
	 * Implemented by Player: a client's climb or descent input for creative flight in this tick, in vanilla units, which
	 * travel then adds once in each of the tick's vanilla ticks.
	 */
	public interface FlightLift {
		void jojo_ripples$liftFlight(double lift);
	}

	/**
	 * Implemented by Player: the push of the currents a field player stands in, in vanilla units, held from its base tick
	 * for its travel. Taking it clears it. The carry is what the last travel's fluid drag left of the horizontal velocity
	 * against vanilla's: d^(r - 1) for a drag d, 1 after a travel out of a fluid.
	 */
	public interface FluidCurrent {
		Vec3 jojo_ripples$takeFluidCurrent();

		void jojo_ripples$setFluidCarry(double carry);
	}

	/** The field rate at the last ordinary position report, before another rate change or a vehicle handoff. */
	public interface ReportedMotion {
		float jojo_ripples$reportedMotionRate();
	}

	/**
	 * Implemented by ClientboundSetEntityMotionPacket: the velocity a packet built from an entity read, before vanilla's
	 * cut to 3.9. Null for a packet built from a vector, and for one read off the wire.
	 */
	public interface SentMotion {
		Vec3 jojo_ripples$sentMotion();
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
		// The zero-clock packet freezes the body. Attribute and motion conversions need positive factors.
		return Float.isNaN(field) || field == 0 ? 1.0F : field;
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

	/**
	 * The change a vanilla-unit impulse makes to a field player's velocity, which keeps its vertical part in world
	 * units: the horizontal part as it is, the vertical one added in vanilla units and taken back through
	 * {@link MotionTimeScale#verticalToWorld}, so that a launch rises as high as vanilla's.
	 */
	public static Vec3 impulseInMotionUnits(LivingEntity entity, Vec3 impulse) {
		if (impulse.y == 0.0 || motionRate(entity) == 1.0F) {
			return impulse;
		}
		double world = entity.getDeltaMovement().y;
		double vanilla = verticalInVanillaUnits(entity, world);
		return new Vec3(impulse.x, verticalInMotionUnits(entity, vanilla + impulse.y) - world, impulse.z);
	}

	/**
	 * A field player's vertical velocity, kept in world units, in vanilla units: {@link MotionTimeScale#verticalToVanilla}.
	 * Flying or gliding, r times vanilla's. Resting on a fluid's bottom, the fluid's sink: travel gives r times vanilla's
	 * raised by the push factor of the fluid's vertical drag.
	 */
	public static double verticalInVanillaUnits(LivingEntity entity, double world) {
		float rate = motionRate(entity);
		if (rate == 1.0F) {
			return world;
		}
		if (holdsVerticalLinearly(entity)) {
			return world / rate;
		}
		boolean inFluid = entity.isInFluidType((fluid, height) -> height > 0.0);
		if (inFluid && entity.onGround() && world < 0.0) {
			return world / (rate * MotionTimeScale.pushFactor(fluidVerticalDrag(entity),
					MotionTimeScale.fluidDragRate(entity, rate)));
		}
		return MotionTimeScale.verticalToVanilla(world, vanillaGravity(entity, rate), rate, entity.onGround() && !inFluid);
	}

	/**
	 * A vanilla-unit vertical velocity given to a field player at once: {@link MotionTimeScale#verticalToWorld}; flying
	 * or gliding, r times it.
	 */
	public static double verticalInMotionUnits(LivingEntity entity, double vanilla) {
		float rate = motionRate(entity);
		if (rate == 1.0F) {
			return vanilla;
		}
		return holdsVerticalLinearly(entity) ? vanilla * rate
				: MotionTimeScale.verticalToWorld(vanilla, vanillaGravity(entity, rate), rate);
	}

	// Creative flight and a glide divide the vertical velocity by r for their vanilla ticks (PlayerTimeFlowFlightMixin,
	// LivingEntityFluidTimeMixin).
	private static boolean holdsVerticalLinearly(LivingEntity entity) {
		return entity.isFallFlying() || entity instanceof Player player && player.getAbilities().flying;
	}

	// travel's vertical drag in the fluid: deep lava's 0.5, otherwise 0.8
	private static double fluidVerticalDrag(LivingEntity entity) {
		return entity.isInLava() && entity.getFluidHeight(FluidTags.LAVA) > entity.getFluidJumpThreshold() ? 0.5
				: (double) 0.8F;
	}

	/** The entity's gravity without the field's modifier, the rate squared; any other modifier stays. */
	public static double vanillaGravity(LivingEntity entity, float rate) {
		return entity.getGravity() / ((double) rate * rate);
	}

	/** The motion an impulse added to the old one would set, with the impulse taken as {@link #impulseInMotionUnits}. */
	public static Vec3 motionWithImpulse(LivingEntity entity, Vec3 before, Vec3 after) {
		return motionRate(entity) == 1.0F ? after : before.add(impulseInMotionUnits(entity, after.subtract(before)));
	}

	/**
	 * LocalPlayer's climb or descent input of creative flight at a field rate: Player.travel adds it once in each vanilla
	 * tick of the tick (PlayerTimeFlowFlightMixin). False when it is vanilla's to add.
	 */
	public static boolean liftFlight(Player player, double lift) {
		if (!player.getAbilities().flying || !(player instanceof FlightLift flight) || motionRate(player) == 1.0F) {
			return false;
		}
		flight.jojo_ripples$liftFlight(lift);
		return true;
	}

	/**
	 * LocalPlayer.aiStep's velocity with creative flight's climb or descent added (LocalPlayerTimeFlowMotionMixin): at a
	 * field rate the input is taken up for travel ({@link #liftFlight}), else the velocity is set. Under a turned gravity
	 * the gravity's wrapper of the same call takes the input up in the player's own frame
	 * (DirectionalGravityRuntime.setFlightMotion). Whichever of the two runs outside the other sees vanilla's velocity,
	 * which is the velocity before with the input added to its height, and takes the input up: the inner one is then not
	 * called. The inner one, called, finds nothing to take up.
	 */
	public static void setFlightMotion(Player player, Vec3 motion, Consumer<Vec3> set) {
		if (!liftFlight(player, motion.y - player.getDeltaMovement().y)) {
			set.accept(motion);
		}
	}

	/** LocalPlayer's sneak down a fluid, scaled as LivingEntity's kick up it: {@link MotionTimeScale#fluidSinkFactor}. */
	public static void sinkInFluid(LivingEntity entity, FluidType fluid, Runnable sink) {
		double factor = MotionTimeScale.fluidSinkFactor(entity, fluid);
		if (factor == 1.0) {
			sink.run();
			return;
		}
		try (var frame = DirectionalGravityRuntime.enterLocalFrame(entity)) {
			double before = entity.getDeltaMovement().y;
			sink.run();
			Vec3 after = entity.getDeltaMovement();
			entity.setDeltaMovement(after.x, before + (after.y - before) * factor, after.z);
		}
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
