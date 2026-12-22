package rotp.core.subsystems.entity_puppetcontrol.client.mob;

import rotp.core.PacketsRegister;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobSteering.Keys;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * One tick of a steered creature on the client of the one who steers it: where it stands now, where it looks and which keys
 * are held.
 *
 * @param bodyId the body the position is of: the creature, or the mount it guides
 */
public record ClMobControlMovementPacket(int bodyId, double x, double y, double z, float xRot, float yRot, byte flags)
		implements CustomPacketPayload {
	private static final int ON_GROUND = 1;
	private static final int FORWARD = 1 << 1;
	private static final int BACK = 1 << 2;
	private static final int LEFT = 1 << 3;
	private static final int RIGHT = 1 << 4;
	private static final int JUMP = 1 << 5;
	private static final int SNEAK = 1 << 6;
	private static final int SPRINT = 1 << 7;

	private static CustomPacketPayload.Type<ClMobControlMovementPacket> type;

	public ClMobControlMovementPacket(int bodyId, Vec3 position, float xRot, float yRot, boolean onGround, Keys keys) {
		this(bodyId, position.x, position.y, position.z, xRot, yRot, pack(onGround, keys));
	}

	private static byte pack(boolean onGround, Keys keys) {
		int flags = onGround ? ON_GROUND : 0;
		if (keys.forward() > 0.0F) flags |= FORWARD;
		if (keys.forward() < 0.0F) flags |= BACK;
		if (keys.left() > 0.0F) flags |= LEFT;
		if (keys.left() < 0.0F) flags |= RIGHT;
		if (keys.jump()) flags |= JUMP;
		if (keys.sneak()) flags |= SNEAK;
		if (keys.sprint()) flags |= SPRINT;
		return (byte) flags;
	}

	private boolean has(int flag) {
		return (flags & flag) != 0;
	}

	public boolean onGround() {
		return has(ON_GROUND);
	}

	public Keys keys() {
		return new Keys((has(FORWARD) ? 1.0F : 0.0F) - (has(BACK) ? 1.0F : 0.0F),
				(has(LEFT) ? 1.0F : 0.0F) - (has(RIGHT) ? 1.0F : 0.0F), has(JUMP), has(SNEAK), has(SPRINT));
	}

	public Vec3 position() {
		return new Vec3(x, y, z);
	}

	public static class Handler implements PacketsRegister.PacketOGHandler<ClMobControlMovementPacket> {

		public Handler(ResourceLocation packetId) { 
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ClMobControlMovementPacket> type() {
			return type;
		}
		
		@Override
		public void encode(ClMobControlMovementPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeInt(packet.bodyId);
			buf.writeDouble(packet.x);
			buf.writeDouble(packet.y);
			buf.writeDouble(packet.z);
			buf.writeFloat(packet.xRot);
			buf.writeFloat(packet.yRot);
			buf.writeByte(packet.flags);
		}
		
		@Override
		public ClMobControlMovementPacket decode(RegistryFriendlyByteBuf buf) {
			int bodyId = buf.readInt();
			double x = buf.readDouble();
			double y = buf.readDouble();
			double z = buf.readDouble();
			float xRot = buf.readFloat();
			float yRot = buf.readFloat();
			byte flags = buf.readByte();
			return new ClMobControlMovementPacket(bodyId, x, y, z, xRot, yRot, flags);
		}

		@Override
		public void handle(ClMobControlMovementPacket packet, IPayloadContext context) {
			ServerPlayer player = (ServerPlayer) context.player();
			if (isInvalid(packet)) {
				player.connection.disconnect(Component.translatable("multiplayer.disconnect.invalid_vehicle_movement"));
				return;
			}
			
			Entity target = EntityComponentController.getControlTarget(player);
			SteeredMob steered = target != null ? SteeredMob.of(target) : null;
			if (steered != null && steered.guide() == player) {
				steered.judge().judge(player, packet);
			}
		}

		static boolean isInvalid(ClMobControlMovementPacket msg) {
			return !Double.isFinite(msg.x) || !Double.isFinite(msg.y) || !Double.isFinite(msg.z)
					|| Math.abs(msg.x) > 3.0E7 || Math.abs(msg.y) > 2.0E7 || Math.abs(msg.z) > 3.0E7
					|| !Float.isFinite(msg.xRot) || !Float.isFinite(msg.yRot);
		}

	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}

}
