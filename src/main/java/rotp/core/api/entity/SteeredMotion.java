package rotp.core.api.entity;

import javax.annotation.Nullable;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.ApiStatus;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.TimeFlowMotion;
import rotp.core.network.s2c.MotionImpulsePayload;
import rotp.core.subsystems.powerimmunity.OwnMotionProof;

/**
 * Motion that an entity action or a projectile, ticked on both sides, gives a body each tick. A player, and a vehicle a
 * player steers, is moved by that player's own client alone: a motion the server sends there comes a tick late, already cut
 * by the server's own gravity and friction, so that hanging still becomes a slow fall. 1.16 sent none.
 */
public final class SteeredMotion {
	private SteeredMotion() {}

	/**
	 * Sets the body's motion, in blocks per tick. Called on both sides with the same motion: a client sets it on what it
	 * moves itself, the server on every body, and tells the clients as {@link #tellClients} does. For what a power does to
	 * its own user; what it does to others goes through {@link #setByPower}.
	 */
	public static void set(Entity body, Vec3 motion) {
		if (body.level().isClientSide() && !body.isControlledByLocalInstance()) {
			return;
		}
		body.setDeltaMovement(motion);
		tellClients(body);
	}

	/**
	 * As {@link #set}, for what the power of {@code powerUser} does to any body it meets, tick after tick: whoever is proof
	 * against it is left alone, unanswered and free of charge.
	 *
	 * @param powerUser whose power it is; null if nobody is known
	 * @return whether the body was not proof
	 */
	public static boolean setByPower(@Nullable LivingEntity powerUser, Entity body, Vec3 motion) {
		if (isProof(body, powerUser)) {
			return false;
		}
		set(body, motion);
		tellWhoeverBelievesToBeProof(body, powerUser);
		return true;
	}

	/**
	 * Whether the body is proof against being moved by the power of {@code powerUser}: only a question. The server knows it
	 * of every body, a client of its own player.
	 */
	public static boolean isProof(Entity body, @Nullable LivingEntity powerUser) {
		return body.level().isClientSide() ? believesToBeProof(body, powerUser)
				: PowerEffectImmunity.isProof(body, powerUser, Kind.DISPLACEMENT);
	}

	/**
	 * The server moved a player whose own client holds them to be proof, against a power that gets through to them: this one
	 * motion has to be sent. For whoever moves a body without {@link #setByPower}, after {@link #isProof}. Nothing on a client.
	 */
	public static void tellWhoeverBelievesToBeProof(Entity body, @Nullable LivingEntity powerUser) {
		if (!body.level().isClientSide() && believesToBeProof(body, powerUser)) {
			body.hurtMarked = true;
		}
	}

	private static boolean believesToBeProof(Entity body, @Nullable LivingEntity powerUser) {
		return body instanceof Player player && OwnMotionProof.isSeen(player)
				&& (powerUser == null || StandNullificationEvent.standUserOf(powerUser) != player);
	}

	/**
	 * For what somebody else's power adds to a player's motion, tick after tick: decided by the server, added by the player's
	 * own client to the steps they make. A motion sent in place of theirs would take those steps away, however weak the pull.
	 * Server.
	 *
	 * @param powerUser whose power it is; null if nobody is known
	 * @param impulse in vanilla blocks per tick ({@link TimeFlowMotion})
	 * @param maxSpeed the impulse makes nobody faster than this, in blocks per tick; whoever is faster already is not slowed
	 * @return false if the player is proof against it: left alone, unanswered and free of charge
	 */
	public static boolean push(@Nullable LivingEntity powerUser, ServerPlayer player, Vec3 impulse, double maxSpeed) {
		if (isProof(player, powerUser)) {
			return false;
		}
		addTo(player, impulse, maxSpeed);
		PacketDistributor.sendToPlayer(player, new MotionImpulsePayload(player.server.getTickCount(),
				impulse.x, impulse.y, impulse.z, maxSpeed));
		return true;
	}

	/** What {@link #push} does to the player's motion, on either side. */
	@ApiStatus.Internal
	public static void addTo(Player player, Vec3 impulse, double maxSpeed) {
		TimeFlowMotion.setImpulse(player, addWithin(TimeFlowMotion.velocityInVanillaUnits(player), impulse, maxSpeed));
		player.hasImpulse = true;
	}

	/** As much of the impulse as leaves the motion no faster than {@code maxSpeed}, or than it was. */
	public static Vec3 addWithin(Vec3 motion, Vec3 impulse, double maxSpeed) {
		Vec3 result = motion.add(impulse);
		double limitSqr = Math.max(maxSpeed * maxSpeed, motion.lengthSqr());
		if (result.lengthSqr() <= limitSqr) {
			return result;
		}
		double a = impulse.lengthSqr();
		double b = motion.dot(impulse);
		double fraction = Mth.clamp((Math.sqrt(b * b + a * (limitSqr - motion.lengthSqr())) - b) / a, 0, 1);
		return motion.add(impulse.scale(fraction));
	}

	/**
	 * Puts this motion in place of the player's own and sends it at once, whole. One sent by {@code hurtMarked} waits for the
	 * next tick, by which the server's own ground and gravity have cut it. Server.
	 */
	public static void replace(ServerPlayer player, Vec3 motion) {
		player.setDeltaMovement(motion);
		player.hasImpulse = true;
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
	}

	/** Has the server send the body's motion to the clients, unless a player's client moves it. Nothing on a client. */
	public static void tellClients(Entity body) {
		if (!body.level().isClientSide() && !isMovedByItsClient(body)) {
			body.hurtMarked = true;
		}
	}

	/** Whether the body is a player or steered by one. Either side. */
	public static boolean isMovedByItsClient(Entity body) {
		return body instanceof Player || body.getControllingPassenger() instanceof Player;
	}
}
