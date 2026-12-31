package rotp.core.network.s2c;

import rotp.core.PacketsRegister;
import rotp.core.mechanics.standarrow.client.ClientArrowStandCount;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** How many Stands an Arrow could give the player who asked ({@code ClNoParamsPacket.PacketType.ASK_ARROW_STAND_COUNT}). */
public record ArrowStandCountPacket(int count) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<ArrowStandCountPacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<ArrowStandCountPacket> {
		public static final StreamCodec<ByteBuf, ArrowStandCountPacket> STREAM_CODEC =
				ByteBufCodecs.VAR_INT.map(ArrowStandCountPacket::new, ArrowStandCountPacket::count);

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ArrowStandCountPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, ArrowStandCountPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(ArrowStandCountPacket payload, IPayloadContext context) {
			ClientArrowStandCount.onAnswer(payload.count());
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
