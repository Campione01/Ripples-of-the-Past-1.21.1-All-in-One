package rotp.core.network.s2c;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import rotp.core.PacketsRegister;
import rotp.core.client.timeflow.ClientVehicleTimeFlow;

/**
 * The pose of a boat or minecart after a server tick in which a time-flow field moved it, for the clients tracking it.
 * The tracker's own packets come every third tick, which leaves a vehicle at several steps a tick far behind and off
 * its rails in a curve. {@code relocated}: something else moved it since the last pose, so a client places it there.
 */
public record TrTimeFlowVehiclePosePacket(int entityId, double x, double y, double z, float yRot, float xRot,
		boolean relocated) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<TrTimeFlowVehiclePosePacket> type;

	public boolean isValid() {
		return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) && Float.isFinite(yRot) && Float.isFinite(xRot);
	}

	public static class Handler implements PacketsRegister.PacketCodecHandler<TrTimeFlowVehiclePosePacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<TrTimeFlowVehiclePosePacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, TrTimeFlowVehiclePosePacket> reader() {
			return STREAM_CODEC;
		}

		public static final StreamCodec<RegistryFriendlyByteBuf, TrTimeFlowVehiclePosePacket> STREAM_CODEC = StreamCodec.of(
				(buf, packet) -> {
					buf.writeVarInt(packet.entityId);
					buf.writeDouble(packet.x);
					buf.writeDouble(packet.y);
					buf.writeDouble(packet.z);
					buf.writeFloat(packet.yRot);
					buf.writeFloat(packet.xRot);
					buf.writeBoolean(packet.relocated);
				},
				buf -> new TrTimeFlowVehiclePosePacket(buf.readVarInt(), buf.readDouble(), buf.readDouble(),
						buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readBoolean()));

		@Override
		public void handle(TrTimeFlowVehiclePosePacket payload, IPayloadContext context) {
			ClientVehicleTimeFlow.onPose(payload);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
