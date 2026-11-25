package rotp.core.network.s2c;

import java.util.Optional;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientProxy;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.slots.ClientStandSlots;
import rotp.core.powersystem.standpower.slots.StandSlotHolder;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * An extra Stand slot of a host (StandSlots), to the players tracking it: its Stand, its summoned Stand entity (0 for
 * none) and its Resolve level. Sent when the slot changes and when a player starts tracking the host.
 */
public record TrStandSlotPacket(int hostId, int slot, Optional<StandInstance.NetworkData> standInstance, int standEntityId,
		int resolveLevel) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<TrStandSlotPacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<TrStandSlotPacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<TrStandSlotPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, TrStandSlotPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(TrStandSlotPacket payload, IPayloadContext context) {
			Entity host = ClientProxy.getEntityById(payload.hostId);
			if (host instanceof LivingEntity living) {
				ClientStandSlots.apply(living, payload.slot, payload.standInstance.map(StandInstance.NetworkData::get),
						payload.standEntityId, payload.resolveLevel);
			}
		}
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, TrStandSlotPacket> STREAM_CODEC = StreamCodec.of(
			(buf, packet) -> {
				buf.writeInt(packet.hostId);
				buf.writeVarInt(packet.slot);
				StandInstance.NetworkData.NETWORK_CODEC.apply(ByteBufCodecs::optional).encode(buf, packet.standInstance);
				buf.writeInt(packet.standEntityId);
				buf.writeVarInt(packet.resolveLevel);
			},
			buf -> new TrStandSlotPacket(
					buf.readInt(),
					requireSlot(buf.readVarInt()),
					StandInstance.NetworkData.NETWORK_CODEC.apply(ByteBufCodecs::optional).decode(buf),
					buf.readInt(),
					buf.readVarInt()));

	private static int requireSlot(int slot) {
		if (slot < 1 || slot > StandSlotHolder.MAX_EXTRA_SLOTS) {
			throw new DecoderException("Invalid Stand slot " + slot);
		}
		return slot;
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
