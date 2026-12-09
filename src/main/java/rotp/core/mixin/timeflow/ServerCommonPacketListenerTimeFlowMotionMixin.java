package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;

import rotp.core.network.s2c.EntitySyncMotionBypassingPacket;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * A field player's own velocity, sent to it whole after vanilla's motion packet, which keeps at most 3.9 blocks a tick
 * on each axis: a knock-up kept in world units passes that at high rates (at 20 times the client rose a quarter as
 * high). Its client takes the exact velocity after the packet (EntitySyncMotionBypassingPacket). Only a packet built
 * from the player, as a hit's knockback through the entity tracker, a player's attack, a mace or another mod builds it,
 * and as the velocity was when it was built ({@link ClientboundSetEntityMotionPacketTimeFlowMixin}). A packet of a
 * vector of its own, as another mod sends a kick or a dash, goes as its sender chose it.
 */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerTimeFlowMotionMixin {
	@Unique private static final double PACKET_LIMIT = 3.9;

	// After the packet went: only a check of its type for any other.
	@ModifyVariable(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("RETURN"), argsOnly = true)
	private Packet<?> jojo_ripples$sendWholeMotion(Packet<?> packet) {
		if (packet instanceof ClientboundSetEntityMotionPacket motion
				&& (Object) this instanceof ServerGamePacketListenerImpl game && game.player != null
				&& motion.getId() == game.player.getId()) {
			ServerPlayer player = game.player;
			Vec3 velocity = ((TimeFlowPlayerActions.SentMotion) motion).jojo_ripples$sentMotion();
			if (velocity != null && (Math.abs(velocity.x) > PACKET_LIMIT || Math.abs(velocity.y) > PACKET_LIMIT
					|| Math.abs(velocity.z) > PACKET_LIMIT) && TimeFlowPlayerActions.motionRate(player) != 1.0F) {
				game.send(new EntitySyncMotionBypassingPacket(player.getId(), velocity));
			}
		}
		return packet;
	}
}
