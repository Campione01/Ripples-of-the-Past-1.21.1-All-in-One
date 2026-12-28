package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R775 live re-check CLOTHES-1: the first-person sleeves follow the clothes/armor setting the same way the third-person
 * body does, so a clothes piece the armor wins over is not drawn on the first-person arm either.
 */
public final class ClothesFirstPersonPrioritySmokeTest {
	private static final Path LAYER = Path.of("src/main/java/rotp/core/mechanics/clothes/client/layer/HumanoidClothesLayer.java");

	private ClothesFirstPersonPrioritySmokeTest() {}

	public static void main(String[] args) throws IOException {
		String code = Files.readString(LAYER).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
		String thirdPerson = body(code, "void render(M parentModel, @Nullable LivingEntity wearer,");
		String firstPerson = body(code, "public void renderHandFirstPerson(HumanoidArm side,");

		check(precedesDraw(thirdPerson, "ClothesArmorPriority priority = ClothesArmorPriority.current();",
				"if (wearer != null && !priority.showsClothes(wearer, piece)) continue;"),
				"the third-person clothes must skip a piece the armor wins over");
		check(precedesDraw(firstPerson, "ClothesArmorPriority priority = ClothesArmorPriority.current();",
				"if (!priority.showsClothes(entity, piece)) continue;"),
				"the first-person sleeves must skip a piece the armor wins over, as the third-person clothes do");
		System.out.println("Clothes first-person priority smoke test passed: both draws honour the clothes/armor setting.");
	}

	private static boolean precedesDraw(String body, String setting, String skip) {
		int read = body.indexOf(setting);
		int loop = body.indexOf("for (ClothesSlotType piece : RENDER_ORDER) {");
		int skipped = body.indexOf(skip);
		int item = body.indexOf(".items.get(piece)");
		int draw = body.indexOf("getBuffer(");
		return read >= 0 && loop > read && skipped > loop && item > skipped && draw > item;
	}

	private static String body(String code, String signature) {
		int start = code.indexOf(signature);
		check(start >= 0, "HumanoidClothesLayer has no " + signature);
		return code.substring(start, code.indexOf("\n\t}", start));
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
