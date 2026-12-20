package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;

/**
 * R775 live re-check CLOTHES-1: during a ROTP animation the coat hangs from the lower torso and keeps its own swing
 * in the world, as official adjustClothesInROTPAnim does, instead of following the bent chest.
 */
public final class ClothesCoatInAnimSmokeTest {
	private static final Path CRUTCHES = Path.of("src/main/java/rotp/core/UglyCrutchesClient.java");
	private static final Path LAYER = Path.of("src/main/java/rotp/core/mechanics/clothes/client/layer/HumanoidClothesLayer.java");
	private static final float DEG = (float) (Math.PI / 180);
	private static final float EPS = 1e-4F;
	// the Jotaro coat: pivot at the waist, 7.5 degrees back
	private static final PartPose COAT = PartPose.offsetAndRotation(0, 12.25F, 2.25F, 7.5F * DEG, 0, 0);

	private ClothesCoatInAnimSmokeTest() {}

	public static void main(String[] args) throws Exception {
		Class<?> crutches = Class.forName("rotp.core.UglyCrutchesClient");
		Method hang = method(crutches, "hangFromLowerTorso", ModelPart.class, ModelPart.class, float.class);
		check(hang != null, "the coat must hang from the lower torso during ROTP animations: no hangFromLowerTorso");

		float lean = 30 * DEG;
		ModelPart bend = torsoBend(40 * DEG, 0, 0);
		ModelPart coat = part(COAT);
		hang.invoke(null, coat, bend, lean);
		PoseStack drawn = leaned(lean);
		chestBend(bend, drawn);
		coat.translateAndRotate(drawn);
		PoseStack hips = leaned(lean);
		check(close(origin(drawn), hips.last().pose().transformPosition(new Vector3f(COAT.x, COAT.y, COAT.z).div(16))),
				"the coat must hang from the lower torso, not from the bent chest");
		Vector3f down = drawn.last().pose().transformDirection(new Vector3f(0, 1, 0));
		Vector3f ownSwing = new Quaternionf().rotationX(COAT.xRot).transform(new Vector3f(0, 1, 0));
		check(close(down, ownSwing), "the coat must keep its own swing in the world while the pose leans the body");

		bend = torsoBend(35 * DEG, 20 * DEG, -15 * DEG);
		PartPose turned = PartPose.offsetAndRotation(COAT.x, COAT.y, COAT.z, COAT.xRot, 5 * DEG, -3 * DEG);
		coat = part(turned);
		hang.invoke(null, coat, bend, lean);
		PoseStack expected = new PoseStack();
		lowerTorso(bend, expected);
		ModelPart unleaned = part(turned);
		unleaned.xRot -= lean;
		unleaned.translateAndRotate(expected);
		PoseStack actual = new PoseStack();
		coat.translateAndRotate(actual);
		check(close(actual.last().pose(), expected.last().pose()), "a twisted torso bend must still leave the coat on the lower torso");

		bend = torsoBend(0, 0, 0);
		bend.y = 7;
		coat = part(COAT);
		hang.invoke(null, coat, bend, lean);
		check(coat.x == COAT.x && coat.y == COAT.y && coat.z == COAT.z && Math.abs(coat.xRot - (COAT.xRot - lean)) < EPS
				&& Math.abs(coat.yRot) < EPS && Math.abs(coat.zRot) < EPS,
				"without a torso bend the coat must stay where the body draws it and only lose the lean");

		Method find = method(crutches, "coatOnTorso", ModelPart.class);
		check(find != null, "the coat must be looked up on the torso");
		ModelPart slotCoat = part(COAT);
		ModelPart body = parent(Map.of("slot1_body", parent(Map.of("coat", slotCoat), PartPose.ZERO)), PartPose.ZERO);
		check(find.invoke(null, body) == slotCoat, "a coat under a torso slot must be found");
		ModelPart pivotCoat = parent(Map.of("coat", part(PartPose.ZERO)), PartPose.ZERO);
		check(find.invoke(null, parent(Map.of("slot1_body", pivotCoat), PartPose.ZERO)) == null,
				"a coat on the torso's own pivot bends with the torso like any torso part, as official");
		ModelPart offsetSlot = parent(Map.of("coat", part(COAT)), PartPose.offset(0, 6, 0));
		check(find.invoke(null, parent(Map.of("belt", offsetSlot), PartPose.ZERO)) == null,
				"only a coat drawn in the torso's own frame may be moved to the lower torso");

		String crutchesCode = code(CRUTCHES);
		int gate = crutchesCode.indexOf("if (!((IHumanoidAnimModel) clothesModel).jojo_rippes$isPlayingAnimation()) return;");
		int uncut = crutchesCode.indexOf("((IPlayerLimbBend) (Object) coat).jojo_ripples$setBendBone(null, false);");
		int move = crutchesCode.indexOf("hangFromLowerTorso(coat, bends.jojo_ripples$animTorsoBend(),\n"
				+ "\t\t\t\tbends.jojo_ripples$animMainBody().xRot + bends.jojo_ripples$animTorso().xRot);");
		check(gate >= 0, "the coat must keep its plain pose outside ROTP animations");
		check(uncut > gate, "the coat must not be cut by the chest bend: official moves it whole with the lower torso");
		check(move > uncut, "the coat must lose the lean of the pose's body and torso and hang from the lower torso");

		String layer = code(LAYER);
		int render = layer.indexOf("void render(M parentModel, @Nullable LivingEntity wearer,");
		int swing = layer.indexOf("UglyCrutchesClient.adjustClothesWithVanillaAnim(clothesModel, wearer, partialTick);", render);
		int call = layer.indexOf("UglyCrutchesClient.adjustClothesInROTPAnim(clothesModel);", render);
		int draw = layer.indexOf("clothesModel.renderToBuffer(poseStack, ivertexbuilder, packedLight, overlay);", render);
		check(render >= 0 && swing > render && call > swing && draw > call,
				"the third-person clothes must hang the coat from the lower torso after its swing and before drawing it");
		System.out.println("Clothes coat in ROTP animations smoke test passed: lower torso, own swing, twisted bend, no bend, lookup.");
	}

