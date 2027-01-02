package rotp.core.network.s2c;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientProxy;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.HeldPowers;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * All that an entity holds beside its Stand, the whole each time; the data of each type follows in packets of its own.
 * {@code choicesHeard}: how many choices of the user's client the server had heard when it wrote this, by which that client
 * tells an outdated one.
 */
public record TrPowerTypePacket(int entityId, HeldPowers held, int choicesHeard) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<TrPowerTypePacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<TrPowerTypePacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<TrPowerTypePacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, TrPowerTypePacket> reader() {
			return STREAM_CODEC;
		}


		public static final StreamCodec<RegistryFriendlyByteBuf, TrPowerTypePacket> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.INT, TrPowerTypePacket::entityId,
				HeldPowers.STREAM_CODEC, TrPowerTypePacket::held,
				ByteBufCodecs.VAR_INT, TrPowerTypePacket::choicesHeard,
				TrPowerTypePacket::new);

		@Override
		public void handle(TrPowerTypePacket payload, IPayloadContext context) {
			Entity entity = ClientProxy.getEntityById(payload.entityId);
			if (entity instanceof LivingEntity living) {
				PlayerPower power = PowerClass.PLAYER_POWER.attachGet(living);
				PlayerPowerType<?> chosen = power.getPowerType();
				int heldBefore = power.heldTypes().size();
				power.heldNamedByServer(payload.held(), payload.choicesHeard(), ClientProxy.hasPlayerPowerBarOpen(living));
				// the open bar is the chosen one's; a power that became another keeps it open for that
				if (!power.hasPower() || !power.holds(chosen) && power.heldTypes().size() < heldBefore) {
					ClientProxy.onPlayerPowerLost(living);
				}
			}
		}

	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}

}
