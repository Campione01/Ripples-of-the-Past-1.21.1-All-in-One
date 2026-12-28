package rotp.core.client.entityanim;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.core.client.entityanim.gecko.ParseGeckoAnims;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.client.entityrender.parsemodel.gecko.GeckoModelFormat;

import net.minecraft.client.model.geom.ModelPart;

/**
 * G10, on the real rigs and clips through the real clip player: an arms-only Stand's shoulders stay at their height whatever the clip's
 * trunk does. Written as they are, the clips made for the whole body carry them off, which is what the player saw. Not the drawn game.
 */
public final class ArmsOnlyTrunkSmokeTest {
	private static final String[] CHAIN = { "stand_pos", "body_rot", "body", "torso", "torso_bend", "right_arm_xrot", "right_arm" };
	private static final float MOST_HEIGHT_OFF = 0.03F;

	private ArmsOnlyTrunkSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		KeyframesMolangEngine.init();
		Path root = Path.of(System.getProperty("user.dir"));
		// the clips that carried the arms furthest: the fault's size as written, in blocks of the model at scale 1
		check(root, "star_platinum", "barrage", 0.2F);
		check(root, "crazy_diamond", "barrage", 0.03F);
		check(root, "crazy_diamond", "heavy_punch", 0.1F);
		check(root, "gold_experience", "heavy_punch", 0.3F);
		theUsersOwnPoseIsCopied(root);
		System.out.println("Arms-only trunk smoke test passed: shoulders keep their height under the rule on 4 full-body clips");
	}

	private static void check(Path root, String stand, String clipName, float heightOffAsWritten) {
		String assets = "src/main/resources/assets/jojo_ripples/stand_skins/" + stand + "/assets/jojo_ripples/";
		JsonObject clip = read(root.resolve(assets + "animations/" + stand + ".animation.json"))
				.getAsJsonObject("animations").getAsJsonObject(clipName);
		JsonObject geo = read(root.resolve(assets + "geo/" + stand + ".geo.json"));
		RotpAnimDefinition anim = ParseGeckoAnims.parseAnim(clip);
		float end = clip.get("animation_length").getAsFloat();
		float rest = shoulderHeight(geo, null);
		float written = 0;
		float ruled = 0;
		for (float time = 0; time <= end; time += 0.02F) {
			AnimFramePose pose = anim.calcAnimPose(AnimMolangVariables.set(0, 0, 0), null, time, 1, new AnimFramePose(), new Vector3f());
			written = Math.max(written, Math.abs(shoulderHeight(geo, pose) - rest));
			for (String bone : ArmsOnlyTrunk.BONES) {
				ModelPartFrame trunk = pose.getIfPresent(bone);
				if (trunk != null) {
					ArmsOnlyTrunk.keepOnlyTheTurn(trunk.positionOffset, trunk.rotationOffset);
				}
			}
			ruled = Math.max(ruled, Math.abs(shoulderHeight(geo, pose) - rest));
		}
		String what = stand + "'s " + clipName;
		if (written < heightOffAsWritten) {
			throw new AssertionError("Fixture: " + what + " as written moves the shoulder only " + written + ", expected at least " + heightOffAsWritten);
		}
		if (ruled > MOST_HEIGHT_OFF) {
			throw new AssertionError(what + " moves an arms-only Stand's shoulder " + ruled + " blocks off its height under the trunk rule");
		}
	}

	/*
	 * R775 review N5: an arms-only Stand repairing, uncrafting or blocking takes its user's head, arm and leg turns
	 * (1.16 CopyBipedUserPose), read from the user's renderer model; that model is shared by all players of its type, so
	 * with another such player drawn after the user the Stand's arms took that player's.
	 */
	private static void theUsersOwnPoseIsCopied(Path root) {
		UserBipedPoses.forget();
		ModelPart[] parts = new ModelPart[UserBipedPoses.BONES.length];
		for (int i = 0; i < parts.length; i++) {
			parts[i] = new ModelPart(java.util.List.of(), java.util.Map.of());
		}
		UserBipedPoses.beforeEntities();
		turn(parts, 0.1F);
		UserBipedPoses.store(7, parts[0], parts[1], parts[2], parts[3], parts[4]);
		turn(parts, -0.6F);
		UserBipedPoses.store(8, parts[0], parts[1], parts[2], parts[3], parts[4]);
		UserBipedPoses.beforeEntities();
		AnimFramePose pose = new AnimFramePose();
		if (!UserBipedPoses.copy(7, pose)) {
			throw new AssertionError("a user drawn in the last frame has no pose to copy");
		}
		for (int i = 0; i < parts.length; i++) {
			Vector3f turn = pose.getIfPresent(UserBipedPoses.BONES[i]).rotationOffset;
			if (Math.abs(turn.x - 0.1F * (i + 1)) > 1.0E-6F || Math.abs(turn.y + 0.1F * (i + 1)) > 1.0E-6F
					|| Math.abs(turn.z - 0.05F * (i + 1)) > 1.0E-6F) {
				throw new AssertionError("the Stand takes the " + UserBipedPoses.BONES[i] + " of the player drawn last, " + turn
						+ ", not its user's");
			}
		}
		UserBipedPoses.entitiesDrawn();
		turn(parts, 0.9F);
		UserBipedPoses.store(7, parts[0], parts[1], parts[2], parts[3], parts[4]);
		UserBipedPoses.copy(7, pose);
		if (Math.abs(pose.getIfPresent("head").rotationOffset.x - 0.1F) > 1.0E-6F) {
			throw new AssertionError("the user drawn in the inventory screen after the world gives the Stand the screen's pose");
		}
		try {
			java.lang.reflect.Method afterPlayer = UserBipedPoses.class.getMethod("afterPlayer",
					net.neoforged.neoforge.client.event.RenderPlayerEvent.Post.class);
			if (!afterPlayer.isAnnotationPresent(net.neoforged.bus.api.SubscribeEvent.class)
					|| !UserBipedPoses.class.isAnnotationPresent(net.neoforged.fml.common.EventBusSubscriber.class)) {
				throw new AssertionError("the players' drawn turns are not taken as they are drawn");
			}
		}
		catch (NoSuchMethodException e) {
			throw new AssertionError("the players' drawn turns are not taken after each is drawn", e);
		}
		UserBipedPoses.beforeEntities();
		if (UserBipedPoses.copy(7, new AnimFramePose())) {
			throw new AssertionError("a user not drawn for two frames (first person, out of view) still has a pose to copy");
		}
		String calc = readText(root.resolve("src/main/java/rotp/core/client/entityanim/PreFrameEntityAnimCalc.java"));
		if (!calc.contains("UserBipedPoses.beforeEntities();") || !calc.contains("if (UserBipedPoses.copy(user.getId(), pose)) {")) {
			throw new AssertionError("the frame and the arms-only copy must go through the user's own drawn pose");
		}
		UserBipedPoses.forget();
	}

	private static void turn(ModelPart[] parts, float scale) {
		for (int i = 0; i < parts.length; i++) {
			parts[i].xRot = scale * (i + 1);
			parts[i].yRot = -scale * (i + 1);
			parts[i].zRot = scale * 0.5F * (i + 1);
		}
	}

	private static String readText(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new AssertionError("Could not read " + path, e);
		}
	}

	private static float shoulderHeight(JsonObject geo, AnimFramePose pose) {
		ModelPart part = GeckoModelFormat.parseGeckoModel(geo).bakeRoot();
		PoseStack stack = new PoseStack();
		for (String bone : CHAIN) {
			part = part.getChild(bone);
			if (pose != null) {
				ModelPartFrame frame = pose.getIfPresent(bone);
				if (frame != null) {
					frame.apply(part);
				}
			}
			part.translateAndRotate(stack);
		}
		Matrix4f matrix = stack.last().pose();
		return matrix.transformPosition(new Vector3f()).y;
	}

	private static JsonObject read(Path path) {
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
		catch (IOException e) {
			throw new AssertionError("Could not read " + path, e);
		}
	}
}
