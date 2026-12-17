package rotp.core.network.c2s;

import rotp.core.PacketsRegister;
import rotp.core.mechanics.standdisc.PlayerStandEject;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The Stand info page's Eject Stand Disc, with the Stand the player saw there; PlayerStandEject checks and does it. */
public record ClStandEjectPacket(ResourceLocation standId) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<ClStandEjectPacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<ClStandEjectPacket> {
		public static final StreamCodec<RegistryFriendlyByteBuf, ClStandEjectPacket> STREAM_CODEC = StreamCodec.composite(
				ResourceLocation.STREAM_CODEC, ClStandEjectPacket::standId,
				ClStandEjectPacket::new);

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ClStandEjectPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, ClStandEjectPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(ClStandEjectPacket payload, IPayloadContext context) {
			if (context.player() instanceof ServerPlayer player) {
				PlayerStandEject.answer(player, payload.standId);
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
