package rotp.core.network.c2s;

import rotp.core.PacketsRegister;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 1.16's skip of the ascension, which the owner took out on 12-22: kept for the protocol, and does nothing. */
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
		public void handle(ClRemovePlayerSoulEntityPacket payload, IPayloadContext context) {}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
