package rotp.core.powersystem.standpower.packet;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientProxy;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TrStandAbilityCooldownPacket(int entityId, boolean resetAll, String abilityName, int cooldown,
		int totalCooldown, int serverTailTicks) implements CustomPacketPayload {
	private static final int MAX_ABILITY_NAME_LENGTH = 256;
	private static CustomPacketPayload.Type<TrStandAbilityCooldownPacket> type;
	private static CustomPacketPayload.Type<TrStandAbilityCooldownPacket> serverTailType;

	public TrStandAbilityCooldownPacket {
		abilityName = NetworkPayloadValidation.requireUtfLength(
				abilityName, MAX_ABILITY_NAME_LENGTH, "Stand ability name");
		serverTailTicks = resetAll ? 0 : Math.max(0, Math.min(serverTailTicks, cooldown));
	}

	public TrStandAbilityCooldownPacket(int entityId, boolean resetAll, String abilityName, int cooldown, int totalCooldown) {
		this(entityId, resetAll, abilityName, cooldown, totalCooldown, 0);
	}

	public TrStandAbilityCooldownPacket(int entityId, String abilityName, int cooldown, int totalCooldown) {
		this(entityId, false, abilityName, cooldown, totalCooldown);
	}

	public TrStandAbilityCooldownPacket(int entityId, String abilityName, int cooldown, int totalCooldown, int serverTailTicks) {
		this(entityId, false, abilityName, cooldown, totalCooldown, serverTailTicks);
	}

	public static TrStandAbilityCooldownPacket resetAll(int entityId) {
		return new TrStandAbilityCooldownPacket(entityId, true, "", 0, 0);
	}

	public static boolean supportsServerTail(ServerPlayer player) {
		return serverTailType != null && player.connection != null && player.connection.getConnection().isConnected()
				&& player.connection.hasChannel(serverTailType);
	}

	public static class Handler implements PacketsRegister.PacketOGHandler<TrStandAbilityCooldownPacket> {
		private final boolean carriesServerTail;
		private final Type<TrStandAbilityCooldownPacket> payloadType;

		public Handler(ResourceLocation packetId) {
			this(packetId, false);
		}

		public Handler(ResourceLocation packetId, boolean carriesServerTail) {
			this.carriesServerTail = carriesServerTail;
			this.payloadType = new CustomPacketPayload.Type<>(packetId);
			if (carriesServerTail) {
				serverTailType = payloadType;
			}
			else {
				type = payloadType;
			}
		}

		@Override
		public Type<TrStandAbilityCooldownPacket> type() {
			return payloadType;
		}

		@Override
		public void encode(TrStandAbilityCooldownPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(packet.resetAll);
			buf.writeInt(packet.entityId);
			if (!packet.resetAll) {
				buf.writeUtf(packet.abilityName, MAX_ABILITY_NAME_LENGTH);
				buf.writeVarInt(packet.cooldown);
				buf.writeVarInt(packet.totalCooldown);
				if (carriesServerTail) {
					buf.writeVarInt(packet.serverTailTicks);
				}
			}
		}

		@Override
		public TrStandAbilityCooldownPacket decode(RegistryFriendlyByteBuf buf) {
			boolean resetAll = buf.readBoolean();
			int entityId = buf.readInt();
			if (resetAll) {
				return TrStandAbilityCooldownPacket.resetAll(entityId);
			}
			return new TrStandAbilityCooldownPacket(
					entityId, buf.readUtf(MAX_ABILITY_NAME_LENGTH),
					buf.readVarInt(), buf.readVarInt(), carriesServerTail ? buf.readVarInt() : 0);
		}

		@Override
		public void handle(TrStandAbilityCooldownPacket payload, IPayloadContext context) {
			Entity entity = ClientProxy.getEntityById(payload.entityId);
			if (entity instanceof LivingEntity living) {
				StandPower standPower = StandPower.get(living);
				if (standPower != null) {
					if (payload.resetAll) {
						standPower.resetAbilityCooldowns();
					}
					else {
						standPower.restoreAbilityCooldown(payload.abilityName, payload.cooldown, payload.totalCooldown,
								payload.serverTailTicks);
					}
				}
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return serverTailTicks > 0 ? serverTailType : type;
	}
}
