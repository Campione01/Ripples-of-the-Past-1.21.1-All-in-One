package rotp.core.client.entityrender;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R775 live re-check CLOTHES-1: as official does, a slim-skinned NPC counts as slim, so its clothes take the slim arm
 * cubes like a slim player's or a slim mannequin's do.
 */
public final class SlimModelSmokeTest {
	private static final Path MODEL_UTIL = Path.of("src/main/java/rotp/core/client/entityrender/ModelUtil.java");
	private static final Path CLOTHES_STATE = Path.of(
			"src/main/java/rotp/core/mechanics/clothes/client/layer/HumanoidClothesRSExtension.java");

	private SlimModelSmokeTest() {}

	public static void main(String[] args) throws IOException {
		String util = code(MODEL_UTIL);
		int start = util.indexOf("public static boolean isSlimModel(LivingEntity entity) {");
		check(start >= 0, "ModelUtil.isSlimModel is missing");
		String body = util.substring(start, util.indexOf("\n\t}", start));
		check(body.contains("entity instanceof MannequinEntity mannequin && mannequin.isSlim()"),
				"a slim mannequin must count as slim");
		check(body.contains("entity instanceof AbstractClientPlayer player && player.getSkin().model() == PlayerSkin.Model.SLIM"),
				"a slim player must count as slim");
		check(body.contains("entity instanceof PowerUserMobEntity npc && npc.clientStuff.getModelType(entity) == PlayerSkin.Model.SLIM"),
				"a slim-skinned NPC must count as slim, so its clothes take the slim arms");
		check(code(CLOTHES_STATE).contains("slimModel = ModelUtil.isSlimModel(entity);"),
				"the clothes must pick their arm cubes from ModelUtil.isSlimModel");
		System.out.println("Slim model smoke test passed: slim players, mannequins and NPCs.");
	}

	private static String code(Path path) throws IOException {
		return Files.readString(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
