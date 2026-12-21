package rotp.core.client.firstperson;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import rotp.core.api.client.render.FirstPersonPostArmLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.loading.LoadingModList;

/**
 * R775 live re-check D-P13A-01: a first-person arm that our own code draws carries the worn sleeve and every other arm
 * layer. The layers draw through the player model's arm pose, so on an arm that stands elsewhere that pose is undone
 * first; what lands there must cover the arm's own faces, near the eye and in the thin depth range a shader pack gives
 * the hand as well.
 */
public final class FirstPersonArmLayersSmokeTest {
	private static final Path MAIN = Path.of(System.getProperty("rotp.projectDir", "."), "src/main/java/rotp/core");
	/** The player model's arm box, wide and slim, in pixels: from, to. */
	private static final float[][] RIGHT_BOXES = {{-3, -2, -2, 1, 10, 2}, {-2, -2, -2, 1, 10, 2}};
	private static final float[][] LEFT_BOXES = {{-1, -2, -2, 3, 10, 2}, {-1, -2, -2, 2, 10, 2}};
	private static final float NEAR = 0.05F;
	private static final float FAR = 768.0F;
	/** Iris draws the hand into an eighth of the depth range. */
	private static final double[] DEPTH_RANGES = {1.0, 0.125};
	private static final double DEPTH_STEPS = 1 << 24;

	private FirstPersonArmLayersSmokeTest() {}

