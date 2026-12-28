package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * R775 live re-check CLOTHES-1: one clothes model is shared by every wearer, so poseClothes first puts every part back
 * to its initial pose, as official does; a mannequin must not keep the last player's coat swing.
 */
public final class ClothesPoseResetSmokeTest {
	private static final Path MODEL = Path.of("src/main/java/rotp/core/mechanics/clothes/client/layer/HumanoidClothesModel.java");
	private static final Path HUMANOID_MIXIN = Path.of("src/main/java/rotp/core/mixin/client/v1_21_1_modelanim/player/HumanoidModelMixin.java");
	private static final String[] COPIED = {
			"head.copyFrom(originalModel.head)", "body.copyFrom(originalModel.body)",
			"rightArm.copyFrom(originalModel.rightArm)", "leftArm.copyFrom(originalModel.leftArm)",
			"rightArmSlim.copyFrom(originalModel.rightArm)", "leftArmSlim.copyFrom(originalModel.leftArm)",
			"rightLeg.copyFrom(originalModel.rightLeg)", "leftLeg.copyFrom(originalModel.leftLeg)"};

	private ClothesPoseResetSmokeTest() {}

	public static void main(String[] args) throws IOException {
		String model = code(MODEL);
		check(matches(model, "public void poseClothes\\(HumanoidModel<\\?> originalModel\\) \\{\\s*"
				+ "Model_1_21_2plus _this = \\(Model_1_21_2plus\\) this;\\s*"
				+ "for \\(ModelPart modelPart : _this\\.jojo_ripples\\$allParts\\(\\)\\) \\{\\s*"
				+ "modelPart\\.loadPose\\(modelPart\\.getInitialPose\\(\\)\\);\\s*\\}\\s*this\\.head\\.copyFrom"),
				"poseClothes must put every part of the shared clothes model back to its initial pose before copying the wearer's pose");
		int body = model.indexOf("public void poseClothes(");
		int end = model.indexOf("\n\t}", body);
		check(body >= 0 && end > body, "poseClothes is missing");
		String pose = model.substring(body, end);
		for (String part : COPIED) {
			check(pose.contains("this." + part + ";"), "poseClothes must copy the wearer's pose: " + part);
		}
		check(code(HUMANOID_MIXIN).contains("((Model_1_21_2plus) this).jojo_ripples$initRoot(root);"),
				"every humanoid model, the clothes model included, must list its parts when it is built");
		System.out.println("Clothes pose reset smoke test passed: every part back to its initial pose, then the wearer's pose.");
	}

	private static String code(Path path) throws IOException {
		return Files.readString(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
	}

	private static boolean matches(String text, String regex) {
		return Pattern.compile(regex).matcher(text).find();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
