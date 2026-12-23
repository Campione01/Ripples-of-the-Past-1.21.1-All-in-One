package rotp.core.subsystems.playersteering;

import rotp.core.PacketsRegister;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * What a player presses while somebody else has their body: sent when it changes, also for keys that do nothing meanwhile.
 *
 * @param flags the keys that are down, {@link #PRESSED_ATTACK} if attack went down since the last of these packets
 */
public record OwnKeysPacket(short flags) implements CustomPacketPayload {
	public static final int FORWARD = 1;
	public static final int BACK = 1 << 1;
	public static final int LEFT = 1 << 2;
	public static final int RIGHT = 1 << 3;
	public static final int JUMP = 1 << 4;
	public static final int SNEAK = 1 << 5;
	public static final int ATTACK = 1 << 6;
	public static final int PRESSED_ATTACK = 1 << 7;
	/** A screen is open: the player is busy elsewhere. */
	public static final int SCREEN = 1 << 8;

	private static CustomPacketPayload.Type<OwnKeysPacket> type;

	public OwnKeysPacket(int flags) {
		this((short) flags);
	}

	boolean has(int flag) {
		return (flags & flag) != 0;
	}

	float forward() {
		return (has(FORWARD) ? 1.0F : 0.0F) - (has(BACK) ? 1.0F : 0.0F);
	}

	float left() {
		return (has(LEFT) ? 1.0F : 0.0F) - (has(RIGHT) ? 1.0F : 0.0F);
	}

	public static class Handler implements PacketsRegister.PacketOGHandler<OwnKeysPacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<OwnKeysPacket> type() {
			return type;
		}

		@Override
		public void encode(OwnKeysPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeShort(packet.flags);
		}

		@Override
		public OwnKeysPacket decode(RegistryFriendlyByteBuf buf) {
			return new OwnKeysPacket(buf.readShort());
		}

		@Override
		public void handle(OwnKeysPacket packet, IPayloadContext context) {
			PlayerHold hold = HeldPlayer.holdOf((ServerPlayer) context.player());
			// the last of them may still be under way when the hold is over
			if (hold != null) {
				hold.hear(packet);
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
