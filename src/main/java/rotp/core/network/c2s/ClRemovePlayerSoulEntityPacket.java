package rotp.core.network.c2s;

import rotp.core.PacketsRegister;
import rotp.core.subsystems.soul.SoulRespawnHold;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 1.16's skip of the ascension: the dead player's jump. There it removed the soul; here the soul rises on without its
 * player, and only where the server allows it (SoulRespawnHold#skip).
 */
public record ClRemovePlayerSoulEntityPacket(int soulEntityId) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<ClRemovePlayerSoulEntityPacket> type;

	public static class Handler implements PacketsRegister.PacketOGHandler<ClRemovePlayerSoulEntityPacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ClRemovePlayerSoulEntityPacket> type() {
			return type;
		}

		@Override
		public void encode(ClRemovePlayerSoulEntityPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeInt(packet.soulEntityId);
		}

		@Override
		public ClRemovePlayerSoulEntityPacket decode(RegistryFriendlyByteBuf buf) {
			return new ClRemovePlayerSoulEntityPacket(buf.readInt());
		}

		@Override
		public void handle(ClRemovePlayerSoulEntityPacket payload, IPayloadContext context) {
			if (context.player() instanceof ServerPlayer player) {
				SoulRespawnHold.skip(player, payload.soulEntityId);
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
