package rotp.core.client.ui;

/**
 * Depth room of the GUI. NeoForge 21.1's {@code ClientHooks.getGuiFarPlane()} is 11000 + max(10000 x (1 + layered
 * screens), 200 x HUD layers) while a level is loaded, and {@code GameRenderer.render} uses it twice: as the far plane
 * of the GUI projection (near 1000) and in the model-view translation {@code 10000 - far}. Each HUD layer starts 200
 * above the previous one, so past 50 layers the top layer keeps only 200 above its base, and anything drawn higher is
 * clipped whole. A fixed headroom on that value gives every layer this much more room; the translation moves with the
 * far plane, so whatever draws today keeps its place on screen and its depth order.
 *
 * <p>The price is a coarser depth step, about 0.004 at 214 layers. What lies on something else by less than 0.01 in the
 * GUI needs a depth bias of its own, as a Stand disc's icon has.
 */
public final class GuiDepthHeadroom {
	public static final float HEADROOM = 10_000.0F;
	/** {@code GuiLayerManager.Z_SEPARATION}. */
	public static final float LAYER_SEPARATION = 200.0F;
	static final float NEAR_PLANE = 1_000.0F;
	static final float MODEL_VIEW_OFFSET = 10_000.0F;

	private GuiDepthHeadroom() {}

	public static float farPlane(float neoForgeFarPlane) {
		return neoForgeFarPlane + HEADROOM;
	}

	/** The highest GUI z this far plane still draws: z + (10000 - far) at the near plane. */
	public static float topVisibleZ(float farPlane) {
		return farPlane - MODEL_VIEW_OFFSET - NEAR_PLANE;
	}

	/** The lowest GUI z any far plane draws: z + (10000 - far) at the far plane. */
	public static float bottomVisibleZ() {
		return -MODEL_VIEW_OFFSET;
	}

	/** Room above the base of the HUD layer at this 0-based index. */
	public static float roomAboveLayer(float farPlane, int layerIndex) {
		return topVisibleZ(farPlane) - LAYER_SEPARATION * Math.max(0, layerIndex);
	}

	/** Window depth (0 near, 1 far) of a GUI z under this far plane. */
	public static double windowDepth(float z, float farPlane) {
		double view = (double) z + MODEL_VIEW_OFFSET - farPlane;
		double ndc = -2.0 / (farPlane - NEAR_PLANE) * view - (farPlane + NEAR_PLANE) / (double) (farPlane - NEAR_PLANE);
		return (ndc + 1.0) / 2.0;
	}
}
