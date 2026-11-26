package rotp.core.network.s2c;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientProxy;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The receiving player's oxygen reserve from his Stand (StandOxygenTank): max 0 when he has none now. */
public record StandOxygenTankPacket(int air, int max, int color) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<StandOxygenTankPacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<StandOxygenTankPacket> {
		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<StandOxygenTankPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, StandOxygenTankPacket> reader() {
			return STREAM_CODEC;
		}

		public static final StreamCodec<RegistryFriendlyByteBuf, StandOxygenTankPacket> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, StandOxygenTankPacket::air,
				ByteBufCodecs.VAR_INT, StandOxygenTankPacket::max,
				ByteBufCodecs.INT, StandOxygenTankPacket::color,
				StandOxygenTankPacket::new);

		@Override
		public void handle(StandOxygenTankPacket payload, IPayloadContext context) {
			Player player = ClientProxy.getClientPlayer();
			StandPower power = player != null ? StandPower.get(player) : null;
			if (power != null) {
				power.getStandOxygenTank().applySynced(payload.air, payload.max, payload.color);
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
