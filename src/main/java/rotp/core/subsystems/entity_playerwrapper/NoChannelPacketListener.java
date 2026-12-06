package rotp.core.subsystems.entity_playerwrapper;

import javax.annotation.Nullable;

import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/**
 * The listener of a {@link ServerPlayerLivingWrapper}: a server player's listener over a connection that never had a
 * channel, so that no channel is open for any payload and nothing is sent.
 *
 * NeoForge's own fake player handler drops the sends but leaves the three {@code hasChannel} defaults to read the
 * channel of the connection, which is null; a player tick handler of any mod that asked the ticked wrapper whether a
 * payload may be sent threw a NullPointerException.
 */
public final class NoChannelPacketListener extends ServerGamePacketListenerImpl {
	private static final Connection NO_CHANNEL = new NoChannelConnection();

	public NoChannelPacketListener(MinecraftServer server, ServerPlayer player) {
		super(server, NO_CHANNEL, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
	}

	@Override
	public void send(Packet<?> packet) {}

	// A send over a connection without a channel is queued for a channel that never comes.
	@Override
	public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}

	@Override
	public void disconnect(Component reason) {}

	@Override
	public void disconnect(DisconnectionDetails details) {}

	@Override
	public boolean hasChannel(ResourceLocation payloadId) {
		return false;
	}

	@Override
	public boolean hasChannel(CustomPacketPayload.Type<?> type) {
		return false;
	}

	@Override
	public boolean hasChannel(CustomPacketPayload payload) {
		return false;
	}

	private static final class NoChannelConnection extends Connection {
		NoChannelConnection() {
			super(PacketFlow.SERVERBOUND);
		}

		// The listener of a play connection is not a handshake listener; the real connection refuses it.
		@Override
		public void setListenerForServerboundHandshake(PacketListener listener) {}
	}
}
