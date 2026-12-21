package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;

import rotp.core.api.client.render.BodyPartLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.loading.LoadingModList;

/**
 * R775 live re-check D-P13A-01, all body parts: a part of the wearer's body that its own renderer draws away from the body
 * wears the clothes of that part, in the clothes layer's own order, with the overlay and the colour the part was drawn
 * with; and the body, where that part is missing, does not wear them a second time.
 */
public final class BodyPartClothesSmokeTest {
	private static final Path MAIN = Path.of(System.getProperty("rotp.projectDir", "."), "src/main/java/rotp/core");
	private static final String LAYER = "mechanics/clothes/client/layer/";
	/** The player model's box of each part, in pixels from the part's pivot: from, to. */
	private static final Map<BodyPartLayers.Part, float[]> BOXES = Map.of(
			BodyPartLayers.Part.HEAD, new float[] {-4, -8, -4, 4, 0, 4},
			BodyPartLayers.Part.BODY, new float[] {-4, 0, -2, 4, 12, 2},
			BodyPartLayers.Part.RIGHT_ARM, new float[] {-3, -2, -2, 1, 10, 2},
			BodyPartLayers.Part.LEFT_ARM, new float[] {-1, -2, -2, 3, 10, 2},
			BodyPartLayers.Part.RIGHT_LEG, new float[] {-2, 0, -2, 2, 12, 2},
			BodyPartLayers.Part.LEFT_LEG, new float[] {-2, 0, -2, 2, 12, 2});
	private static final int LIGHT = 0xA000D0;
	private static final int OVERLAY = 0x30005;
	private static final int COLOR = 0xFFFF9999;

	private BodyPartClothesSmokeTest() {}

