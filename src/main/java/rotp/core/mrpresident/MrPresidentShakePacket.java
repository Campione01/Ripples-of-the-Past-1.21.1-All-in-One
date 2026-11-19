package rotp.core.mrpresident;

import rotp.core.PacketsRegister;
import rotp.core.mrpresident.client.MrPresidentClientEffects;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Shakes the camera of a player in a room its owner shook (the rotp_mrpresident add-on's ShakePacket). */
public class MrPresidentShakePacket implements CustomPacketPayload {
	private static final int MAX_TICKS = 20 * 60;
	private static CustomPacketPayload.Type<MrPresidentShakePacket> type;

	private final int ticks;
	private final float intensity;

	public MrPresidentShakePacket(int ticks, float intensity) {
		this.ticks = ticks;
		this.intensity = intensity;
	}

	public MrPresidentShakePacket(RegistryFriendlyByteBuf buf) {
		this.ticks = Math.min(Math.max(buf.readVarInt(), 0), MAX_TICKS);
		float read = buf.readFloat();
		this.intensity = Float.isFinite(read) ? Math.min(Math.max(read, 0.0F), 30.0F) : 0.0F;
	}

	public void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(ticks);
		buf.writeFloat(intensity);
	}

	public static class Handler implements PacketsRegister.PacketCodecHandler<MrPresidentShakePacket> {
		public static final StreamCodec<RegistryFriendlyByteBuf, MrPresidentShakePacket> STREAM_CODEC = StreamCodec.ofMember(
				MrPresidentShakePacket::write, MrPresidentShakePacket::new);

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<MrPresidentShakePacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, MrPresidentShakePacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(MrPresidentShakePacket payload, IPayloadContext context) {
			MrPresidentClientEffects.startShake(payload.ticks, payload.intensity);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
