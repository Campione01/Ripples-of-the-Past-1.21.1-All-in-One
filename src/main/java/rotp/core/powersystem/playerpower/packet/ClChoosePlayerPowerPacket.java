package rotp.core.powersystem.playerpower.packet;

import rotp.core.PacketsRegister;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The player has made another held power the main one ({@link PlayerPower#choosePower}); {@code before} was it until then. */
public record ClChoosePlayerPowerPacket(ResourceLocation before, ResourceLocation chosen) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<ClChoosePlayerPowerPacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<ClChoosePlayerPowerPacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ClChoosePlayerPowerPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, ClChoosePlayerPowerPacket> reader() {
			return STREAM_CODEC;
		}

		public static final StreamCodec<RegistryFriendlyByteBuf, ClChoosePlayerPowerPacket> STREAM_CODEC = StreamCodec.composite(
				ResourceLocation.STREAM_CODEC, ClChoosePlayerPowerPacket::before,
				ResourceLocation.STREAM_CODEC, ClChoosePlayerPowerPacket::chosen,
				ClChoosePlayerPowerPacket::new);

		@Override
		public void handle(ClChoosePlayerPowerPacket payload, IPayloadContext context) {
			PlayerPower power = PlayerPower.get(context.player());
			if (power != null) {
				power.chosenByClient(payload.before(), payload.chosen());
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
