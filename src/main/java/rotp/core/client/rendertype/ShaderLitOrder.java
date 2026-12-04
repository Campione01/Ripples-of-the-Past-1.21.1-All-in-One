package rotp.core.client.rendertype;

/**
 * When a pack-lit translucent Stand body (StandShaderLitSurface) is drawn. Iris flushes its entity batches, Accelerated
 * Rendering then draws the opaque entities it accelerated, and only after both does Iris start the hand and the deferred
 * passes with IrisRenderingPipeline.beginHand: a body drawn at the flush wrote its depth first, so an accelerated entity
 * behind it was rejected and vanished from behind the translucent Stand. The body therefore waits for beginHand within the
 * level pass. It is drawn at once while that hook has not been seen (Iris without it), outside the level pass (screen
 * previews) and after the hook in the same frame.
 */
public final class ShaderLitOrder {
	/** The render thread's state; tests build their own. */
	public static final class State {
		private boolean drainSeen;
		private boolean levelOpen;
	}

	static final State RENDER = new State();

	private ShaderLitOrder() {}

	public static boolean holdsBack(State state) {
		return state.drainSeen && state.levelOpen;
	}

	/**
	 * Iris starts a level frame.
	 * @param heldBack bodies still waiting from an earlier frame
	 * @return true when they never reached the drain: the caller drops them, and bodies are drawn at once again until the
	 *         drain is seen once more
	 */
	public static boolean levelBegins(State state, int heldBack) {
		boolean stale = heldBack > 0;
		if (stale) {
			state.drainSeen = false;
		}
		state.levelOpen = true;
		return stale;
	}

	/** Iris is about to sample the depth before the hand: Accelerated Rendering's opaque entities are in. */
	public static void drainReached(State state) {
		state.drainSeen = true;
		state.levelOpen = false;
	}

	/** IrisRenderingPipeline.beginLevelRendering. */
	public static void onIrisLevelBegins() {
		StandShaderLitSurface.levelBegins();
	}

	/** IrisRenderingPipeline.beginHand, before anything of its own. */
	public static void onIrisHandBegins() {
		StandShaderLitSurface.drawHeldBack();
	}
}
