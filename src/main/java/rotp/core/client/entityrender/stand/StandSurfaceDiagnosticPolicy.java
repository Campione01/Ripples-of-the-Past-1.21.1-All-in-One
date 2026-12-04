package rotp.core.client.entityrender.stand;

final class StandSurfaceDiagnosticPolicy {
	static final String TARGET_PROPERTY = "rotp.standSurfaceDiagnosticTarget";

	private StandSurfaceDiagnosticPolicy() {}

	static String configuredTarget() {
		return System.getProperty(TARGET_PROPERTY, "");
	}

	static boolean useNearestSurface(String targetEntityTypeId, String entityTypeId, float alpha,
			boolean bodyVisible, boolean maskCapture, boolean classicObstruction,
			boolean afterimage, boolean barrageSwings) {
		return useNearestSurface(targetEntityTypeId, entityTypeId, alpha, bodyVisible,
				maskCapture, classicObstruction, afterimage, barrageSwings, false);
	}

	static boolean useNearestSurface(String targetEntityTypeId, String entityTypeId, float alpha,
			boolean bodyVisible, boolean maskCapture, boolean classicObstruction,
			boolean afterimage, boolean barrageSwings, boolean separateBarrageStream) {
		return targetEntityTypeId != null && !targetEntityTypeId.isEmpty()
				&& targetEntityTypeId.equals(entityTypeId)
				&& alpha > 0.0F && alpha < 1.0F
				&& bodyVisible && !maskCapture && !classicObstruction
				&& !afterimage && (!barrageSwings || separateBarrageStream);
	}

	/**
	 * Whether the nearest-surface body may go to the shader pack's entity pass. Only a Stand fully present may: while it fades
	 * in or out, or dims past its range, it keeps the composited body, as a pack that ignores vertex alpha would show it whole.
	 */
	static boolean shaderLightingAllowed(float lifecycleAlpha) {
		return lifecycleAlpha >= 1.0F;
	}
}
