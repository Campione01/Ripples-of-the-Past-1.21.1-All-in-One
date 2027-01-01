package rotp.core.client.firstperson;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import rotp.core.api.client.render.FirstPersonPostArmLayers;
import rotp.core.api.client.render.ScopedHumanoidArmorVisibility;
import rotp.core.client.entityanim.IHumanoidAnimModel;
import rotp.core.client.entityrender.ModelPartWithName;
import rotp.core.client.entityrender.ModelWithExtraFeatures;
import rotp.core.client.entityrender.RipplesPlayerRenderState.RipplesRenderStateExtensionMixin;
import rotp.core.client.layer.GlovesLayer;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.compat.v1_21_4.renderstate.HumanoidRenderState;
import rotp.core.impl.powers.hamon.HamonZoomPunchState;
import rotp.core.impl.powers.hamon.client.HamonZoomPunchRenderer;
import rotp.core.item.GlovesItem;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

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
		// The strength of a glint is read on the render thread only.
		RenderSystem.initRenderThread();
		List<String> faults = new ArrayList<>();
		layersLieOnTheArm(faults);
		contextTellsThePlace(faults);
		skinTakesTheArmAsItWasDrawn(faults);
		noAnimationOnAPlacedArm(faults);
		hurtTintOnAPlacedArm(faults);
		try {
			laterLayersTakeTheArmAsItWasDrawn(faults);
			noAnimationOnTheOwnHand(faults);
			armourLeavesWithTheArm(faults);
			gloveOnAPlacedArm(faults);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("the test players could not be made", error);
		}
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
						context.placedElsewhere() + " " + context.poseStack().last().pose().equals(place, 0.0F)));
				FirstPersonPostArmLayers.Registration skin = FirstPersonPostArmLayers.registerOnSkin(
				ResourceLocation.fromNamespaceAndPath("rotp_test", "arm_skin"), 0, context -> told.add(
						"skin " + context.placedElsewhere()))) {
			PoseStack stack = new PoseStack();
			stack.last().pose().set(place);
			FirstPersonPostArmLayers.render(null, model, HumanoidArm.RIGHT, stack, null, 0, 0.0F);
			FirstPersonPostArmLayers.render(null, model, HumanoidArm.RIGHT, stack, null, 0, 0.0F, true, model.rightArm.storePose());
			FirstPersonPostArmLayers.renderOnSkin(null, model, HumanoidArm.RIGHT, stack, null, 0, 0.0F, true);
		}
		check(faults, told.equals(List.of("false true", "true true", "skin true")),
				"[context] vanilla's hand and an arm drawn elsewhere, and a layer that is the skin, were told apart as " + told);
	}

	/**
	 * A charged crossbow in the other hand turns the bare arm, and the sleeve drawn after the skin takes the pose the model has
	 * then: a layer that is the skin must lie on that arm and leave it as it was drawn.
	 */
	private static void skinTakesTheArmAsItWasDrawn(List<String> faults) {
		HumanoidModel<LivingEntity> model = new HumanoidModel<>(LayerDefinition.create(
				HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot(), texture -> null) {
			@Override
			public void setupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
					float netHeadYaw, float headPitch) {
				rightArm.setRotation(0.0F, 0.0F, 0.1F);
			}
		};
		model.rightArm.setRotation(0.0F, -0.6F, 0.05F);
		model.rightArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
		List<Vector3f> arm = new ArrayList<>();
		model.rightArm.render(new PoseStack(), new PlaceRecorder(arm), 0, OverlayTexture.NO_OVERLAY, -1);
		List<Vector3f> skin = new ArrayList<>();
		try (FirstPersonPostArmLayers.Registration registration = FirstPersonPostArmLayers.registerOnSkin(
				ResourceLocation.fromNamespaceAndPath("rotp_test", "arm_skin"), 0,
				context -> context.renderArm(new PlaceRecorder(skin)))) {
			FirstPersonPostArmLayers.renderOnSkin(null, model, HumanoidArm.RIGHT, new PoseStack(), null, 0, 0.0F, false);
		}
		check(faults, !arm.isEmpty() && skin.equals(arm), "[skin] a layer that is the skin lies at " + skin
				+ " and not on the arm as it was drawn, " + arm);
		check(faults, model.rightArm.yRot == -0.6F && model.rightArm.zRot == 0.05F
						&& model.rightArmPose == HumanoidModel.ArmPose.CROSSBOW_HOLD,
				"[skin] the sleeve after it finds the arm turned by " + model.rightArm.yRot + ", " + model.rightArm.zRot + " in the pose "
						+ model.rightArmPose);
	}

	/**
	 * What lies on the hand after the core's layers lies on the arm as it was drawn: one that a charged crossbow in the other hand
	 * turns, the ordinary bare hand to the bit, and the arm of an animation with its scale.
	 */
	private static void laterLayersTakeTheArmAsItWasDrawn(List<String> faults) throws ReflectiveOperationException {
		TestPlayer player = player(4);
		for (HumanoidArm side : HumanoidArm.values()) {
			for (HumanoidModel.ArmPose otherHand : List.of(HumanoidModel.ArmPose.EMPTY, HumanoidModel.ArmPose.CROSSBOW_HOLD)) {
				PlayerModel<AbstractClientPlayer> model = new PlayerModel<>(LayerDefinition.create(
						PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64).bakeRoot(), false);
				if (side == HumanoidArm.RIGHT) {
					model.leftArmPose = otherHand;
				}
				else {
					model.rightArmPose = otherHand;
				}
				model.setupAnim(player, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
				ModelPart arm = FirstPersonModelLayer.getArm(model, side);
				check(faults, (arm.yRot != 0.0F) == (otherHand == HumanoidModel.ArmPose.CROSSBOW_HOLD),
						"[later] a bare " + side + " arm is turned by " + arm.yRot + " beside " + otherHand);
				laterLayerLiesOnTheArm(faults, model, player, side, false, "a bare hand beside " + otherHand);
			}
		}
		ScaledAnimModel model = new ScaledAnimModel();
		model.jojo_ripples$setupHumanoidAnim(null);
		laterLayerLiesOnTheArm(faults, model, allocate(LocalPlayer.class), HumanoidArm.RIGHT, true, "an animation");
	}

	private static void laterLayerLiesOnTheArm(List<String> faults, HumanoidModel<?> model, LivingEntity entity, HumanoidArm side,
			boolean isAnimated, String what) throws ReflectiveOperationException {
		List<Vector3f> arm = new ArrayList<>();
		FirstPersonModelLayer.renderArmAndOuter(model, side, new PoseStack(), new PlaceRecorder(arm), 0, OverlayTexture.NO_OVERLAY, -1,
				isAnimated);
		TestRenderer renderer = allocate(TestRenderer.class);
		renderer.shown = model;
		// as most of the core's layers do
		renderer.layers = List.of((hand, pose, buffer, light, wearer, of, partialTick) ->
				FirstPersonModelLayer.setupForFirstPersonRender(model, wearer, partialTick));
		List<Vector3f> layer = new ArrayList<>();
		try (FirstPersonPostArmLayers.Registration registration = FirstPersonPostArmLayers.register(
				ResourceLocation.fromNamespaceAndPath("rotp_test", "later_layer"), 0,
				context -> context.renderArm(new PlaceRecorder(layer)))) {
			FirstPersonRender.renderLayers(renderer, entity, new PoseStack(), null, 0, side, 0.0F);
		}
		check(faults, !arm.isEmpty() && layer.equals(arm), "[later] on the " + side + " arm of " + what + " a layer after the core's lies at "
				+ layer + " and not on the arm as it was drawn, " + arm);
	}

	/** The arm that stands elsewhere is straight: an animation that plays on its owner's body must not bend the sleeve. */
	private static void noAnimationOnAPlacedArm(List<String> faults) {
		AnimModel model = new AnimModel();
		FirstPersonModelLayer.PlacedArm.drawing = true;
		try {
			// Without an owner: reading its animation would fail.
			FirstPersonModelLayer.setupRipplesFirstPersonAnim(model, null, 0.5F);
		}
		catch (NullPointerException read) {
			model.poses.add("read from the owner");
		}
		finally {
			FirstPersonModelLayer.PlacedArm.drawing = false;
		}
		check(faults, model.poses.equals(List.of("none")), "[placed arm] the layers of an arm drawn elsewhere took the pose " + model.poses);
	}

	/** Vanilla draws the player's own hand without the body's animations: a hand of ours with a glove on, and every layer, does as well. */
	private static void noAnimationOnTheOwnHand(List<String> faults) throws ReflectiveOperationException {
		AnimModel own = new AnimModel();
		try {
			// Not constructed: reading its animation would fail.
			FirstPersonModelLayer.setupRipplesFirstPersonAnim(own, allocate(LocalPlayer.class), 0.5F);
		}
		catch (NullPointerException read) {
			own.poses.add("read from the player");
		}
		check(faults, own.poses.equals(List.of("none")), "[own hand] the player's own hand took the pose " + own.poses);
	}

	/** A hurt owner's arm drawn elsewhere flashes red, and so do the layers over its skin, as they do on the body. */
	private static void hurtTintOnAPlacedArm(List<String> faults) {
		int hurt = OverlayTexture.pack(0, 3);
		List<Integer> overlays = new ArrayList<>();
		MultiBufferSource buffers = type -> new OverlayRecorder(overlays);
		RenderType skin = RenderType.entityTranslucent(ResourceLocation.withDefaultNamespace("textures/entity/zombie/zombie.png"));
		try {
			LivingEntity owner = allocate(ArmorStand.class);
			FirstPersonModelLayer.defaultRender(HumanoidArm.RIGHT, new PoseStack(), buffers, 0xF000F0, owner, stillModel(), skin,
					0.0F, 0xFFFFFFFF);
			List<Integer> hand = overlays.stream().distinct().toList();
			overlays.clear();
			Field overlay = FirstPersonModelLayer.PlacedArm.class.getDeclaredField("overlay");
			overlay.setAccessible(true);
			FirstPersonModelLayer.PlacedArm.drawing = true;
			try {
				overlay.setInt(null, hurt);
				FirstPersonModelLayer.defaultRender(HumanoidArm.RIGHT, new PoseStack(), buffers, 0xF000F0, owner, stillModel(), skin,
						0.0F, 0xFFFFFFFF);
			}
			finally {
				FirstPersonModelLayer.PlacedArm.drawing = false;
				overlay.setInt(null, OverlayTexture.NO_OVERLAY);
			}
			List<Integer> placed = overlays.stream().distinct().toList();
			check(faults, hand.equals(List.of(OverlayTexture.NO_OVERLAY)),
					"[hurt] vanilla's own hand must keep its layers untinted, as vanilla draws it, not " + hand);
			check(faults, placed.equals(List.of(hurt)), "[hurt] the layers over the skin of a hurt arm drawn elsewhere were drawn with "
					+ placed + " and not its hurt tint " + hurt);
		}
		catch (ReflectiveOperationException absent) {
			faults.add("[hurt] an arm drawn elsewhere has no way to hand its hurt tint to the layers over its skin: " + absent);
		}
	}

	/** In the order of a real render: the player renderer's event, the living renderer's, then the armour layer. */
	private static void armourLeavesWithTheArm(List<String> faults) throws ReflectiveOperationException {
		IEventBus game = BusBuilder.builder().build();
		game.register(ScopedHumanoidArmorVisibility.class);
		game.register(HamonZoomPunchRenderer.PunchingArmArmor.class);
		TestPlayer puncher = player(1);
		TestPlayer other = player(2);
		HamonZoomPunchState.add(puncher);
		check(faults, armourArms(game, puncher).equals("left"),
				"[armour] a zoom punching player's armour must leave out the arm that is out punching, not show "
						+ armourArms(game, puncher));
		check(faults, armourArms(game, other).equals("left right"), "[armour] another player's armour must stay whole");

		// A render that is called off never gets to its end.
		game.post(new RenderPlayerEvent.Pre(puncher, null, 0.0F, null, null, 0));
		game.post(new RenderLivingEvent.Pre<>(allocate(ArmorStand.class), null, 0.0F, null, null, 0));
		check(faults, shownArms(puncher).equals("left right"), "[armour] what one render hides must not last into the next one");

		HamonZoomPunchState.remove(puncher);
		check(faults, armourArms(game, puncher).equals("left right"), "[armour] the armour must be back with the arm");
	}

	private static String armourArms(IEventBus game, TestPlayer player) {
		game.post(new RenderPlayerEvent.Pre(player, null, 0.0F, null, null, 0));
		game.post(new RenderLivingEvent.Pre<>(player, null, 0.0F, null, null, 0));
		String shown = shownArms(player);
		game.post(new RenderLivingEvent.Post<>(player, null, 0.0F, null, null, 0));
		game.post(new RenderPlayerEvent.Post(player, null, 0.0F, null, null, 0));
		return shown;
	}

	private static String shownArms(LivingEntity wearer) {
		HumanoidModel<LivingEntity> armour = stillModel();
		ScopedHumanoidArmorVisibility.applyForArmorPiece(wearer, armour);
		String shown = ((armour.leftArm.visible ? "left " : "") + (armour.rightArm.visible ? "right" : "")).trim();
		ScopedHumanoidArmorVisibility.restoreAfterArmorPiece(armour);
		return shown;
	}

	/** The body's render hides the glove of an arm that is away; the arm itself, drawn later, must have it. */
	private static void gloveOnAPlacedArm(List<String> faults) throws ReflectiveOperationException {
		TestPlayer player = player(3);
		player.held = new ItemStack(allocate(TestGloves.class));
		PlayerModel<AbstractClientPlayer> body = new PlayerModel<>(LayerDefinition.create(
				PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64).bakeRoot(), false);
		GlovesLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> gloves = new GlovesLayer<>(new RenderLayerParent<>() {
			@Override
			public PlayerModel<AbstractClientPlayer> getModel() {
				return body;
			}

			@Override
			public ResourceLocation getTextureLocation(AbstractClientPlayer entity) {
				return null;
			}
		}, false);
		List<Integer> vertices = new ArrayList<>();
		MultiBufferSource buffers = type -> new OverlayRecorder(vertices);
		gloves.render(new PoseStack(), buffers, 0, player, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
		int whole = vertices.size();
		// as a clip leaves the arm, which the core lays on the body's model after setupAnim
		body.rightArm.xRot = 1.0F;
		gloves.render(new PoseStack(), buffers, 0, player, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
		Field worn = GlovesLayer.class.getDeclaredField("glovesModel");
		worn.setAccessible(true);
		PlayerModel<?> glove = (PlayerModel<?>) worn.get(gloves);
		check(faults, glove.rightArm.xRot == 1.0F && glove.rightSleeve.xRot == 1.0F,
				"[glove] the glove must lie on the arm as it is drawn: " + glove.rightArm.xRot + ", " + glove.rightSleeve.xRot);
		body.rightArm.visible = false;
		vertices.clear();
		gloves.render(new PoseStack(), buffers, 0, player, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
		int oneArmed = vertices.size();
		vertices.clear();
		gloves.renderHandFirstPerson(HumanoidArm.RIGHT, new PoseStack(), buffers, 0, player, null, 0.0F);
		check(faults, whole - oneArmed == 48, "[glove] the body must leave out the glove of the arm that is away: " + whole + ", " + oneArmed);
		check(faults, vertices.size() == 48, "[glove] an arm drawn away from the body lost its glove: " + vertices.size() + " vertices");

		List<RenderType> drawn = new ArrayList<>();
		MultiBufferSource standBuffers = AlphaMultiBufferSource.wrap(type -> {
			drawn.add(type);
			return new OverlayRecorder(vertices);
		}, 0.75F);
		standBuffers.getBuffer(ModRenderTypes.standTranslucent(ResourceLocation.fromNamespaceAndPath("smoke", "textures/arm.png")));
		ModRenderTypes.drawLayersOver(AlphaMultiBufferSource.lastTypeOf(standBuffers), () ->
				gloves.renderHandFirstPerson(HumanoidArm.RIGHT, new PoseStack(), standBuffers, 0, player, null, 0.0F));
		check(faults, drawn.size() == 2 && drawn.get(1).getClass() == drawn.get(0).getClass(),
				"[glove] on an arm in the Stand queue the glove must fade there with the arm, not be drawn as " + drawn);
		glintOnAGlove(faults, player, gloves);
	}

	/** A glint shows only at the exact depth of the glove: beside it with the same view offset, or in the Stand queue after it. */
	private static void glintOnAGlove(List<String> faults, TestPlayer player,
			GlovesLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> gloves) throws ReflectiveOperationException {
		((TestGloves) player.held.getItem()).enchanted = true;
		List<RenderType> drawn = new ArrayList<>();
		MultiBufferSource buffers = type -> {
			drawn.add(type);
			return new OverlayRecorder(new ArrayList<>());
		};
		gloves.render(new PoseStack(), buffers, 0, player, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
		gloves.renderHandFirstPerson(HumanoidArm.RIGHT, new PoseStack(), buffers, 0, player, null, 0.0F);
		check(faults, drawn.size() == 4 && drawn.stream().filter(RenderType.armorEntityGlint()::equals).count() == 2
						&& drawn.stream().allMatch(type -> type.toString().contains("view_offset_z_layering")),
				"[glint] on the body and on the hand an enchanted glove needs the armour glint, which has its view offset: " + drawn);

		// As the game's buffer source has it: types without a buffer of their own share one, and the next type ends the last.
		drawn.clear();
		List<Integer> written = new ArrayList<>();
		List<Integer> light = new ArrayList<>();
		MultiBufferSource standBuffers = AlphaMultiBufferSource.wrap(type -> {
			drawn.add(type);
			int buffer = drawn.size();
			return new OverlayRecorder(new ArrayList<>()) {
				@Override
				public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
						float normalX, float normalY, float normalZ) {
					check(faults, buffer == drawn.size(), "[glint] the glove was written into a buffer that had ended");
					written.add(buffer);
					light.add(color & 0xFF);
				}
			};
		}, 0.75F);
		standBuffers.getBuffer(ModRenderTypes.standTranslucent(ResourceLocation.fromNamespaceAndPath("smoke", "textures/arm.png")));
		ModRenderTypes.drawLayersOver(AlphaMultiBufferSource.lastTypeOf(standBuffers), () ->
				gloves.renderHandFirstPerson(HumanoidArm.RIGHT, new PoseStack(), standBuffers, 0, player, null, 0.0F));
		check(faults, drawn.size() == 3 && drawn.stream().map(Object::getClass).distinct().count() == 1
						&& queued(drawn.get(1), "groupKey") == queued(drawn.get(2), "groupKey")
						&& (int) queued(drawn.get(1), "emissionOrder") < (int) queued(drawn.get(2), "emissionOrder")
						&& drawn.get(2).toString().contains("armor_entity_glint"),
				"[glint] on an arm in the Stand queue the glint must follow the glove there: " + drawn);
		check(faults, written.size() == 96 && written.get(47) == 2 && written.get(48) == 3
						&& Math.abs(Math.pow(light.get(95) / 255.0, 2.0) - 0.75) < 0.01,
				"[glint] the glint must cover the glove and fade as the arm does: " + written.size() + " vertices, light " + light.getLast());
	}

	private static Object queued(RenderType type, String field) throws ReflectiveOperationException {
		Field queued = type.getClass().getDeclaredField(field);
		queued.setAccessible(true);
		return queued.get(type);
	}

	private static TestPlayer player(int id) throws ReflectiveOperationException {
		TestPlayer player = allocate(TestPlayer.class);
		player.setId(id);
		player.setUUID(new UUID(0L, id));
		player.held = ItemStack.EMPTY;
		player.world = allocate(TestLevel.class);
		return player;
	}

	/** A player as the renderers ask him, without a world to put him in. */
	private static final class TestPlayer extends RemotePlayer {
		private ItemStack held;
		private Level world;

		private TestPlayer() {
			super(null, null);
		}

		@Override
		public Level level() {
			return world;
		}

		@Override
		public HumanoidArm getMainArm() {
			return HumanoidArm.RIGHT;
		}

		@Override
		public ItemStack getItemBySlot(EquipmentSlot slot) {
			return slot == EquipmentSlot.MAINHAND ? held : ItemStack.EMPTY;
		}

		@Override
		public boolean isVisuallySwimming() {
			return false;
		}

		@Override
		public boolean isUsingItem() {
			return false;
		}

		@Override
		public boolean isCrouching() {
			return false;
		}
	}

	private static final class TestLevel extends ClientLevel {
		private TestLevel() {
			super(null, null, null, null, 0, 0, null, null, false, 0L);
		}

		@Override
		public long getGameTime() {
			return 0L;
		}
	}

	private static final class TestGloves extends GlovesItem {
		private boolean enchanted;

		private TestGloves() {
			super(new Properties());
		}

		@Override
		public boolean isFoil(ItemStack stack) {
			return enchanted;
		}

		@Override
		public DataComponentMap components() {
			return DataComponentMap.EMPTY;
		}
	}

	private static HumanoidModel<LivingEntity> stillModel() {
		return new HumanoidModel<>(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot(),
				texture -> null) {
			@Override
			public void setupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
					float netHeadYaw, float headPitch) {
			}
		};
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return (T) unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type);
	}

	private static class OverlayRecorder implements VertexConsumer {
		private final List<Integer> overlays;

		private OverlayRecorder(List<Integer> overlays) {
			this.overlays = overlays;
		}

		@Override
		public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
				float normalX, float normalY, float normalZ) {
			overlays.add(packedOverlay);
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

	private static final class PlaceRecorder extends OverlayRecorder {
		private final List<Vector3f> places;

		private PlaceRecorder(List<Vector3f> places) {
			super(new ArrayList<>());
			this.places = places;
		}

		@Override
		public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
				float normalX, float normalY, float normalZ) {
			places.add(new Vector3f(x, y, z));
		}
	}

	private static final class AnimModel extends HumanoidModel<LivingEntity> implements IHumanoidAnimModel {
		private final List<String> poses = new ArrayList<>();

		private AnimModel() {
			super(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot(), texture -> null);
		}

		@Override
		public void jojo_ripples$setupHumanoidAnim(HumanoidRenderState renderState) {
			poses.add(((RipplesRenderStateExtensionMixin) renderState).get().entityAction.pose == null ? "none" : "playing");
		}

		@Override
		public boolean jojo_rippes$isPlayingAnimation() {
			return false;
		}
	}

	/** Plays an animation that moves, turns and grows the arm. */
	private static final class ScaledAnimModel extends HumanoidModel<LivingEntity>
			implements IHumanoidAnimModel, Model_1_21_2plus, ModelWithExtraFeatures {
		private ScaledAnimModel() {
			super(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot(), texture -> null);
		}

		@Override
		public void setupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
				float headPitch) {
		}

		@Override
		public void jojo_ripples$setupHumanoidAnim(HumanoidRenderState renderState) {
			rightArm.setPos(-6.5F, 3.5F, -2.0F);
			rightArm.setRotation(-1.9F, 0.7F, 0.4F);
			rightArm.xScale = rightArm.yScale = rightArm.zScale = 1.1F;
		}

		@Override
		public boolean jojo_rippes$isPlayingAnimation() {
			return true;
		}

		@Override
		public List<ModelPart> jojo_ripples$allParts() {
			return List.of(rightArm);
		}

		@Override
		public void jojo_ripples$initRoot(ModelPart root) {
			throw new UnsupportedOperationException();
		}

		@Override
		public ModelPart jojo_ripples$root() {
			throw new UnsupportedOperationException();
		}

		@Override
		public Optional<ModelPart> jojo_ripples$getAnyDescendantWithName(String name) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Collection<ModelPart> jojo_ripples$lazyInitHiddenParts() {
			throw new UnsupportedOperationException();
		}

		@Override
		public Collection<ModelPart> jojo_ripples$getInitiallyHidden() {
			return null;
		}

		@Override
		public ModelPartWithName[] jojo_ripples$getPathToModelPart(String modelPartName) {
			throw new UnsupportedOperationException();
		}
	}

	/** Not constructed: a renderer as the arm layers ask it. */
	@SuppressWarnings({"rawtypes", "unchecked"})
	private static final class TestRenderer extends LivingEntityRenderer implements FirstPersonLayersAccess {
		private HumanoidModel<?> shown;
		private List<FirstPersonModelLayer> layers;

		private TestRenderer() {
			super(null, null, 0.0F);
		}

		@Override
		public EntityModel getModel() {
			return shown;
		}

		@Override
		public ResourceLocation getTextureLocation(Entity entity) {
			return null;
		}

		@Override
		public List<FirstPersonModelLayer> jojo_ripples$firstPersonHandLayers() {
			return layers;
		}
	}

	private static void sources(List<String> faults) throws IOException {
		String render = code("client/firstperson/FirstPersonRender.java");
		String hand = body(render, "public static void renderHand(");
		check(faults, hand.contains("rendererArmwear.visible = showsOuterSleeve(entity, handSide);"),
				"[sleeve] renderHand draws the skin's outer sleeve over the worn clothes, unlike vanilla's hand");
		String outer = body(render, "public static boolean showsOuterSleeve(");
		check(faults, outer.contains("return BodyPartLayers.showsOuterLayer(entity, BodyPartLayers.Part.arm(handSide), true);"),
				"[sleeve] the outer sleeve must give way to the chest clothes his own first-person arm is drawn in, and else"
						+ " follow the player's setting");
		check(faults, body(render, "HumanoidArm handSide, float partialTick, int overlay, int color) {").contains(
						"renderLayersOnArm(entity, poseStack, buffer, light, handSide, partialTick, overlay, color, false);"),
				"[route] an arm drawn elsewhere is seen as the body is, unless its renderer says it is his own first-person arm");
		String elsewhere = body(render, "HumanoidArm handSide, float partialTick, int overlay, int color, boolean firstPerson) {");
		check(faults, inOrder(elsewhere, "poseStack.pushPose();", "FirstPersonModelLayer.PlacedArm.drawing = true;",
						"FirstPersonModelLayer.PlacedArm.overlay = overlay;", "try {",
						"FirstPersonModelLayer.setupForFirstPersonRender(model, entity, partialTick);",
						"arm.visible = true;", "arm.xRot = 0.0F;",
						"FirstPersonModelLayer.getArmOuter(playerModel, handSide).visible"
								+ " = BodyPartLayers.showsOuterLayer(entity, BodyPartLayers.Part.arm(handSide), firstPerson);",
						"enterArmSpace(poseStack, arm, handSide);", "PartPose armPose = arm.storePose();",
						"renderLayers(renderer, entity, poseStack, buffer, light, handSide, partialTick, () -> {",
						"poseStack.pushPose();", "arm.loadPose(armPose);", "arm.translateAndRotate(poseStack);",
						"BodyPartClothes.render(entity, BodyPartLayers.Part.arm(handSide), poseStack, buffer, light, overlay, color,"
								+ " firstPerson);",
						"poseStack.popPose();", "finally { FirstPersonModelLayer.PlacedArm.drawing = false;"
								+ " FirstPersonModelLayer.PlacedArm.overlay = OverlayTexture.NO_OVERLAY; poseStack.popPose(); }"),
				"[route] an arm drawn elsewhere must take the layers through the same first-person arm pose, undone first");
		check(faults, render.contains("if (placedSleeve != null && layer instanceof HumanoidClothesLayer) { placedSleeve.run(); }"
						+ " else { layer.renderHandFirstPerson(handSide, poseStack, buffer, light, entity, renderer, partialTick); }")
						&& render.contains("partialTick, placedSleeve != null); }"),
				"[route] the sleeve of an arm drawn elsewhere must be drawn in the clothes layer's turn");
		check(faults, inOrder(body(render, "private static void renderLayers("), "FirstPersonPostArmLayers.renderOnSkin(",
						"for (FirstPersonModelLayer layer", "FirstPersonPostArmLayers.render("),
				"[route] a changed skin must come before the clothes and whatever else lies on the skin");
		check(faults, body(render, "public static void renderLayers(").contains(
						"renderLayers(renderer, entity, poseStack, buffer, light, handSide, partialTick, null);"),
				"[route] vanilla's own hand must keep telling the layers that it stands at its own place");
		check(faults, inOrder(code("mixin/client/firstperson/PlayerRendererMixin.java"),
						"FirstPersonModelLayer.setupRipplesFirstPersonAnim(getModel(), player, ClientUtil.partialTick(player));",
						"FirstPersonRender.renderLayers(this, player, poseStack, buffer, combinedLight, side, ClientUtil.partialTick(player));"),
				"[route] the layers on vanilla's hand must not take the pose of the body's last frame");

		check(faults, code("api/client/render/FirstPersonPostArmLayers.java").contains("public void renderOtherArm() {"
						+ " FirstPersonRender.renderHand(FirstPersonRender.getLivingRenderer(entity), entity, poseStack, buffer,"
						+ " packedLight, partialTick, handSide.getOpposite(), entity.isInvisible()); }"),
				"[other arm] an add-on that draws the user's other arm must get the whole arm, sleeve and layers included");

		String punch = code("impl/powers/hamon/client/HamonZoomPunchRenderer.java");
		String arm = body(punch, "private void renderArm(");
		check(faults, arm.contains("playerOwner && BodyPartLayers.showsOuterLayer(entity.getOwner(), part)")
						&& arm.contains("BodyPartLayers.Part part = BodyPartLayers.Part.arm(entity.getSide());")
						&& inOrder(arm, "model.renderToBuffer(", "if (playerOwner) {", "model.enterPlayerArm(poseStack, leftSide, slim);",
								"BodyPartLayers.render(entity.getOwner(), part, poseStack, buffer, packedLight, OverlayTexture.NO_OVERLAY,"
										+ " 0xFFFFFFFF, partialTick);",
								"poseStack.popPose();") && !arm.contains("getCameraType()"),
				"[zoom punch] a player's zoom punch must carry the worn sleeve and the other arm layers in every view");
		check(faults, punch.contains("poseStack.translate(leftSide ? -1.0F / 16.0F : slim ? 0.0F : 1.0F / 16.0F, -8.0F / 16.0F, 0.0F);"),
				"[zoom punch] the layers must lie on the punch's own box, x -2 and y -10 from its pivot");
		check(faults, punch.contains("@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)")
						&& punch.contains("@SubscribeEvent public static void hideArmorOnThePunchingArm(RenderPlayerEvent.Pre event) {"
								+ " Player player = event.getEntity(); if (HamonZoomPunchState.isUsingZoomPunch(player)) {"
								+ " ScopedHumanoidArmorVisibility.hidePartsForCurrentRender(player, player.getMainArm() == HumanoidArm.LEFT"
								+ " ? ScopedHumanoidArmorVisibility.Part.LEFT_ARM : ScopedHumanoidArmorVisibility.Part.RIGHT_ARM); } }")
						&& code("mixin/client/v1_21_1_modelanim/player/PlayerRendererMixin.java").contains(
								"if (player.getMainArm() == HumanoidArm.LEFT) { arm = model.leftArm; sleeve = model.leftSleeve; }"),
				"[zoom punch] the armour on the body's punching arm must leave with the arm, which the player renderer hides");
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
