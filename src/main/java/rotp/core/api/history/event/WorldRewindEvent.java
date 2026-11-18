package rotp.core.api.history.event;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.WholeWorldSession;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

/**
 * Posted on the game bus, on the server thread, around a whole-world rewind. Neither can be cancelled.
 * The per-level {@link rotp.core.api.time.event.RewindAppliedEvent} of rule G1 is posted as well, before {@link Post}.
 */
public abstract class WorldRewindEvent extends Event {
	private final MinecraftServer server;
	private final WholeWorldSession session;
	private final RewindRequest request;

	protected WorldRewindEvent(MinecraftServer server, WholeWorldSession session, RewindRequest request) {
		this.server = server;
		this.session = session;
		this.request = request;
	}

	public MinecraftServer getServer() {
		return server;
	}

	public WholeWorldSession getSession() {
		return session;
	}

	public RewindRequest getRequest() {
		return request;
	}

	/** The Overworld's game time the world goes back to. */
	public long getMarkGameTime() {
		return session.markGameTime();
	}

	/** Just before the apply changes anything. A listener may read the world as it is; it must not change it. */
	public static class Pre extends WorldRewindEvent {
		public Pre(MinecraftServer server, WholeWorldSession session, RewindRequest request) {
			super(server, session, request);
		}
	}

	/**
	 * After the rewind was committed: the world is at the mark, players and entities are new objects. For state an
	 * add-on keeps in memory and has to bring in line (a ranged history clears itself, a mark set after this one ends).
	 */
	public static class Post extends WorldRewindEvent {
		private final RewindSummary summary;

		public Post(MinecraftServer server, WholeWorldSession session, RewindRequest request, RewindSummary summary) {
			super(server, session, request);
			this.summary = summary;
		}

		public RewindSummary getSummary() {
			return summary;
		}
	}
}
