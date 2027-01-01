package rotp.core.api.entity;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * The host of a single player world plays it under another name or account than it was saved with. They get the body, the
 * items and the powers it was saved with, but a UUID of their own. For whatever is kept in the data of the world by the
 * UUID of a player and is to go on with them. Posted on the server game bus as they log in, before every other listener of
 * {@link net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent} that is not of the highest priority.
 * By then the registry of the players' Stands knows them under the new UUID.
 */
public final class HostIdChangedEvent extends Event {
	private final ServerPlayer host;
	private final UUID formerId;

	public HostIdChangedEvent(ServerPlayer host, UUID formerId) {
		this.host = Objects.requireNonNull(host, "host");
		this.formerId = Objects.requireNonNull(formerId, "formerId");
	}

	/** The host as they are now. Never null. */
	public ServerPlayer getHost() {
		return host;
	}

	/** The UUID the world was saved with. Nobody in the world has it any more. Never null, never that of {@link #getHost}. */
	public UUID getFormerId() {
		return formerId;
	}
}
