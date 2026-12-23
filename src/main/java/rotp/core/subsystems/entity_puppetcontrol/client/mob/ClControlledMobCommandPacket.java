package rotp.core.subsystems.entity_puppetcontrol.client.mob;

import rotp.core.PacketsRegister;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobCommand;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;
import rotp.core.subsystems.entity_useitem.HitResultSync;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** @param potionSlot for {@link MobCommand#PICK_POTION} */
public record ClControlledMobCommandPacket(MobCommand command, int potionSlot, HitResultSync target) implements CustomPacketPayload {

	public ClControlledMobCommandPacket(MobCommand command) { this(command, 0, new HitResultSync(null)); }
	public ClControlledMobCommandPacket(MobCommand command, int potionSlot) { this(command, potionSlot, new HitResultSync(null)); }
	public ClControlledMobCommandPacket(MobCommand command, HitResult target) { this(command, 0, new HitResultSync(target)); }
	
	private static CustomPacketPayload.Type<ClControlledMobCommandPacket> type;

	public static class Handler implements PacketsRegister.PacketOGHandler<ClControlledMobCommandPacket> {

		public Handler(ResourceLocation packetId) { 
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ClControlledMobCommandPacket> type() {
			return type;
		}
		
		@Override
		public void encode(ClControlledMobCommandPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeEnum(packet.command);
			buf.writeVarInt(packet.potionSlot);
			HitResultSync.STREAM_CODEC.encode(buf, packet.target);
		}
		
		@Override
		public ClControlledMobCommandPacket decode(RegistryFriendlyByteBuf buf) {
			MobCommand command = buf.readEnum(MobCommand.class);
			int potionSlot = buf.readVarInt();
			HitResultSync target = HitResultSync.STREAM_CODEC.decode(buf);
			return new ClControlledMobCommandPacket(command, potionSlot, target);
		}

		@Override
		public void handle(ClControlledMobCommandPacket packet, IPayloadContext context) {
			ServerPlayer player = (ServerPlayer) context.player();
			Entity body = EntityComponentController.getControlTarget(player);
			SteeredMob steered = body != null ? SteeredMob.of(body) : null;
			if (steered == null || steered.guide() != player || steered.buttons() == null) {
				return;
			}
			HitResult target = packet.target().resolveEntity(player.level());
			if (hasRequiredTarget(packet.command, target)) {
				steered.buttons().command(packet.command, packet.potionSlot, target);
			}
		}

		static boolean hasRequiredTarget(MobCommand command, HitResult target) {
			return command != MobCommand.PRESS_LEFT || target != null;
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}

}
