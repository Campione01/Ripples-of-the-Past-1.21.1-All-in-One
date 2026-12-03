package rotp.core.api.client.render;

public final class ClientRenderCompatibilitySmokeTest {
	private ClientRenderCompatibilitySmokeTest() {}

	public static void run() {
		float first = ClientRenderCompatibility.shaderSunPathRotation();
		float again = ClientRenderCompatibility.shaderSunPathRotation();
		check(first == 0.0F && again == 0.0F,
				"without a shader pack the sun keeps vanilla's path: " + first + ", " + again);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
