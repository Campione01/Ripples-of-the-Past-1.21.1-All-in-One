package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * R775 live re-check CLOTHES-1 and D-P13A-09: the clothes draw with the official cut-out type and a constant depth bias
 * only (factor 0, a few steps), whatever mods are loaded. At equal depth the flat layers flickered against the skin box
 * they lie on when Sodium drew the skin, and Iris draws the translucent skin after them. A slope offset pulled the
 * grazing side faces of the nested inner layers through the outer coat.
 */
public final class ClothesRenderTypeSmokeTest {
	private static final String PACKAGE = "src/main/java/rotp/core/mechanics/clothes/client/layer/";
	private static final String[] DEPTH_TRICKS = {
			"POLYGON_OFFSET_LAYERING", "VIEW_OFFSET_Z_LAYERING", "LayeringStateShard", "setLayeringState", "polygonOffset"};
	private static final String[] OFFICIAL_STATE = {
			"DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false,",
			".setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)",
			".setTextureState(new TextureStateShard(texture, false, false))",
			".setTransparencyState(NO_TRANSPARENCY)",
			".setCullState(NO_CULL)",
			".setLightmapState(LIGHTMAP)",
			".setOverlayState(OVERLAY)",
			".createCompositeState(true)"};

	private ClothesRenderTypeSmokeTest() {}

	public static void main(String[] args) throws IOException {
		String layer = code(Path.of(PACKAGE + "HumanoidClothesLayer.java"));
		check(count(layer, "bufferSource.getBuffer(ClothesRenderType.get(texturePath))") == 1,
				"third person must draw the clothes through the clothes render type");
		check(count(layer, "buffer.getBuffer(ClothesRenderType.get(texturePath))") == 1,
				"the first-person sleeves must draw through the clothes render type");
		check(count(layer, ".getBuffer(") == 2, "the clothes layer draws through a buffer other than the clothes type");
		check(!Files.exists(Path.of(PACKAGE + "ClothesRenderTypes.java")), "the slope-offset ClothesRenderTypes.java is back");

		String type = code(Path.of(PACKAGE + "ClothesRenderType.java"));
		check(matches(type, "static RenderType get\\(ResourceLocation texture\\) \\{\\s*return BIASED_CUTOUT_NO_CULL\\.apply\\(texture\\);\\s*\\}"),
				"the flat clothes must stand clear of the skin box with and without Iris: always the biased type");
		check(!type.contains("isLoaded(") && !type.contains("RenderType.entityCutoutNoCull("),
				"the clothes depth bias must not depend on another mod");
		for (String shard : OFFICIAL_STATE) {
			check(type.contains(shard), "the clothes type must keep the official cut-out state: " + shard);
		}
		check(count(type, ".set") == 7 && type.contains(".setLayeringState(DEPTH_BIAS)"),
				"the clothes type may add the depth bias and nothing else");
		check(count(type, "RenderSystem.polygonOffset(") == 2 && type.contains("RenderSystem.polygonOffset(0.0F, DEPTH_BIAS_UNITS);"),
				"the clothes depth bias must have no slope factor");
		Matcher units = Pattern.compile("static final float DEPTH_BIAS_UNITS = (-?\\d+(?:\\.\\d+)?)F;").matcher(type);
		check(units.find(), "the clothes depth bias must be one named constant");
		double value = Double.parseDouble(units.group(1));
		check(value <= -1.0 && value >= -3.0, "the clothes depth bias must stay 1 to 3 depth steps toward the camera, under the overlays' 4");
		check(matches(type, "\\(\\) -> \\{\\s*RenderSystem\\.polygonOffset\\(0\\.0F, 0\\.0F\\);\\s*"
				+ "RenderSystem\\.disablePolygonOffset\\(\\);\\s*\\}"),
				"the clothes depth bias must be cleared after the clothes draw");

		try (Stream<Path> files = Files.list(Path.of(PACKAGE))) {
			for (Path file : (Iterable<Path>) files.filter(path -> path.toString().endsWith(".java"))::iterator) {
				if (file.getFileName().toString().equals("ClothesRenderType.java")) continue;
				String text = code(file);
				for (String trick : DEPTH_TRICKS) {
					check(!text.contains(trick), file.getFileName() + " adds a depth trick official lacks: " + trick);
				}
			}
		}
		check(!type.contains("POLYGON_OFFSET_LAYERING") && !type.contains("VIEW_OFFSET_Z_LAYERING"),
				"the clothes type must not use a vanilla layering with a slope or view scale");
		System.out.println("Clothes render type smoke test passed: official state, constant bias only, with and without Iris, both draws.");
	}

	private static String code(Path path) throws IOException {
		return Files.readString(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
	}

	private static boolean matches(String text, String regex) {
		return Pattern.compile(regex).matcher(text).find();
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
