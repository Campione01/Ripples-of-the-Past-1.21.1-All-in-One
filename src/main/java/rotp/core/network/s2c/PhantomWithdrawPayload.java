package rotp.core.network.s2c;

import java.util.UUID;

import rotp.core.PacketsRegister;
import rotp.core.client.phantom.PhantomMomentsClient;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Takes back what a player was sent as phantom moments: the one moment of this id, or every moment of this source.
 * A moment that will not come after all must not go on playing on his client.
 */
public record PhantomWithdrawPayload(UUID id, boolean bySource) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<PhantomWithdrawPayload> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<PhantomWithdrawPayload> {
		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<PhantomWithdrawPayload> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, PhantomWithdrawPayload> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(PhantomWithdrawPayload payload, IPayloadContext context) {
			PhantomMomentsClient.withdraw(payload.id(), payload.bySource());
		}
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, PhantomWithdrawPayload> STREAM_CODEC =
			StreamCodec.ofMember(PhantomWithdrawPayload::encode, PhantomWithdrawPayload::decode);

	private void encode(RegistryFriendlyByteBuf buffer) {
		UUIDUtil.STREAM_CODEC.encode(buffer, id);
		buffer.writeBoolean(bySource);
	}

	private static PhantomWithdrawPayload decode(RegistryFriendlyByteBuf buffer) {
		return new PhantomWithdrawPayload(UUIDUtil.STREAM_CODEC.decode(buffer), buffer.readBoolean());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