	private static ModelPart torsoBend(float xRot, float yRot, float zRot) {
		ModelPart bend = part(PartPose.offset(0, 6, 0));
		bend.xRot = xRot;
		bend.yRot = yRot;
		bend.zRot = zRot;
		return bend;
	}

	private static ModelPart part(PartPose pose) {
		return parent(new HashMap<>(), pose);
	}

	private static ModelPart parent(Map<String, ModelPart> children, PartPose pose) {
		ModelPart part = new ModelPart(List.of(), new HashMap<>(children));
		part.setInitialPose(pose);
		part.resetPose();
		return part;
	}

	private static PoseStack leaned(float lean) {
		PoseStack poseStack = new PoseStack();
		poseStack.mulPose(new Quaternionf().rotationX(lean));
		return poseStack;
	}

	// PlayerModelBends.rotateAndTranslateBack: the chest frame the body's children are drawn in
	private static void chestBend(ModelPart bend, PoseStack poseStack) {
		PartPose initial = bend.getInitialPose();
		poseStack.translate(-initial.x / 16, -initial.y / 16, -initial.z / 16);
		poseStack.translate(bend.x / 16 * 2, bend.y / 16 * 2, bend.z / 16 * 2);
		poseStack.mulPose(new Quaternionf().rotationZYX(bend.zRot, bend.yRot, bend.xRot));
		poseStack.translate(-bend.x / 16, -bend.y / 16, -bend.z / 16);
	}

	// PlayerModelBends.drawBentCubes for the body: the lower half under the inverted bend
	private static void lowerTorso(ModelPart bend, PoseStack poseStack) {
		bend.xRot = -bend.xRot;
		bend.translateAndRotate(poseStack);
		bend.xRot = -bend.xRot;
		poseStack.translate(0, -bend.getInitialPose().y / 16, 0);
	}

	private static Vector3f origin(PoseStack poseStack) {
		return poseStack.last().pose().transformPosition(new Vector3f());
	}

	private static boolean close(Vector3f a, Vector3f b) {
		return a.distance(b) < EPS;
	}

	private static boolean close(Matrix4f a, Matrix4f b) {
		return a.equals(b, EPS);
	}

	private static Method method(Class<?> owner, String name, Class<?>... parameters) {
		try {
			Method method = owner.getDeclaredMethod(name, parameters);
			method.setAccessible(true);
			return method;
		}
		catch (NoSuchMethodException e) {
			return null;
		}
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
