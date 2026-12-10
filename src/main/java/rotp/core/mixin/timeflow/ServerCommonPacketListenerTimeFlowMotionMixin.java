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
import rotp.core.subsystems.time.ForeignMotion;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * A field player's own velocity, sent to it whole after vanilla's motion packet, which keeps at most 3.9 blocks a tick
 * on each axis: a knock-up kept in world units passes that at high rates (at 20 times the client rose a quarter as
 * high). Its client takes the exact velocity after the packet (EntitySyncMotionBypassingPacket). Only a packet built
 * from the player, as a hit's knockback through the entity tracker, a player's attack, a mace or another mod builds it,
 * and as the velocity was when it was built ({@link ClientboundSetEntityMotionPacketTimeFlowMixin}).
 * <p>
 * A packet of a vector of its own another mod sends, as a kick or a dash in the air, gives the vector in vanilla's units,
 * as its write would: its client, which takes the packet's vector as it keeps a velocity, then takes it as the field
 * keeps another mod's set, so that a kick rises as high as vanilla's ({@link ForeignMotion#setOnce}). The core's and its
 * add-ons' own packets go as they are.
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
			if (velocity != null) {
				if ((Math.abs(velocity.x) > PACKET_LIMIT || Math.abs(velocity.y) > PACKET_LIMIT
						|| Math.abs(velocity.z) > PACKET_LIMIT) && TimeFlowPlayerActions.motionRate(player) != 1.0F) {
					game.send(new EntitySyncMotionBypassingPacket(player.getId(), velocity));
				}
			}
			else {
				// What the client takes of the packet: vanilla's 1/8000 of a block, each axis cut to 3.9.
				Vec3 sent = new Vec3(motion.getXa(), motion.getYa(), motion.getZa());
				Vec3 kept = ForeignMotion.setOnce(player, sent);
				// The same at vanilla's rate and for no vertical velocity: no stack walked.
				if (!kept.equals(sent) && ForeignMotion.sentByAnotherMod(player)) {
					game.send(new EntitySyncMotionBypassingPacket(player.getId(), kept));
				}
			}
		}
		return packet;
	}
}
