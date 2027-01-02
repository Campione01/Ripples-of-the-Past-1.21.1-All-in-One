package rotp.core.impl.powers.hamon;

import javax.annotation.Nullable;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientProxy;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** @param spark the charge's own spark, null for the ordinary one */
public record TrHamonEntityChargePacket(int entityId, ChargeType chargeType, boolean hasCharge, int tickCount, int maxTicks,
		@Nullable SimpleParticleType spark) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<TrHamonEntityChargePacket> packetType;

	public static TrHamonEntityChargePacket entityCharge(int entityId, boolean hasCharge, @Nullable SimpleParticleType spark) {
		return new TrHamonEntityChargePacket(entityId, ChargeType.ENTITY, hasCharge, -1, -1, spark);
	}

	public static TrHamonEntityChargePacket projectileCharge(int entityId, boolean hasCharge, int tickCount, int maxTicks,
			@Nullable SimpleParticleType spark) {
		return new TrHamonEntityChargePacket(entityId, ChargeType.PROJECTILE, hasCharge, tickCount, maxTicks, spark);
	}

	public static class Handler implements PacketsRegister.PacketOGHandler<TrHamonEntityChargePacket> {
		public Handler(ResourceLocation packetId) {
			packetType = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<TrHamonEntityChargePacket> type() {
			return packetType;
		}

		@Override
		public void encode(TrHamonEntityChargePacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeEnum(packet.chargeType);
			buf.writeInt(packet.entityId);
			buf.writeBoolean(packet.hasCharge);
			if (packet.chargeType == ChargeType.PROJECTILE && packet.hasCharge) {
				buf.writeVarInt(packet.tickCount);
				buf.writeVarInt(packet.maxTicks);
			}
			if (packet.hasCharge) {
				buf.writeBoolean(packet.spark != null);
				if (packet.spark != null) {
					ParticleTypes.STREAM_CODEC.encode(buf, packet.spark);
				}
			}
		}

		@Override
		public TrHamonEntityChargePacket decode(RegistryFriendlyByteBuf buf) {
			ChargeType chargeType = buf.readEnum(ChargeType.class);
			int entityId = buf.readInt();
			boolean hasCharge = buf.readBoolean();
			int ticks = -1;
			int maxTicks = -1;
			if (chargeType == ChargeType.PROJECTILE && hasCharge) {
				ticks = buf.readVarInt();
				maxTicks = buf.readVarInt();
			}
			SimpleParticleType spark = hasCharge && buf.readBoolean()
					&& ParticleTypes.STREAM_CODEC.decode(buf) instanceof SimpleParticleType type ? type : null;
			return new TrHamonEntityChargePacket(entityId, chargeType, hasCharge, ticks, maxTicks, spark);
		}

		@Override
		public void handle(TrHamonEntityChargePacket payload, IPayloadContext context) {
			Entity entity = ClientProxy.getEntityById(payload.entityId);
			if (entity != null) {
				switch (payload.chargeType) {
				case ENTITY -> EntityHamonChargeState.get(entity).setClientCharge(payload.hasCharge, payload.spark);
				case PROJECTILE -> ProjectileHamonChargeState.handleClientPacket(entity, payload);
				}
			}
		}
	}

	public enum ChargeType {
		ENTITY,
		PROJECTILE
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return packetType;
	}
}