	public static void main(String[] args) throws IOException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		List<String> faults = new ArrayList<>();
		clothesLieOnThePart(faults);
		bodyLeavesThemOut(faults);
		sources(faults);
		if (!faults.isEmpty()) {
			throw new AssertionError(faults.size() + " faults:\n" + String.join("\n", faults));
		}
		System.out.println("Body part clothes smoke test passed: a part away from the body wears its clothes, and the body does not.");
	}

	/** Clothes that lie flat on the part must cover each of its faces by a hair, wherever it is and however the wearer stood. */
	private static void clothesLieOnThePart(List<String> faults) {
		for (Map.Entry<BodyPartLayers.Part, float[]> entry : BOXES.entrySet()) {
			float[] box = entry.getValue();
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition bone = mesh.getRoot().addOrReplaceChild("bone", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
			bone.addOrReplaceChild("slot1_bone", CubeListBuilder.create().addBox(box[0], box[1], box[2],
					box[3] - box[0], box[4] - box[1], box[5] - box[2], CubeDeformation.NONE), PartPose.ZERO);
			ModelPart clothes = LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("bone");
			clothes.setPos(3.0F, 14.0F, -7.0F);
			clothes.setRotation(-1.2F, 0.4F, 0.3F);
			clothes.xScale = 1.3F;

			PoseStack place = new PoseStack();
			place.translate(12.0F, 3.0F, -7.0F);
			place.mulPose(Axis.YP.rotationDegrees(130.0F));
			place.mulPose(Axis.XP.rotationDegrees(-65.0F));
			PoseStack drawn = new PoseStack();
			drawn.last().pose().set(place.last().pose());
			drawn.last().normal().set(place.last().normal());
			entry.getKey().growLayers(drawn);
			Recorder recorder = new Recorder();
			BodyPartClothes.draw(clothes, drawn, recorder, LIGHT, OVERLAY, COLOR);

			float[] seen = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
			var toPart = place.last().pose().invert(new org.joml.Matrix4f());
			for (Vector3f vertex : recorder.vertices) {
				Vector3f own = toPart.transformPosition(vertex, new Vector3f()).mul(16.0F);
				for (int axis = 0; axis < 3; axis++) {
					seen[axis] = Math.min(seen[axis], own.get(axis));
					seen[axis + 3] = Math.max(seen[axis + 3], own.get(axis));
				}
			}
			boolean covers = recorder.vertices.size() == 24;
			for (int axis = 0; axis < 3; axis++) {
				float below = box[axis] - seen[axis];
				float above = seen[axis + 3] - box[axis + 3];
				covers &= below > 2.0E-4F && above > 2.0E-4F && below < 0.02F && above < 0.02F && Math.abs(below - above) < 2.0E-4F;
			}
			check(faults, covers, "[place] the clothes of " + entry.getKey() + " end at " + java.util.Arrays.toString(seen)
					+ " and not a hair outside its box " + java.util.Arrays.toString(box));
			check(faults, recorder.looks.stream().distinct().toList().equals(List.of(COLOR + " " + OVERLAY + " " + LIGHT)),
					"[look] the clothes of " + entry.getKey() + " were drawn with " + recorder.looks.stream().distinct().toList()
							+ " and not the part's colour, overlay and light");
		}
	}

	private static void bodyLeavesThemOut(List<String> faults) {
		HumanoidModel<LivingEntity> wearer = humanoid();
		HumanoidModel<LivingEntity> clothes = humanoid();
		ModelPart rightSlim = new ModelPart(List.of(), Map.of());
		ModelPart leftSlim = new ModelPart(List.of(), Map.of());
		List<ModelPart> own = List.of(wearer.head, wearer.body, wearer.rightArm, wearer.leftArm, wearer.rightLeg, wearer.leftLeg);
		List<List<ModelPart>> worn = List.of(List.of(clothes.head), List.of(clothes.body), List.of(clothes.rightArm, rightSlim),
				List.of(clothes.leftArm, leftSlim), List.of(clothes.rightLeg), List.of(clothes.leftLeg));
		for (int away = 0; away < 1 << own.size(); away++) {
			for (int i = 0; i < own.size(); i++) {
				own.get(i).visible = (away & 1 << i) == 0;
				worn.get(i).forEach(part -> part.visible = true);
			}
			BodyPartClothes.leaveOutPartsAway(wearer, clothes, rightSlim, leftSlim);
			boolean replaced = away == (1 << own.size()) - 1;
			for (int i = 0; i < own.size(); i++) {
				boolean expected = replaced || own.get(i).visible;
				int part = i;
				check(faults, worn.get(i).stream().allMatch(piece -> piece.visible == expected),
						"[body] with the parts " + Integer.toBinaryString(away) + " away the body "
								+ (expected ? "lost" : "still wears") + " the clothes of part " + part);
			}
		}
		wearer.leftArm.visible = true;
		clothes.leftArm.visible = false;
		leftSlim.visible = true;
		BodyPartClothes.leaveOutPartsAway(wearer, clothes, rightSlim, leftSlim);
		check(faults, !clothes.leftArm.visible && leftSlim.visible, "[body] a slim wearer's wide sleeve came back");
	}

	private static HumanoidModel<LivingEntity> humanoid() {
		return new HumanoidModel<>(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot(),
				texture -> null);
	}

	private static void sources(List<String> faults) throws IOException {
		String clothes = code(LAYER + "BodyPartClothes.java");
		check(faults, inOrder(clothes, "public static void render(", "if (wearer.isInvisible()) return;", "!clothes.extract(wearer)",
						"for (ClothesSlotType piece : HumanoidClothesLayer.RENDER_ORDER) {",
						"if (!priority.showsClothes(wearer, piece)) continue;", "clothes.items.get(piece)",
						"EntityRenderState.resetPose(clothesModel);", "clothesModel.setClothesPartsVisibility(clothes.slimModel, piece);",
						"buffers.getBuffer(ClothesRenderType.get(clothesPiece.textureActualPath))"),
				"[order] the part's clothes must be drawn as the body's are: same order, setting, model and render type");
		for (String part : List.of("case HEAD -> draw(clothesModel.head,", "case BODY -> draw(clothesModel.body,",
				"case RIGHT_ARM -> { draw(clothesModel.rightArm, poseStack, vertices, light, overlay, color); draw(clothesModel.rightArmSlim,",
				"case LEFT_ARM -> { draw(clothesModel.leftArm, poseStack, vertices, light, overlay, color); draw(clothesModel.leftArmSlim,",
				"case RIGHT_LEG -> draw(clothesModel.rightLeg,", "case LEFT_LEG -> draw(clothesModel.leftLeg,")) {
			check(faults, clothes.contains(part), "[part] missing: " + part);
		}
		check(faults, !clothes.contains("reusedInstance") && !clothes.contains("ExtractRSExtensionManually"),
				"[state] a part's clothes must not touch the state of the entity being drawn around it");

		String body = code(LAYER + "HumanoidClothesLayer.java");
		check(faults, inOrder(body, "void render(M parentModel, @Nullable LivingEntity wearer,",
						"clothesModel.setClothesPartsVisibility(clothesRS.slimModel, piece);",
						"BodyPartClothes.leaveOutPartsAway(parentModel, clothesModel, clothesModel.rightArmSlim, clothesModel.leftArmSlim);",
						"clothesModel.renderToBuffer("),
				"[body] the body must leave out the clothes of a part that is away");

		String api = code("api/client/render/BodyPartLayers.java");
		check(faults, api.contains("return !BodyPartClothes.covers(wearer, part.clothes)"
						+ " && (!(wearer instanceof Player player) || player.isModelPartShown(part.outerLayer));"),
				"[outer layer] worn clothes must take its place, and else the player's setting decides");
		for (String part : List.of("HEAD(ClothesSlotType.HEAD, PlayerModelPart.HAT,", "BODY(ClothesSlotType.CHEST, PlayerModelPart.JACKET,",
				"RIGHT_ARM(ClothesSlotType.CHEST, PlayerModelPart.RIGHT_SLEEVE,", "LEFT_ARM(ClothesSlotType.CHEST, PlayerModelPart.LEFT_SLEEVE,",
				"RIGHT_LEG(ClothesSlotType.LEGS, PlayerModelPart.RIGHT_PANTS_LEG,", "LEFT_LEG(ClothesSlotType.LEGS, PlayerModelPart.LEFT_PANTS_LEG,")) {
			check(faults, api.contains(part), "[outer layer] missing: " + part);
		}
		check(faults, api.contains("case RIGHT_ARM, LEFT_ARM -> FirstPersonRender.renderLayersOnArm(wearer, poseStack, buffers, light,"
						+ " part == Part.LEFT_ARM ? HumanoidArm.LEFT : HumanoidArm.RIGHT, partialTick, overlay, color);")
						&& inOrder(api, "default -> {", "poseStack.pushPose();", "part.growLayers(poseStack);",
								"BodyPartClothes.render(wearer, part, poseStack, buffers, light, overlay, color);", "poseStack.popPose();"),
				"[route] arms must take the arm layers' route and every other part its clothes");
	}

	private static String code(String file) throws IOException {
		Path path = MAIN.resolve(file);
		return Files.exists(path) ? Files.readString(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "")
				.replaceAll("\\s+", " ") : "";
	}

	private static boolean inOrder(String text, String... parts) {
		int from = 0;
		for (String part : parts) {
			int found = text.indexOf(part, from);
			if (found < 0) {
				return false;
			}
			from = found + part.length();
		}
		return true;
	}

	private static void check(List<String> faults, boolean condition, String message) {
		if (!condition) {
			faults.add(message);
		}
	}

	private static final class Recorder implements VertexConsumer {
		private final List<Vector3f> vertices = new ArrayList<>();
		private final List<String> looks = new ArrayList<>();

		@Override
		public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
				float normalX, float normalY, float normalZ) {
			vertices.add(new Vector3f(x, y, z));
			looks.add(color + " " + packedOverlay + " " + packedLight);
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
			throw new UnsupportedOperationException();
		}
	}
}
