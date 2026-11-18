package rotp.core.client.phantom;

/**
 * The core's flags of the client for its phantom moments (King Crimson's Epitaph keeps flags of its own). While active
 * is set, the code that runs handles the phantoms of one moment: the packets of one of its ticks, a tick of its phantoms,
 * or their drawing. The entities those packets make are kept apart from the world, and a lookup by id answers with a
 * phantom of that moment before the body of the world that has the same id. Client thread only; every core hook of the
 * client reads active first and does nothing while it is false.
 */
public final class PhantomContext {
	public static boolean active;
	/** Packets of a moment are being handled: what they name is a phantom or nothing, never an entity of the world. */
	public static boolean applying;

	private PhantomContext() {}
}
