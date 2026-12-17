package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * RA-54: clothes lie flat on the skin's boxes. Iris draws opaque types before the translucent player skin, which then
 * covered a cut-out jacket; the clothes type keeps the cut-out class and adds a polygon offset that wins the depth.
 */
public final class ClothesRenderTypeSmokeTest {
	private static final String PACKAGE = "src/main/java/rotp/core/mechanics/clothes/client/layer/";

	private ClothesRenderTypeSmokeTest() {}

	public static void main(String[] args) throws IOException {
		String layer = code("HumanoidClothesLayer.java");
		check(!layer.contains("RenderType.entityCutoutNoCull("), "the clothes layer draws a vanilla cut-out type on the skin again");
		check(count(layer, ".getBuffer(ClothesRenderTypes.clothes(texturePath));") == 2,
				"the clothes layer must draw third person and the first-person arm with the clothes type");
		String types = code("ClothesRenderTypes.java");
		for (String pin : new String[] {
				".setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)",
				".setTransparencyState(NO_TRANSPARENCY)",
				".setLayeringState(POLYGON_OFFSET_LAYERING)"}) {
			check(types.contains(pin), "the clothes type lost " + pin);
		}
		System.out.println("Clothes render type smoke test passed: cut-out class with a polygon offset, both draws.");
	}

	private static String code(String name) throws IOException {
		String text = Files.readString(Path.of(PACKAGE + name));
		return text.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
	}

	private static int count(String text, String token) {
		int found = 0;
		for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + token.length())) {
			found++;
		}
		return found;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
