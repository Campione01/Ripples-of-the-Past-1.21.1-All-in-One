package rotp.core.network.s2c;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import rotp.core.PacketsRegister;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.client.timeflow.ClientVehicleTimeFlow;
import rotp.core.subsystems.time.TimeFlowPlayback;

/**
 * Tells the clients tracking a boat or minecart that a time-flow field moves it at this rate, or with
 * {@link EntityTimeRates#NO_RATE} that it no longer does. While a field moves it the server computes its motion,
 * a driven boat's too, and streams its poses ({@link TrTimeFlowVehiclePosePacket}). When a field lets a boat go, the
 * packet carries what its driver's client takes up the boat's own motion from.
 */
public record TrTimeFlowVehiclePacket(int entityId, float rate, @Nullable TimeFlowPlayback.Handoff handoff)
		implements CustomPacketPayload {
	private static CustomPacketPayload.Type<TrTimeFlowVehiclePacket> type;

	public static TrTimeFlowVehiclePacket moved(int entityId, float rate) {
		return new TrTimeFlowVehiclePacket(entityId, rate, null);
	}

	public static TrTimeFlowVehiclePacket released(int entityId, @Nullable TimeFlowPlayback.Handoff handoff) {
		return new TrTimeFlowVehiclePacket(entityId, EntityTimeRates.NO_RATE, handoff);
	}

	public boolean isMoved() {
		return TimeFlowPlayback.isFieldRate(rate);
	}

	public static class Handler implements PacketsRegister.PacketOGHandler<TrTimeFlowVehiclePacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<TrTimeFlowVehiclePacket> type() {
			return type;
		}

		@Override
		public void encode(TrTimeFlowVehiclePacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(packet.entityId);
			buf.writeFloat(packet.rate);
			TimeFlowPlayback.Handoff handoff = packet.handoff;
			buf.writeBoolean(handoff != null);
			if (handoff != null) {
				buf.writeDouble(handoff.x());
				buf.writeDouble(handoff.y());
				buf.writeDouble(handoff.z());
				buf.writeFloat(handoff.yRot());
				buf.writeDouble(handoff.vx());
				buf.writeDouble(handoff.vy());
				buf.writeDouble(handoff.vz());
				buf.writeFloat(handoff.turnVelocity());
			}
		}

		@Override
		public TrTimeFlowVehiclePacket decode(RegistryFriendlyByteBuf buf) {
			int entityId = buf.readVarInt();
			float rate = buf.readFloat();
			TimeFlowPlayback.Handoff handoff = buf.readBoolean()
					? new TimeFlowPlayback.Handoff(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
							buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat())
					: null;
			return new TrTimeFlowVehiclePacket(entityId, rate, handoff);
		}

		@Override
		public void handle(TrTimeFlowVehiclePacket payload, IPayloadContext context) {
			ClientVehicleTimeFlow.onVehicle(payload);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
