package rotp.core.api.history.event;

import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistorySession;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

/**
 * Posted on the game bus, on the server thread, when a history session has ended for any reason, the add-on's own
 * close included. The session holds nothing any more. The add-on that opened it decides what its ability does now:
 * the core closes a session at its owner's logout, at the memory cap and at a barrier without asking.
 */
public class HistorySessionClosedEvent extends Event {
	private final MinecraftServer server;
	private final HistorySession session;
	private final HistoryCloseReason reason;

	public HistorySessionClosedEvent(MinecraftServer server, HistorySession session, HistoryCloseReason reason) {
		this.server = server;
		this.session = session;
		this.reason = reason;
	}

	public MinecraftServer getServer() {
		return server;
	}

	public HistorySession getSession() {
		return session;
	}

	public HistoryCloseReason getReason() {
		return reason;
	}
}
