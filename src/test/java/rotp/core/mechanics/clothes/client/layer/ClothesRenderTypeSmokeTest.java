package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * R775 live re-check CLOTHES-1: clothes draw with the official cut-out type and no layering state. A polygon offset
 * pulled the grazing side faces of the nested inner layers (lining, inner collar, shirt) through the outer coat.
 */
public final class ClothesRenderTypeSmokeTest {
	private static final String PACKAGE = "src/main/java/rotp/core/mechanics/clothes/client/layer/";
	private static final String[] DEPTH_TRICKS = {
			"POLYGON_OFFSET_LAYERING", "VIEW_OFFSET_Z_LAYERING", "LayeringStateShard", "setLayeringState", "polygonOffset"};

	private ClothesRenderTypeSmokeTest() {}

	public static void main(String[] args) throws IOException {
		String layer = code(Path.of(PACKAGE + "HumanoidClothesLayer.java"));
		check(count(layer, "bufferSource.getBuffer(RenderType.entityCutoutNoCull(texturePath))") == 1,
				"third person must draw the clothes with the official RenderType.entityCutoutNoCull");
		check(count(layer, "buffer.getBuffer(RenderType.entityCutoutNoCull(texturePath))") == 1,
				"the first-person sleeves must draw with the official RenderType.entityCutoutNoCull");
		check(count(layer, ".getBuffer(") == 2, "the clothes layer draws through a buffer other than the official type");
		check(!layer.contains("ClothesRenderTypes"), "the clothes layer still uses its own render type");
		check(!Files.exists(Path.of(PACKAGE + "ClothesRenderTypes.java")), "ClothesRenderTypes.java is back");
		try (Stream<Path> files = Files.list(Path.of(PACKAGE))) {
			for (Path file : (Iterable<Path>) files.filter(path -> path.toString().endsWith(".java"))::iterator) {
				String text = code(file);
				for (String trick : DEPTH_TRICKS) {
					check(!text.contains(trick), file.getFileName() + " adds a depth trick official lacks: " + trick);
				}
			}
		}
		System.out.println("Clothes render type smoke test passed: official cut-out type, no layering state, both draws.");
	}

	private static String code(Path path) throws IOException {
		return Files.readString(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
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
