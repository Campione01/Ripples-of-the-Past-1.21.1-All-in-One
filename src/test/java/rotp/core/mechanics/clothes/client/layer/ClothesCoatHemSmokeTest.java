package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * R775 live re-check CLOTHES-1: the coat hem swings like the vanilla cape, 25 degrees further back while sneaking,
 * never in front of the legs, as official UglyCrutchesClient does, in third person and on the first-person arm.
 */
public final class ClothesCoatHemSmokeTest {
	private static final Path CRUTCHES = Path.of("src/main/java/rotp/core/UglyCrutchesClient.java");
	private static final Path LAYER = Path.of("src/main/java/rotp/core/mechanics/clothes/client/layer/HumanoidClothesLayer.java");
	private static final Path CLIENT_UTIL = Path.of("src/main/java/rotp/core/client/util/functions/ClientUtil.java");

	private ClothesCoatHemSmokeTest() {}

	public static void main(String[] args) throws IOException {
		check(Files.exists(CRUTCHES), "UglyCrutchesClient.java is missing: the coat hem does not move");
		String crutches = code(CRUTCHES);
		check(crutches.contains("if (entity instanceof Player player)"), "only players carry the cape motion the coat follows");
		check(crutches.contains("getAnyDescendantWithName(\"coat\")"), "the coat hem must be found by its bone name");
		check(crutches.contains("coat.loadPose(coat.getInitialPose());"), "the coat must start every frame from its model pose");
		check(crutches.contains("f1 = Mth.clamp(f1, -6.0F, 32.0F);") && crutches.contains("f2 = Mth.clamp(f2, 0.0F, 150.0F);"),
				"the coat must keep the vanilla cape's motion limits");
		check(matches(crutches, "if \\(entity\\.isCrouching\\(\\)\\) \\{\\s*f1 \\+= 25\\.0F;\\s*\\}"),
				"sneaking must swing the coat hem 25 degrees further back");
		int swing = crutches.indexOf("coat.xRot += MathUtil.DEG_TO_RAD * (");
		int legs = crutches.indexOf("coat.xRot = MathUtil.max(coat.xRot, clothesModel.leftLeg.xRot, clothesModel.rightLeg.xRot);");
		int range = crutches.indexOf("coat.xRot = Mth.clamp(coat.xRot, 0, MathUtil.PI * 0.5f);");
		check(swing >= 0, "the coat hem must take the cape swing");
		check(legs > swing, "the coat hem must never swing in front of the legs");
		check(range > legs, "the coat hem must stay between hanging down and level");

		String layer = code(LAYER);
		check(count(layer, "UglyCrutchesClient.adjustClothesWithVanillaAnim(") == 2,
				"the clothes layer must swing the coat in third person and on the first-person arm, once each");
		check(layer.contains("float partialTick = wearer != null ? ClientUtil.partialTick(wearer) : 0;"),
				"third person must swing the coat with the wearer's own partial tick");
		check(matches(layer, "clothesModel\\.poseClothes\\(parentModel\\);\\s*"
				+ "UglyCrutchesClient\\.adjustClothesWithVanillaAnim\\(clothesModel, wearer, partialTick\\);\\s*"
				+ "VertexConsumer ivertexbuilder = bufferSource\\.getBuffer\\("),
				"third person must swing the coat after posing the clothes and before drawing them");
		check(matches(layer, "clothesModel\\.poseClothes\\(parentModel\\);\\s*"
				+ "UglyCrutchesClient\\.adjustClothesWithVanillaAnim\\(clothesModel, entity, ClientUtil\\.partialTick\\(entity\\)\\);\\s*"
				+ "VertexConsumer vertexBuilder = buffer\\.getBuffer\\("),
				"the first-person arm must swing the coat after posing the clothes and before drawing them");

		String clientUtil = code(CLIENT_UTIL);
		check(matches(clientUtil, "public static float partialTick\\(Entity entity\\) \\{\\s*"
				+ "return partialTick\\(Minecraft\\.getInstance\\(\\)\\.getTimer\\(\\), entity\\);")
				&& matches(clientUtil, "public static float partialTick\\(DeltaTracker deltaTracker, Entity entity\\) \\{\\s*"
				+ "boolean isEntityFrozen = entity\\.level\\(\\)\\.tickRateManager\\(\\)\\.isEntityFrozen\\(entity\\);\\s*"
				+ "return ownPartialTick\\(entity, deltaTracker\\.getGameTimeDeltaPartialTick\\(!isEntityFrozen\\)\\);")
				&& matches(clientUtil, "public static float ownPartialTick\\(Entity entity, float framePartialTick\\) \\{\\s*"
				+ "return ClientEntityTimeFlow\\.partialTick\\(entity,\\s*"
				+ "ClientTimeStopHandler\\.getConstantEntityPartialTick\\(entity, framePartialTick\\)\\);"),
				"the entity partial tick must hold still in stopped time");
		System.out.println("Clothes coat hem smoke test passed: cape swing, sneak +25, behind the legs, both draws.");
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
