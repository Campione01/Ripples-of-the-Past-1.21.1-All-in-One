package rotp.core.subsystems.entity_puppetcontrol.client.mob;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientProxy;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The steered creature struck or shot, and its guide sees at the crosshair how long it takes until it can again. */
public record SteeredMobRestPacket(int ticks) implements CustomPacketPayload {

	private static CustomPacketPayload.Type<SteeredMobRestPacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<SteeredMobRestPacket> {
		private static final StreamCodec<RegistryFriendlyByteBuf, SteeredMobRestPacket> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, SteeredMobRestPacket::ticks,
				SteeredMobRestPacket::new);

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<SteeredMobRestPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, SteeredMobRestPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(SteeredMobRestPacket packet, IPayloadContext context) {
			ClientProxy.showSteeredMobRest(packet.ticks);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
