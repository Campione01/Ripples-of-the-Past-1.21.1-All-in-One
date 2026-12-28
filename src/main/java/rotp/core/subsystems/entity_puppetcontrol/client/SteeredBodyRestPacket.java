package rotp.core.subsystems.entity_puppetcontrol.client;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientProxy;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The steered body struck or shot, and its guide sees at the crosshair how long it takes until it can again. */
public record SteeredBodyRestPacket(int ticks) implements CustomPacketPayload {

	private static CustomPacketPayload.Type<SteeredBodyRestPacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<SteeredBodyRestPacket> {
		private static final StreamCodec<RegistryFriendlyByteBuf, SteeredBodyRestPacket> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, SteeredBodyRestPacket::ticks,
				SteeredBodyRestPacket::new);

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<SteeredBodyRestPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, SteeredBodyRestPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(SteeredBodyRestPacket packet, IPayloadContext context) {
			ClientProxy.showSteeredBodyRests(packet.ticks);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
