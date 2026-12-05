package rotp.core.network.s2c;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import rotp.core.PacketsRegister;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.client.timeflow.ClientEntityTimeFlow;

/**
 * Tells the clients tracking an entity the rate the server runs its whole ticks at (a time-flow field's, or an
 * EntityTimeRates provider's for its ENTITY_TICK), or with {@link EntityTimeRates#NO_RATE} that it ticks once a tick
 * again. A client takes the entity's ticks at the same rate: what it simulates itself, an item, an arrow, an orb, a
 * falling block, then stays where the server has it, and a slowed mob moves on between its steps. {@code fresh} marks
 * an entity the server has not ticked yet: its client waits for the position that is sent before its first step.
 */
public record TrTimeFlowEntityPacket(int entityId, float rate, boolean fresh) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<TrTimeFlowEntityPacket> type;

	public static TrTimeFlowEntityPacket paced(int entityId, float rate) {
		return new TrTimeFlowEntityPacket(entityId, rate, false);
	}

	public static TrTimeFlowEntityPacket paced(int entityId, float rate, boolean fresh) {
		return new TrTimeFlowEntityPacket(entityId, rate, fresh);
	}

	public static TrTimeFlowEntityPacket released(int entityId) {
		return new TrTimeFlowEntityPacket(entityId, EntityTimeRates.NO_RATE, false);
	}

	/** Whether this carries a rate to keep to, including zero for a personally stopped entity. */
	public boolean isPaced() {
		return Float.isFinite(rate) && rate >= 0.0F && rate != 1.0F;
	}

	public static class Handler implements PacketsRegister.PacketCodecHandler<TrTimeFlowEntityPacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<TrTimeFlowEntityPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, TrTimeFlowEntityPacket> reader() {
			return STREAM_CODEC;
		}

		public static final StreamCodec<RegistryFriendlyByteBuf, TrTimeFlowEntityPacket> STREAM_CODEC = StreamCodec.of(
				(buf, packet) -> {
					buf.writeVarInt(packet.entityId);
					buf.writeFloat(packet.rate);
					buf.writeBoolean(packet.fresh);
				},
				buf -> new TrTimeFlowEntityPacket(buf.readVarInt(), buf.readFloat(), buf.readBoolean()));

		@Override
		public void handle(TrTimeFlowEntityPacket payload, IPayloadContext context) {
			ClientEntityTimeFlow.onRate(payload);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
