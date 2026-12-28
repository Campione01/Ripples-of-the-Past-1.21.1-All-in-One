package rotp.core.subsystems.entity_puppetcontrol.player;

import rotp.core.PacketsRegister;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * One tick of the one inside another player's body: where they look, which keys are held, and what is in their crosshair.
 *
 * @param flags   {@link SteeringKeys#toFlags} and the buttons
 * @param aimedId the network id of who or what they see in the crosshair, {@link #NOBODY} for none; the server checks it
 */
public record SteeredPlayerKeysPacket(float yRot, float xRot, short flags, int aimedId) implements CustomPacketPayload {
	public static final int NOBODY = -1;
	private static final int LEFT_PRESSED = 1 << SteeringKeys.FLAG_BITS;
	private static final int LEFT_HELD = LEFT_PRESSED << 1;
	private static final int RIGHT_PRESSED = LEFT_PRESSED << 2;
	private static final int RIGHT_HELD = LEFT_PRESSED << 3;

	private static CustomPacketPayload.Type<SteeredPlayerKeysPacket> type;

	/** @param pressed whether the button went down since the last of these packets, even if it is up again */
	public record Button(boolean pressed, boolean held) {
		public static final Button UP = new Button(false, false);
	}

	public SteeredPlayerKeysPacket(float yRot, float xRot, SteeringKeys keys, Button left, Button right, int aimedId) {
		this(yRot, xRot, (short) (keys.toFlags() | (left.pressed ? LEFT_PRESSED : 0) | (left.held ? LEFT_HELD : 0)
				| (right.pressed ? RIGHT_PRESSED : 0) | (right.held ? RIGHT_HELD : 0)), aimedId);
	}

	SteeringKeys keys() {
		return SteeringKeys.ofFlags(flags);
	}

	boolean pressesAnything() {
		return flags != 0;
	}

	boolean pressesLeft() {
		return (flags & LEFT_PRESSED) != 0;
	}

	boolean holdsLeft() {
		return (flags & LEFT_HELD) != 0;
	}

	boolean pressesRight() {
		return (flags & RIGHT_PRESSED) != 0;
	}

	boolean holdsRight() {
		return (flags & RIGHT_HELD) != 0;
	}

	public static class Handler implements PacketsRegister.PacketOGHandler<SteeredPlayerKeysPacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<SteeredPlayerKeysPacket> type() {
			return type;
		}

		@Override
		public void encode(SteeredPlayerKeysPacket packet, RegistryFriendlyByteBuf buf) {
			buf.writeFloat(packet.yRot);
			buf.writeFloat(packet.xRot);
			buf.writeShort(packet.flags);
			buf.writeInt(packet.aimedId);
		}

		@Override
		public SteeredPlayerKeysPacket decode(RegistryFriendlyByteBuf buf) {
			return new SteeredPlayerKeysPacket(buf.readFloat(), buf.readFloat(), buf.readShort(), buf.readInt());
		}

		@Override
		public void handle(SteeredPlayerKeysPacket packet, IPayloadContext context) {
			ServerPlayer player = (ServerPlayer) context.player();
			if (!Float.isFinite(packet.yRot) || !Float.isFinite(packet.xRot)) {
				player.connection.disconnect(Component.translatable("multiplayer.disconnect.invalid_player_movement"));
				return;
			}
			Entity body = EntityComponentController.getControlTarget(player);
			SteeredPlayer steered = body != null ? SteeredPlayer.of(body) : null;
			// the last of them may still be under way when the reins are gone
			if (steered != null && steered.guide() == player) {
				steered.hear(packet);
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
