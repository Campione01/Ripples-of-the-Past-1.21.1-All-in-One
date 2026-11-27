package rotp.core.network.s2c;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.PacketsRegister;
import rotp.core.init.ModDataAttachmentTypes;

/** Server-verified permission for the local spectator's zeroing UI and ability preview. */
public record TrZeroingSpectatorAccessPacket(boolean allowed, ResourceKey<Level> dimension) implements CustomPacketPayload {
	private static Type<TrZeroingSpectatorAccessPacket> type;

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}

	public static class Handler implements PacketsRegister.PacketCodecHandler<TrZeroingSpectatorAccessPacket> {
		public static final StreamCodec<RegistryFriendlyByteBuf, TrZeroingSpectatorAccessPacket> STREAM_CODEC = StreamCodec.of(
				(buf, value) -> {
					buf.writeBoolean(value.allowed());
					ResourceKey.streamCodec(Registries.DIMENSION).encode(buf, value.dimension());
				},
				buf -> new TrZeroingSpectatorAccessPacket(buf.readBoolean(),
						ResourceKey.streamCodec(Registries.DIMENSION).decode(buf)));

		public Handler(ResourceLocation packetId) {
			type = new Type<>(packetId);
		}

		@Override
		public Type<TrZeroingSpectatorAccessPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, TrZeroingSpectatorAccessPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(TrZeroingSpectatorAccessPacket payload, IPayloadContext context) {
			var player = context.player();
			if (player.level().isClientSide() && player.level().dimension().equals(payload.dimension())) {
				player.setData(ModDataAttachmentTypes.ZEROING_SPECTATOR_ACCESS.get(), payload.allowed());
			}
		}
	}
}
