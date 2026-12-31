package rotp.core.impl.powers.hamon;

import rotp.core.PacketsRegister;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The player opened or closed the Hamon bar; sent only while a Hamon form shows its aura by it. */
public record ClHamonBarPacket(boolean open) implements CustomPacketPayload {
	private static CustomPacketPayload.Type<ClHamonBarPacket> packetType;

	public static class Handler implements PacketsRegister.PacketOGHandler<ClHamonBarPacket> {
		public Handler(ResourceLocation packetId) {
			packetType = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ClHamonBarPacket> type() {
			return packetType;
		}

		@Override
		public void encode(ClHamonBarPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(packet.open);
		}

		@Override
		public ClHamonBarPacket decode(RegistryFriendlyByteBuf buf) {
			return new ClHamonBarPacket(buf.readBoolean());
		}

		@Override
		public void handle(ClHamonBarPacket payload, IPayloadContext context) {
			Player player = context.player();
			PlayerPower.getPowerData(player, ModPlayerPowers.HAMON)
					.ifPresent(hamon -> hamon.setBarOpen(player, payload.open));
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return packetType;
	}
}
