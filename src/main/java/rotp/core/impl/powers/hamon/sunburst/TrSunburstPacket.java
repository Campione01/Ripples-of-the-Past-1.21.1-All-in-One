package rotp.core.impl.powers.hamon.sunburst;

import rotp.core.PacketsRegister;
import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.client.ClientProxy;
import rotp.core.impl.powers.hamon.sunburst.SunburstState.Course;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstVisual;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** How far a body is burnt open by its own Hamon, and what that does until the next packet (SunburstState). */
public record TrSunburstPacket(int entityId, Course course, float openness, float openingPerTick, int lockedTicks,
		int flashTicks, float flashStrength, Limb flashLimb) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<TrSunburstPacket> packetType;

	public static class Handler implements PacketsRegister.PacketOGHandler<TrSunburstPacket> {
		public Handler(ResourceLocation packetId) {
			packetType = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<TrSunburstPacket> type() {
			return packetType;
		}

		@Override
		public void encode(TrSunburstPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeInt(packet.entityId);
			buf.writeEnum(packet.course);
			buf.writeFloat(packet.openness);
			buf.writeFloat(packet.openingPerTick);
			buf.writeVarInt(packet.lockedTicks);
			buf.writeVarInt(packet.flashTicks);
			buf.writeFloat(packet.flashStrength);
			buf.writeEnum(packet.flashLimb);
		}

		@Override
		public TrSunburstPacket decode(RegistryFriendlyByteBuf buf) {
			return new TrSunburstPacket(buf.readInt(), buf.readEnum(Course.class), buf.readFloat(), buf.readFloat(),
					buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readEnum(Limb.class));
		}

		@Override
		public void handle(TrSunburstPacket payload, IPayloadContext context) {
			if (ClientProxy.getEntityById(payload.entityId) instanceof LivingEntity entity) {
				SunburstState.get(entity).read(payload);
				SunburstVisual.wake(entity);
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return packetType;
	}
}