	public static void main(String[] args) throws IOException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		List<String> faults = new ArrayList<>();
		layersLieOnTheArm(faults);
		contextTellsThePlace(faults);
		sources(faults);
		if (!faults.isEmpty()) {
			throw new AssertionError(faults.size() + " faults:\n" + String.join("\n", faults));
		}
		System.out.println("First-person arm layers smoke test passed: the sleeve lies on every arm our own code draws.");
	}

	private static void layersLieOnTheArm(List<String> faults) {
		double worstPlace = 0.0;
		double worstNormal = 0.0;
		double leastSteps = Double.MAX_VALUE;
		int faces = 0;
		for (HumanoidArm side : HumanoidArm.values()) {
			for (ModelPart arm : armPoses(side)) {
				for (PoseStack place : armPlaces()) {
					PoseStack layer = new PoseStack();
					layer.last().pose().set(place.last().pose());
					layer.last().normal().set(place.last().normal());
					FirstPersonRender.enterArmSpace(layer, arm, side);
					arm.translateAndRotate(layer);
					for (float[] box : side == HumanoidArm.RIGHT ? RIGHT_BOXES : LEFT_BOXES) {
						Vector3f[] own = corners(place, box);
						Vector3f[] drawn = corners(layer, box);
						for (int i = 0; i < own.length; i++) {
							worstPlace = Math.max(worstPlace, own[i].distance(drawn[i]));
						}
						for (int[] face : FACES) {
							double steps = depthLead(own, drawn, face);
							if (!Double.isNaN(steps)) {
								leastSteps = Math.min(leastSteps, steps);
								faces++;
							}
						}
					}
					Vector3f normal = place.last().normal().transform(new Vector3f(0.36F, 0.48F, 0.8F));
					Vector3f drawnNormal = layer.last().normal().transform(new Vector3f(0.36F, 0.48F, 0.8F));
					worstNormal = Math.max(worstNormal, normal.normalize().distance(drawnNormal.normalize()));
				}
			}
		}
		check(faults, worstPlace < 0.0005, "[place] a layer lands " + worstPlace + " blocks from the arm it belongs to");
		check(faults, worstNormal < 1.0E-4, "[light] a layer's normals are off the arm's by " + worstNormal);
		check(faults, faces > 400 && leastSteps > 1.0, "[depth] over " + faces
				+ " visible faces the layer leads the arm by only " + leastSteps + " depth steps");
	}

	private static final int[][] FACES = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};

	/** How many depth steps the layer's face lies before the arm's own, at the worst point; NaN for a face the eye does not see. */
	private static double depthLead(Vector3f[] own, Vector3f[] layer, int[] face) {
		Vector3d normal = normal(own, face);
		Vector3d middle = point(own, face, 0.5, 0.5);
		Vector3d box = new Vector3d();
		for (Vector3f corner : own) {
			box.add(corner.x / 8.0, corner.y / 8.0, corner.z / 8.0);
		}
		if (normal.dot(new Vector3d(middle).sub(box)) < 0.0) {
			normal.negate();
		}
		if (normal.dot(middle) >= -0.02 * middle.length()) {
			return Double.NaN;
		}
		Vector3d layerNormal = normal(layer, face);
		double layerPlane = layerNormal.dot(point(layer, face, 0.5, 0.5));
		double least = Double.NaN;
		for (double u = 0.05; u < 1.0; u += 0.225) {
			for (double v = 0.05; v < 1.0; v += 0.225) {
				Vector3d point = point(own, face, u, v);
				if (point.z > -0.12 || point.z < -1.5) {
					continue;
				}
				double layerZ = point.z * layerPlane / layerNormal.dot(point);
				for (double range : DEPTH_RANGES) {
					double steps = (depth(point.z) - depth(layerZ)) * range * DEPTH_STEPS;
					least = Double.isNaN(least) ? steps : Math.min(least, steps);
				}
			}
		}
		return least;
	}

	private static double depth(double viewZ) {
		return FAR / (FAR - NEAR) * (1.0 + NEAR / viewZ);
	}

	private static Vector3d normal(Vector3f[] corners, int[] face) {
		Vector3d origin = new Vector3d(corners[face[0]]);
		return new Vector3d(corners[face[1]]).sub(origin).cross(new Vector3d(corners[face[3]]).sub(origin)).normalize();
	}

	private static Vector3d point(Vector3f[] corners, int[] face, double u, double v) {
		return new Vector3d(corners[face[0]]).lerp(new Vector3d(corners[face[1]]), u)
				.lerp(new Vector3d(corners[face[3]]).lerp(new Vector3d(corners[face[2]]), u), v);
	}

	private static Vector3f[] corners(PoseStack pose, float[] box) {
		Vector3f[] corners = new Vector3f[8];
		for (int i = 0; i < 8; i++) {
			corners[i] = pose.last().pose().transformPosition(box[(i & 1) == 0 ? 0 : 3] / 16.0F,
					box[(i & 2) == 0 ? 1 : 4] / 16.0F, box[(i & 4) == 0 ? 2 : 5] / 16.0F, new Vector3f());
		}
		return corners;
	}

	/** The player model's arm as the first-person draw poses it: the idle sway's roll, and an animation that moves and turns it. */
	private static List<ModelPart> armPoses(HumanoidArm side) {
		float right = side == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		ModelPart idle = new ModelPart(List.of(), Map.of());
		idle.setPos(-5.0F * right, 2.0F, 0.0F);
		idle.setRotation(0.0F, 0.0F, 0.1F * right);
		ModelPart animated = new ModelPart(List.of(), Map.of());
		animated.setPos(-6.5F * right, 3.5F, -2.0F);
		animated.setRotation(-1.9F, 0.7F * right, 0.4F * right);
		animated.xScale = animated.yScale = animated.zScale = 1.1F;
		return List.of(idle, animated);
	}

	private static List<PoseStack> armPlaces() {
		List<PoseStack> places = new ArrayList<>();
		for (int i = 0; i < 24; i++) {
			PoseStack place = new PoseStack();
			place.translate(0.35F - 0.03F * i, -0.4F + 0.02F * (i % 7), -0.45F - 0.05F * (i % 9));
			place.mulPose(Axis.YP.rotationDegrees(15.0F * i));
			place.mulPose(Axis.XP.rotationDegrees(-70.0F - 11.0F * i));
			place.mulPose(Axis.ZP.rotationDegrees(7.0F * i));
			places.add(place);
		}
		return places;
	}

	/** An arm layer that stands on vanilla's place for the arm must learn that the arm is drawn elsewhere. */
	private static void contextTellsThePlace(List<String> faults) {
		List<String> told = new ArrayList<>();
		HumanoidModel<LivingEntity> model = new HumanoidModel<>(LayerDefinition.create(
				HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot(), texture -> null) {
			@Override
			public void setupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
					float netHeadYaw, float headPitch) {
			}
		};
		Matrix4f place = armPlaces().get(3).last().pose();
		try (FirstPersonPostArmLayers.Registration registration = FirstPersonPostArmLayers.register(
				ResourceLocation.fromNamespaceAndPath("rotp_test", "arm_place"), 0, context -> told.add(
						context.placedElsewhere() + " " + context.poseStack().last().pose().equals(place, 0.0F)))) {
			PoseStack stack = new PoseStack();
			stack.last().pose().set(place);
			FirstPersonPostArmLayers.render(null, model, HumanoidArm.RIGHT, stack, null, 0, 0.0F);
			FirstPersonPostArmLayers.render(null, model, HumanoidArm.RIGHT, stack, null, 0, 0.0F, true);
		}
		check(faults, told.equals(List.of("false true", "true true")),
				"[context] vanilla's hand and an arm drawn elsewhere were told apart as " + told);
	}

	private static void sources(List<String> faults) throws IOException {
		String render = code("client/firstperson/FirstPersonRender.java");
		String hand = body(render, "public static void renderHand(");
		check(faults, hand.contains("rendererArmwear.visible = showsOuterSleeve(entity, handSide);"),
				"[sleeve] renderHand draws the skin's outer sleeve over the worn clothes, unlike vanilla's hand");
		String outer = body(render, "public static boolean showsOuterSleeve(");
		check(faults, outer.contains("if (clothes != null && !clothes.getClothingPiece(ClothesSlotType.CHEST).isEmpty()) { return false; }")
						&& outer.contains("player.isModelPartShown( handSide == HumanoidArm.LEFT ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)"),
				"[sleeve] the outer sleeve must give way to chest clothes and else follow the player's setting");
		String elsewhere = body(render, "public static void renderLayersOnArm(");
		check(faults, inOrder(elsewhere, "FirstPersonModelLayer.setupForFirstPersonRender(model, entity, partialTick);",
						"arm.visible = true;",
						"if (!FirstPersonModelLayer.isRipplesAnimPlaying(model)) { arm.xRot = 0.0F; }",
						"FirstPersonModelLayer.getArmOuter(playerModel, handSide).visible = showsOuterSleeve(entity, handSide);",
						"poseStack.pushPose();",
						"enterArmSpace(poseStack, arm, handSide);",
						"renderLayers(renderer, entity, poseStack, buffer, light, handSide, partialTick, true);",
						"poseStack.popPose();"),
				"[route] an arm drawn elsewhere must take the layers through the same first-person arm pose, undone first");
		check(faults, body(render, "public static void renderLayers(").contains(
						"renderLayers(renderer, entity, poseStack, buffer, light, handSide, partialTick, false);"),
				"[route] vanilla's own hand must keep telling the layers that it stands at its own place");

		check(faults, code("api/client/render/FirstPersonPostArmLayers.java").contains("public void renderOtherArm() {"
						+ " FirstPersonRender.renderHand(FirstPersonRender.getLivingRenderer(entity), entity, poseStack, buffer,"
						+ " packedLight, partialTick, handSide.getOpposite(), entity.isInvisible()); }"),
				"[other arm] an add-on that draws the user's other arm must get the whole arm, sleeve and layers included");

		String punch = code("impl/powers/hamon/client/HamonZoomPunchRenderer.java");
		String arm = body(punch, "private void renderArm(");
		check(faults, arm.contains("boolean firstPerson = playerOwner && owner == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();")
						&& arm.contains("!firstPerson || FirstPersonRender.showsOuterSleeve(entity.getOwner(), entity.getSide())")
						&& inOrder(arm, "model.renderToBuffer(", "if (firstPerson) {", "model.enterPlayerArm(poseStack, leftSide, slim);",
								"FirstPersonRender.renderLayersOnArm(entity.getOwner(), poseStack, buffer, packedLight, entity.getSide(), partialTick);",
								"poseStack.popPose();"),
				"[zoom punch] the user's own zoom punch must carry the worn sleeve and the other arm layers");
		check(faults, punch.contains("poseStack.translate(leftSide ? -1.0F / 16.0F : slim ? 0.0F : 1.0F / 16.0F, -8.0F / 16.0F, 0.0F);"),
				"[zoom punch] the layers must lie on the punch's own box, x -2 and y -10 from its pivot");
	}

	private static String code(String file) throws IOException {
		return Files.readString(MAIN.resolve(file)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "")
				.replaceAll("\\s+", " ");
	}

	private static String body(String code, String signature) {
		int start = code.indexOf(signature);
		if (start < 0) {
			return "";
		}
		int end = code.length();
		for (String next : List.of(" public static ", " private static ", " static ", " private void ")) {
			int found = code.indexOf(next, start + signature.length());
			end = found >= 0 ? Math.min(end, found) : end;
		}
		return code.substring(start, end);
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
}
