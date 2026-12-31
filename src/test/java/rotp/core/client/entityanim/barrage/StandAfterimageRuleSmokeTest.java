package rotp.core.client.entityanim.barrage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.client.entityanim.ArmsOnlyTrunk;
import rotp.core.client.entityanim.PreFrameEntityAnimCalc.LivingAnimState;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.gecko.ParseGeckoAnims;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityrender.NamedModelParts;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel.ModelFormat;
import rotp.core.client.entityrender.stand.ArmsGlide;
import rotp.core.client.entityrender.stand.ArmsModePlace;
import rotp.core.client.entityrender.stand.GuardInView;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.BarrageAfterimageStyle;
import rotp.core.config.client.ClientModSettings;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;

/**
 * Every melee humanoid Stand with a barrage draws afterimages of its own arm. The rigs and clips go through the production
 * parsers, the same ones for the core's skins and the add-on tree's (skipped when the tree is not there). What this cannot
 * see is the picture: that stays with the in-game pass.
 */
public final class StandAfterimageRuleSmokeTest {
	private static final Path CORE_ASSETS = Path.of("src/main/resources/assets");
	private static final String CORE_NS = "jojo_ripples";
	private static final float EPS = 1.0E-3F;

	/**
	 * Skin, module and clip its barrage plays (null for stand_default's), and the swing that clip names (null when it names
	 * none: the barrage then draws AfterimageRule.DEFAULT_SWING, with stand_default's arms if the clip strikes with none).
	 */
	private record Row(String module, String skin, String stand, String clip, String swing) {}

	private static Row row(String module, String skin, String stand, String swing) {
		return new Row(module, skin, stand, "barrage", swing);
	}

	private static final Row[] SKINS = {
			row(null, "jojo_ripples:star_platinum", "jojo_ripples:star_platinum", "TWO_HANDED"),
			row(null, "jojo_ripples:the_world", "jojo_ripples:the_world", "TWO_HANDED"),
			row(null, "jojo_ripples:crazy_diamond", "jojo_ripples:crazy_diamond", "TWO_HANDED"),
			row(null, "jojo_ripples:gold_experience", "jojo_ripples:gold_experience", "TWO_HANDED"),
			new Row(null, "jojo_ripples:silver_chariot", "jojo_ripples:silver_chariot", "melee_barrage", "ONE_HANDED_MAIN"),
			row("rotp-c-moon", "rotp_cm:cmoon", "rotp_cm:cmoon", "TWO_HANDED"),
			row("rotp-c-moon", "rotp_cm:cmoon_classic", "rotp_cm:cmoon", "TWO_HANDED"),
			row("rotp-civil-war", "rotp_civilwar:civilwar", "rotp_civilwar:civilwar", "TWO_HANDED"),
			row("rotp-cmoon-reimagined", "cmoon_rm:cmoon", "cmoon_rm:cmoon", "TWO_HANDED"),
			row("rotp-cream", "rotp_cream:cream", "rotp_cream:cream", "TWO_HANDED"),
			row("rotp-d4c", "rotp_d4c:d4c", "rotp_d4c:d4c", "TWO_HANDED"),
			row("rotp-dark-blue-moon", "darkbluemoon:dark_blue_moon", "darkbluemoon:dark_blue_moon", "TWO_HANDED"),
			row("rotp-diegos-the-world", "rotp_theworld:the_world", "rotp_theworld:the_world", "TWO_HANDED"),
			row("rotp-diver-down", "rotp_dd:diver_down", "rotp_dd:diver_down", "TWO_HANDED"),
			row("rotp-echoes", "rotp_echoes:echoes_act3", "rotp_echoes:echoes_act3", "TWO_HANDED"),
			row("rotp-gold-experience-requiem", "geraddon:ger_stand", "geraddon:ger_stand", "TWO_HANDED"),
			row("rotp-grateful-dead", "rotp_nextalbum:the_grateful_dead", "rotp_nextalbum:the_grateful_dead", "GRATEFUL_DEAD_RIGHT_HAND"),
			row("rotp-green-day", "rotp_zgd:green_day", "rotp_zgd:green_day", "TWO_HANDED"),
			row("rotp-guanggun", "guanggun:guanggun", "guanggun:guanggun", null),
			row("rotp-heavens-door", "rotp_hd:heavens_door", "rotp_hd:heavens_door", "TWO_HANDED"),
			row("rotp-highway-star", "highwaystar:highway_star", "highwaystar:highway_star", "TWO_HANDED"),
			row("rotp-jumping-jack-flash", "jumping_jack_flash:jumping_jack_flash", "jumping_jack_flash:jumping_jack_flash", "TWO_HANDED"),
			row("rotp-killer-queen", "rotp_zkq:killer_queen", "rotp_zkq:killer_queen", "TWO_HANDED"),
			row("rotp-killer-queen-lion", "rotp_zkq8:killer_queen", "rotp_zkq8:killer_queen", "TWO_HANDED"),
			row("rotp-king-crimson", "rotp_kingcrimson:kingcrimson", "rotp_kingcrimson:kingcrimson", "TWO_HANDED"),
			row("rotp-kiss", "kiss:kiss", "kiss:kiss", "TWO_HANDED"),
			new Row("rotp-kraft-work", "rotp_kraft_work:kraft_work", "rotp_kraft_work:kraft_work", null, "TWO_HANDED"),
			row("rotp-little-feet", "rotp_littlefeet:little_feet", "rotp_littlefeet:little_feet", "TWO_HANDED"),
			row("rotp-made-in-heaven", "rotp_mih:made_in_heaven", "rotp_mih:made_in_heaven", "TWO_HANDED"),
			row("rotp-nut-king-call", "nutkingcall:nut_king_call", "nutkingcall:nut_king_call", "TWO_HANDED"),
			row("rotp-ova-the-world", "rotp_ova_addon:the_world_ova", "rotp_ova_addon:the_world_ova", "TWO_HANDED"),
			row("rotp-planet-waves", "rotp_pw:pw", "rotp_pw:pw", "TWO_HANDED"),
			row("rotp-purple-haze", "rotp_ph:purple_haze", "rotp_ph:purple_haze", "TWO_HANDED"),
			row("rotp-shadow-the-world", "rotp_shadowtheworld:shadowtheworld", "rotp_shadowtheworld:shadowtheworld", "TWO_HANDED"),
			new Row("rotp-silver-chariot-requiem", "rotp_nextalbum:silver_chariot_requiem", "rotp_nextalbum:silver_chariot_requiem", "chariot_requiem_barrage", "TWO_HANDED"),
			row("rotp-soft-and-wet", "rotp_sw:soft_and_wet", "rotp_sw:soft_and_wet", "TWO_HANDED"),
			row("rotp-speed-king", "speedking:speedking_stand", "speedking:speedking_stand", "TWO_HANDED"),
			row("rotp-spice-girl", "rotp_sg:spice_girl", "rotp_sg:spice_girl", "TWO_HANDED"),
			row("rotp-sticky-fingers", "rotp_stfn:sticky_fingers", "rotp_stfn:sticky_fingers", "TWO_HANDED"),
			row("rotp-stone-free", "rotp_stone_free:stone_free", "rotp_stone_free:stone_free", "TWO_HANDED"),
			row("rotp-the-hand", "rotp_the_hand:the_hand", "rotp_the_hand:the_hand", "TWO_HANDED"),
			new Row("rotp-tusk", "rotp_t:tusk_act_4", "rotp_t:tusk_act_4", "tusk_barrage", "TWO_HANDED"),
			row("rotp-weather-report", "rotp_wr:weather_report", "rotp_wr:weather_report", "TWO_HANDED"),
			row("rotp-whitesnake", "rotp_whitesnake:whitesnake", "rotp_whitesnake:whitesnake", "TWO_HANDED"),
	};
	private static final int SKIN_COUNT = 44;
	private static final int LARGE_RIG = 80;

	private static final Set<String> SWINGS = Set.of("TWO_HANDED", "ONE_HANDED_MAIN", "GRAB_RIGHT", "GRATEFUL_DEAD_RIGHT_HAND");

	private StandAfterimageRuleSmokeTest() {}

	public static void main(String[] args) throws IOException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		KeyframesMolangEngine.init();
		verifyOnlyTheArmIsDrawnWhereItStands();
		verifyAPoseTouchesTheArmsBonesAlone();
		verifyHiddenBonesShowOnlyWhileKeyed();
		verifyStrokeTimingComesFromTheClip();
		verifySwingRule();
		verifyWiring();
		verifyClassicStyleKeepsTheClipsArm();
		verifySkinTable(args.length > 0 ? Path.of(args[0]) : null);
		verifyArmsModePlace(args.length > 0 ? Path.of(args[0]) : null);
		verifyArmsModeGuard(args.length > 0 ? Path.of(args[0]) : null);
		verifyTheBlowStays();
		verifyTheBlowsFollowTheLook(args.length > 0 ? Path.of(args[0]) : null);
		verifyTheBarrageStays(args.length > 0 ? Path.of(args[0]) : null);
		System.out.println("Stand afterimage rule checks passed; the picture itself is for the in-game pass");
	}

	// ---- the arm draws itself alone, in the place the whole model would draw it

	private static ModelPart rig() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition body = root.addOrReplaceChild("body", cube(), PartPose.offsetAndRotation(0, 12, 0, 0.1F, 0.2F, 0));
		PartDefinition torso = body.addOrReplaceChild("torso", cube(), PartPose.offset(0, -6, 0));
		PartDefinition xrot = torso.addOrReplaceChild("right_arm_xrot", CubeListBuilder.create(), PartPose.offsetAndRotation(-5, -4, 0, 0.3F, 0, 0));
		PartDefinition arm = xrot.addOrReplaceChild("right_arm", cube(), PartPose.offset(-1, 0, 0));
		PartDefinition bend = arm.addOrReplaceChild("right_arm_bend", cube(), PartPose.offset(0, 6, 0));
		bend.addOrReplaceChild("spike", cube(), PartPose.offset(1, 1, 0));
		arm.addOrReplaceChild("hidden.flame", cube(), PartPose.offset(0, 2, 0));
		torso.addOrReplaceChild("left_arm_xrot", CubeListBuilder.create(), PartPose.offset(5, -4, 0))
				.addOrReplaceChild("left_arm", cube(), PartPose.offset(1, 0, 0));
		root.addOrReplaceChild("right_leg", cube(), PartPose.offset(-2, 12, 0));
		return LayerDefinition.create(mesh, 64, 64).bakeRoot();
	}

	private static CubeListBuilder cube() {
		return CubeListBuilder.create().texOffs(0, 0).addBox(-1, -1, -1, 2, 2, 2);
	}

	private static ModelPart named(ModelPart root, String name) {
		ModelPart found = find(root, name);
		check(found != null, "the rig has no " + name);
		return found;
	}

	private static ModelPart find(ModelPart part, String name) {
		ModelPart direct = part.children.get(name);
		if (direct != null) {
			return direct;
		}
		for (ModelPart child : part.children.values()) {
			ModelPart found = find(child, name);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private static void verifyOnlyTheArmIsDrawnWhereItStands() {
		ModelPart root = rig();
		ModelPart arm = named(root, "right_arm");
		named(arm, "hidden.flame").visible = false;
		AfterimageArm afterimage = AfterimageArm.of(root, arm, null);
		check(afterimage != null, "a rig's own arm must resolve");

		Recorder drawn = new Recorder();
		PoseStack pose = new PoseStack();
		pose.pushPose();
		afterimage.enter(pose).render(pose, drawn, 0, 0, -1);
		pose.popPose();
		check(drawn.vertices.size() == 3 * 24, "an afterimage draws the arm, its forearm and its spike, 3 cubes, got "
				+ drawn.vertices.size() / 24 + ": the torso bones above the shoulder stay out of the air");

		// the whole model with everything but the arm hidden: where 1.16 and the path before this one drew it
		ModelPart whole = rig();
		ModelPart wholeArm = named(whole, "right_arm");
		named(wholeArm, "hidden.flame").visible = false;
		hideCubesOfAllBut(whole, wholeArm);
		Recorder expected = new Recorder();
		whole.render(new PoseStack(), expected, 0, 0, -1);
		check(expected.vertices.size() == drawn.vertices.size(), "fixture: the hidden model draws " + expected.vertices.size() / 24 + " cubes");
		for (int i = 0; i < drawn.vertices.size(); i++) {
			check(drawn.vertices.get(i).distance(expected.vertices.get(i)) < EPS, "the afterimage arm must stand where the model's arm stands, vertex "
					+ i + " is at " + drawn.vertices.get(i) + " against " + expected.vertices.get(i));
		}
	}

	private static void hideCubesOfAllBut(ModelPart part, ModelPart keep) {
		if (part == keep) {
			return;
		}
		part.skipDraw = true;
		for (ModelPart child : part.children.values()) {
			hideCubesOfAllBut(child, keep);
		}
	}

	private static final String CLIP_HEAD = "{\"animation_length\":1.0,\"timeline\":{\"0.0\":[\"phase = PERFORM;\",\"phase.loopBack = 0;\","
			+ "\"barrage = TWO_HANDED;\"],\"1.0\":\"phase = RECOVERY;\"},\"bones\":{";

	private static RotpAnimDefinition clip(String bones) {
		return ParseGeckoAnims.parseAnim(JsonParser.parseString(CLIP_HEAD + bones + "}}").getAsJsonObject());
	}

	private static void verifyAPoseTouchesTheArmsBonesAlone() {
		ModelPart root = rig();
		ModelPart arm = named(root, "right_arm");
		ModelPart leg = named(root, "right_leg");
		ModelPart torso = named(root, "torso");
		float legRest = leg.xRot;
		AfterimageArm afterimage = AfterimageArm.of(root, arm, null);
		RotpAnimDefinition clip = clip("\"right_arm\":{\"rotation\":{\"0.0\":[-90,0,0],\"1.0\":[-90,0,0]}},"
				+ "\"torso\":{\"rotation\":{\"0.0\":[0,10,0],\"1.0\":[0,10,0]}},"
				+ "\"right_leg\":{\"rotation\":{\"0.0\":[45,0,0],\"1.0\":[45,0,0]}}");
		afterimage.pose(clip, null, 0.5F);
		check(Math.abs(arm.xRot + 90 * net.minecraft.util.Mth.DEG_TO_RAD) < EPS, "the clip poses the arm, got " + arm.xRot);
		check(Math.abs(torso.yRot - 10 * net.minecraft.util.Mth.DEG_TO_RAD) < EPS, "the clip poses the bones the arm hangs from, got " + torso.yRot);
		check(leg.xRot == legRest, "a pose must leave the rest of the rig alone, the leg went to " + leg.xRot);

		arm.xRot = 1.5F;
		afterimage.pose(clip("\"right_leg\":{\"rotation\":{\"0.0\":[45,0,0],\"1.0\":[45,0,0]}}"), null, 0.5F);
		check(arm.xRot == 0, "a clip that leaves a bone out shows it at rest, not in the last afterimage's pose: " + arm.xRot);
	}

	private static void verifyHiddenBonesShowOnlyWhileKeyed() {
		ModelPart root = rig();
		ModelPart arm = named(root, "right_arm");
		ModelPart flame = named(arm, "hidden.flame");
		AfterimageArm afterimage = AfterimageArm.of(root, arm, List.of(flame));
		afterimage.pose(clip("\"right_arm\":{\"rotation\":{\"0.0\":[0,0,0],\"1.0\":[0,0,0]}}"), null, 0.5F);
		check(!flame.visible, "a hidden. bone stays hidden on a clip that does not key it");
		afterimage.pose(clip("\"hidden.flame\":{\"rotation\":{\"0.0\":[0,0,0],\"1.0\":[0,0,0]}}"), null, 0.5F);
		check(flame.visible, "a hidden. bone shows on a clip that keys it");
	}

	// ---- the stroke

	private static String strokeClip(float leftFirst, float rightFirst) {
		return "\"right_arm\":{\"rotation\":" + strokes(rightFirst) + "},\"left_arm\":{\"rotation\":" + strokes(leftFirst) + "}";
	}

	// a stroke out every 0.2 s from the given time, folded between
	private static String strokes(float first) {
		StringBuilder keys = new StringBuilder("{");
		for (int i = 0; i < 5; i++) {
			float out = first + i * 0.2F;
			float back = out + 0.1F;
			if (i > 0) keys.append(',');
			keys.append('"').append(out).append("\":[-90,0,0],\"").append(back).append("\":[30,0,0]");
		}
		return keys.append('}').toString();
	}

	private static void verifyStrokeTimingComesFromTheClip() {
		RotpAnimDefinition asTheDefault = clip(strokeClip(0.0F, 0.1F));
		near(asTheDefault.armStrokeSeconds(HumanoidArm.RIGHT, 0.1F), 0.1F, "right arm out at the swing's middle on the usual clip");
		near(asTheDefault.armStrokeSeconds(HumanoidArm.LEFT, 0.1F), 0.2F, "left arm out at the swing's middle on the usual clip");
		RotpAnimDefinition shifted = clip(strokeClip(0.05F, 0.16F));
		near(shifted.armStrokeSeconds(HumanoidArm.RIGHT, 0.1F), 0.16F, "a reworked clip's right stroke must be read from it");
		near(shifted.armStrokeSeconds(HumanoidArm.LEFT, 0.1F), 0.25F, "a reworked clip's left stroke must be read from it");
		RotpAnimDefinition oneArm = clip("\"right_arm\":{\"rotation\":" + strokes(0.1F) + "}");
		check(Float.isNaN(oneArm.armStrokeSeconds(HumanoidArm.LEFT, 0.1F)) && oneArm.strokesArms(),
				"an arm the clip does not strike with has no stroke, the other has");
		check(!clip("\"head\":{\"rotation\":{\"0.0\":[0,0,0]}}").strokesArms(), "a clip that moves no arm has no stroke");
		RotpAnimDefinition oldNames = clip("\"rightArm\":{\"rotation\":" + strokes(0.1F) + "},\"leftArm\":{\"rotation\":" + strokes(0.0F) + "}");
		near(oldNames.armStrokeSeconds(HumanoidArm.RIGHT, 0.1F), 0.1F, "a rig on 1.16's bone names strikes as well");
		check(Float.isNaN(ParseGeckoAnims.parseAnim(JsonParser.parseString("{\"animation_length\":1,\"bones\":{\"right_arm\":{\"rotation\":"
				+ strokes(0.1F) + "}}}").getAsJsonObject()).armStrokeSeconds(HumanoidArm.RIGHT, 0.1F)), "a clip without a looping PERFORM keeps the old reckoning");
	}

	private static void near(float got, float expected, String what) {
		check(Math.abs(got - expected) < EPS, what + ": expected " + expected + ", got " + got);
	}

	// ---- the rules

	private static void verifySwingRule() {
		check("TWO_HANDED".equals(AfterimageRule.swingName(null, false, true)), "a melee barrage whose clip names no swing draws the shared one");
		check(AfterimageRule.swingName(null, false, false) == null, "another action's clip names none and draws none");
		check(AfterimageRule.swingName(null, true, true) == null, "a clip that names its swing later draws none before it");
		check("null".equals(AfterimageRule.swingName("null", true, true)), "a clip's own barrage = null stands");
		check("ONE_HANDED_MAIN".equals(AfterimageRule.swingName("ONE_HANDED_MAIN", true, true)), "a one-handed clip stays one-handed");
	}

	// R775 review F12: the classic style (1.16's) draws a Stand's afterimage arm as the clip poses it, as it draws a
	// player's; only the official style closes the arm toward the punch line
	private static void verifyClassicStyleKeepsTheClipsArm() throws IOException {
		Path dir = Files.createTempDirectory("rotp-afterimage-style");
		try {
			Path classic = dir.resolve("classic.json");
			Files.writeString(classic, "{\"barrageAfterimageStyle\":\"CLASSIC\"}");
			ClientModSettings.init(classic.toFile());
			check(ClientModSettings.getSettingsReadOnly().barrageAfterimageStyle == BarrageAfterimageStyle.CLASSIC,
					"fixture: the classic style is the player's");
			ModelPart root = rig();
			TestModel model = new TestModel(root);
			ModelPart arm = named(root, "right_arm");
			RotpAnimDefinition clip = clip("\"right_arm\":{\"rotation\":{\"0.0\":[20,30,0],\"1.0\":[20,30,0]}}");
			// a quarter into its swing, half way to the punch line in the official style
			TwoHandedBarrageLoopSwing swing = new TwoHandedBarrageLoopSwing(clip, null, 1, 4, HumanoidArm.RIGHT, 0, 0);
			swing.poseAndRender(model, new PoseStack(), new Recorder(), 0, 0, -1, 0);
			float classicX = arm.xRot;
			float classicY = arm.yRot;
			model.afterimageArm(HumanoidArm.RIGHT).pose(clip, AnimMolangVariables.set(0, 0, 0), 0.5F);
			near(classicX, arm.xRot, "the classic style lifts a Stand's afterimage arm as the clip does");
			near(classicY, arm.yRot, "the classic style turns a Stand's afterimage arm as the clip does");

			ClientModSettings.init(dir.resolve("default.json").toFile());
			check(ClientModSettings.getSettingsReadOnly().barrageAfterimageStyle == BarrageAfterimageStyle.OFFICIAL,
					"fixture: back to the default style");
			swing.poseAndRender(model, new PoseStack(), new Recorder(), 0, 0, -1, 0);
			check(Math.abs(arm.xRot - classicX) > 0.1F, "fixture: the official style closes the arm a quarter into the swing");
		}
		finally {
			try (var files = Files.list(dir)) {
				for (Path file : files.toList()) {
					Files.deleteIfExists(file);
				}
			}
			Files.deleteIfExists(dir);
		}
	}

	// ---- the wiring, from the class files: the render itself has no test

	private static void verifyWiring() throws IOException {
		for (String swing : new String[] { "TwoHandedBarrageLoopSwing", "GrabBarrageLoopSwing" }) {
			MethodNode pose = method("rotp/core/client/entityanim/barrage/" + swing, "poseAndRender");
			check(calls(pose, "rotp/core/client/entityanim/barrage/BarrageSwings", "standArm"), swing + " must ask for the Stand's arm");
			check(calls(pose, "rotp/core/client/entityanim/barrage/AfterimageArm", "pose"), swing + " must pose that arm alone");
			check(calls(pose, "rotp/core/client/entityanim/barrage/AfterimageArm", "enter"), swing + " must draw that arm alone");
		}
		MethodNode add = method("rotp/core/client/entityanim/barrage/TwoHandedBarrageLoopSwing", "strokeAtMiddle");
		check(calls(add, "rotp/core/client/entityanim/RotpAnimDefinition", "armStrokeSeconds"), "a Stand's swing must take its time from the clip's stroke");
		MethodNode frame = method("rotp/core/client/entityanim/barrage/BarrageSwings", "frameStandBarrage");
		check(calls(frame, "rotp/core/client/entityanim/barrage/AfterimageRule", "swingName"), "the swing name must go through the rule");
		check(calls(frame, "rotp/core/client/entityanim/PreFrameEntityAnimCalc", "genericBarrageClip"), "arms no clip moves must take the generic clip");
	}

	private static boolean calls(MethodNode method, String owner, String name) {
		for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
			if (insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name)) {
				return true;
			}
		}
		return false;
	}

	private static MethodNode method(String owner, String name) throws IOException {
		try (var in = StandAfterimageRuleSmokeTest.class.getClassLoader().getResourceAsStream(owner + ".class")) {
			check(in != null, "no class file for " + owner);
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			for (MethodNode method : node.methods) {
				if (method.name.equals(name)) {
					return method;
				}
			}
		}
		throw new IllegalStateException("no method " + owner + "." + name);
	}

	// ---- the table

	private static void verifySkinTable(Path addons) throws IOException {
		check(SKINS.length == SKIN_COUNT, "the table has " + SKINS.length + " skins, pinned at " + SKIN_COUNT);
		JsonObject generic = readJson(CORE_ASSETS.resolve(CORE_NS).resolve("animations/stand_default.animation.json"))
				.getAsJsonObject("animations");
		boolean tree = addons != null && Files.isDirectory(addons);
		int checked = 0;
		Map<String, String> cost = new HashMap<>();
		List<String> pitchErrors = new ArrayList<>();
		for (Row row : SKINS) {
			if (row.module != null && !tree) {
				continue;
			}
			RigAndClip found = load(row, addons, generic);
			boolean namesSwing = found.clip().instructionTimelines.hasStringTimeline(RotpAnimDefinition.TimelineKeys.BARRAGE);
			if ("TWO_HANDED".equals(AfterimageRule.swingName(found.swing(), namesSwing, true))) {
				// the arms' strokes as BarrageSwings.frameStandBarrage takes them
				boolean genericArms = !namesSwing && !found.clip().strokesArms();
				verifyBarragePitch(genericArms ? new RigAndClip(found.root(), ParseGeckoAnims.parseAnim(generic.getAsJsonObject("barrage")),
						null, found.bones()) : found, row.skin, pitchErrors);
			}
			check(row.swing == null || SWINGS.contains(row.swing), row.skin + ": " + row.swing + " is no swing");
			check(Objects.equals(row.swing, found.swing()), row.skin + ": its barrage clip names " + found.swing() + ", the table says " + row.swing);
			for (HumanoidArm side : HumanoidArm.values()) {
				ModelPart arm = armOf(found.root(), side);
				check(arm != null, row.skin + ": no " + side + " arm in its rig");
				AfterimageArm afterimage = AfterimageArm.of(found.root(), arm, null);
				check(afterimage != null, row.skin + ": the " + side + " arm is not under the rig's root");
				Recorder drawn = new Recorder();
				PoseStack pose = new PoseStack();
				pose.pushPose();
				afterimage.enter(pose).render(pose, drawn, 0, 0, -1);
				pose.popPose();
				check(!drawn.vertices.isEmpty(), row.skin + ": the " + side + " arm has no cubes to draw");
				if (row.module == null || "rotp-king-crimson".equals(row.module)) {
					// Compare the same stroke at two looks, retaining the clip's own twist and elbow motion.
					float time = "ONE_HANDED_MAIN".equals(row.swing) ? 0.35F : side == HumanoidArm.LEFT ? 0.3F : 0.4F;
					Vector3f expected = armDirection(afterimage, found.clip(), time, 0).rotateX((float) Math.toRadians(-40));
					Vector3f actual = armDirection(afterimage, found.clip(), time, -40);
					if (expected.distance(actual) > EPS) pitchErrors.add(row.skin + " " + side + " " + expected.distance(actual));
				}
				if (found.bones() >= LARGE_RIG) {
					cost.merge(row.skin, found.bones() + " bones, " + side + " arm's pose " + afterimage.partCount(), (a, b) -> a + ", " + b);
				}
				check(afterimage.partCount() < found.bones(), row.skin + ": a pose must not touch the whole rig");
			}
			checkAcceptedTiming(row, found.clip());
			checked++;
		}
		check(!tree || checked == SKIN_COUNT, "checked " + checked + " of " + SKIN_COUNT);
		check(pitchErrors.isEmpty(), "Barrage arm direction or extension errors: " + pitchErrors);
		System.out.println("Skins with their own arms checked: " + checked + " of " + SKIN_COUNT + (tree ? "" : " (no add-on tree)"));
		cost.forEach((skin, line) -> System.out.println("Large rig " + skin + ": " + line));
	}

	private static Vector3f armDirection(AfterimageArm arm, RotpAnimDefinition clip, float time, float pitch) {
		arm.pose(clip, AnimMolangVariables.set(pitch, 0, 0), time);
		PoseStack pose = new PoseStack();
		ModelPart upper = arm.enter(pose);
		upper.translateAndRotate(pose);
		ModelPart forearm = upper.hasChild("left_arm_bend") ? upper.getChild("left_arm_bend") : upper.getChild("right_arm_bend");
		forearm.translateAndRotate(pose);
		return pose.last().pose().transformDirection(new Vector3f(0, 1, 0));
	}

	// the two the owner accepted must come out at the times the fixed reckoning gave them: right 0, left 2 ticks ahead
	private static void checkAcceptedTiming(Row row, RotpAnimDefinition clip) {
		if ("rotp_cream:cream".equals(row.skin) || "highwaystar:highway_star".equals(row.skin)) {
			float middle = clip.clock.elapsed(2);
			near(clip.armStrokeSeconds(HumanoidArm.RIGHT, middle) * 20 - 2, 0, row.skin + " right arm's offset must not change");
			near(clip.armStrokeSeconds(HumanoidArm.LEFT, middle) * 20 - 2, 2, row.skin + " left arm's offset must not change");
		}
	}

	private record RigAndClip(ModelPart root, RotpAnimDefinition clip, String swing, int bones) {}

	private static void verifyBarragePitch(RigAndClip rig, String skin, List<String> errors) {
		TestModel model = new TestModel(rig.root());
		for (HumanoidArm side : HumanoidArm.values()) {
			float stroke = rig.clip().armStrokeSeconds(side, rig.clip().clock.elapsed(2));
			TwoHandedBarrageLoopSwing swing = new TwoHandedBarrageLoopSwing(
					rig.clip(), null, 2, 4, side, 0, Float.isNaN(stroke) ? 0 : stroke * 20 / rig.clip().clock.speed - 2);
			ModelPart arm = armOf(rig.root(), side);
			Vector3f straight = new Vector3f();
			for (float pitch : new float[] { 0, -40, 40, -90, 90 }) {
				swing.poseAndRender(model, new PoseStack(), new Recorder(), 0, 0, -1, pitch);
				PoseStack pose = new PoseStack();
				model.afterimageArm(side).enter(pose).translateAndRotate(pose);
				Vector3f direction = pose.last().pose().transformDirection(new Vector3f(0, 1, 0));
				if (pitch == 0) {
					straight.set(direction);
					if (!(Math.abs(arm.xRot + Math.PI / 2) < EPS && Math.abs(arm.yRot) < EPS)) {
						errors.add(skin + " " + side + " extension " + arm.xRot + "/" + arm.yRot);
					}
					continue;
				}
				float drift = new Vector3f(straight).rotateX((float) Math.toRadians(pitch)).distance(direction);
				if (!(drift < EPS)) {
					errors.add(skin + " " + side + " pitch " + pitch + " drift " + drift);
					break;
				}
			}
		}
	}

	// The plain JVM has no Model mixins. Supply their bone lookup for the parsed Stand rig.
	private static final class TestModel extends StandEntityModel<StandEntity, StandEntityRenderState>
			implements Model_1_21_2plus, NamedModelParts {
		private ModelPart root;
		TestModel(ModelPart root) {
			super(root);
			// Legacy add-on models bind leftArm/rightArm in their constructors.
			left_arm = armOf(root, HumanoidArm.LEFT);
			right_arm = armOf(root, HumanoidArm.RIGHT);
		}
		public void jojo_ripples$initRoot(ModelPart root) { this.root = root; }
		public ModelPart jojo_ripples$root() { return root; }
		public List<ModelPart> jojo_ripples$allParts() { return root.getAllParts().toList(); }
		public Optional<ModelPart> jojo_ripples$getAnyDescendantWithName(String name) {
			return Optional.ofNullable(find(root, name));
		}
		public Iterator<Map.Entry<String, Optional<ModelPart>>> jojo_ripples$getAllNamedParts() {
			return java.util.Collections.emptyIterator();
		}
		@Override public AfterimageArm afterimageArm(HumanoidArm side) {
			return AfterimageArm.of(root, armOf(root, side), null);
		}
	}

	// ---- the arms' mode: out of the user's shoulders, whatever Stand and whatever its clip does with the trunk

	private static final float USERS_EYE = 1.62F;
	private static final Vec3 ARMS_ALONE = new Vec3(0, 0, StandOffsetFromUser.ARMS_FORWARD_BLOCKS);
	/** The camera's near plane cuts open what is nearer than its corners: 0.05 straight ahead, 0.083 there at FOV 70 on a 16:10 screen. */
	private static final float CLEAR_OF_THE_EYE = 0.1F;

	private static void verifyArmsModePlace(Path addons) throws IOException {
		JsonObject generic = readJson(CORE_ASSETS.resolve(CORE_NS).resolve("animations/stand_default.animation.json"))
				.getAsJsonObject("animations");
		List<String> errors = new ArrayList<>();
		for (Row row : SKINS) {
			if (row.module == null || addons != null && Files.isDirectory(addons.resolve(row.module))) {
				RigAndClip rig = load(row, addons, generic);
				verifyArmsModePlace(row.skin + " " + row.clip, rig.root, rig.clip, sizeOf(row, addons), errors);
			}
		}
		for (String clip : new String[] { "punch", "punch2", "armsOnly_punch", "armsOnly_punch2", "heavy_punch", "block" }) {
			for (String stand : new String[] { "star_platinum", "the_world", "gold_experience" }) {
				Row row = new Row(null, CORE_NS + ":" + stand, CORE_NS + ":" + stand, clip, null);
				RigAndClip rig = load(row, null, generic);
				verifyArmsModePlace(stand + " " + clip, rig.root, rig.clip, sizeOf(row, null), errors);
			}
		}
		check(errors.isEmpty(), "Arms out of place: " + errors.size() + "\n" + String.join("\n", errors));

		// without the place a drawn-back heavy blow sits in the camera
		Row heavy = new Row(null, CORE_NS + ":star_platinum", CORE_NS + ":star_platinum", "heavy_punch", null);
		RigAndClip rig = load(heavy, null, generic);
		float nearest = Float.MAX_VALUE;
		for (HumanoidArm side : HumanoidArm.values()) {
			AfterimageArm arm = AfterimageArm.of(rig.root, armOf(rig.root, side), null);
			for (float t = 0; t <= rig.clip.lengthInSeconds; t += 0.05F) {
				arm.pose(rig.clip, AnimMolangVariables.set(0, 0, 0), t);
				nearest = Math.min(nearest, nearestToTheEye(arm, sizeOf(heavy, null)));
			}
		}
		check(nearest < CLEAR_OF_THE_EYE, "Star Platinum's heavy blow already keeps off the eye in its body's place: " + nearest);
	}

	/** Across and in height, as StandSkin reads it from the skin's file. */
	private static float[] sizeOf(Row row, Path addons) throws IOException {
		Path assets = row.module == null ? CORE_ASSETS : addons.resolve(row.module).resolve("src/main/resources/assets");
		String[] skin = row.skin.split(":");
		Path file = assets.resolve(skin[0]).resolve("stand_skins").resolve(skin[1]).resolve("skin.json");
		JsonObject json = Files.isRegularFile(file) ? readJson(file) : new JsonObject();
		float own = ownModelScale(row, addons);
		if (!json.has("scale")) {
			return new float[] { own, own };
		}
		boolean list = json.get("scale").isJsonArray();
		float width = (list ? json.getAsJsonArray("scale").get(0) : json.getAsJsonObject("scale").get("width")).getAsFloat();
		float height = (list ? json.getAsJsonArray("scale").get(1) : json.getAsJsonObject("scale").get("height")).getAsFloat();
		return new float[] {
				own * ClientUtil.PLAYER_RENDER_SCALE * width / ClientUtil.DEFAULT_STAND_WIDTH,
				own * ClientUtil.PLAYER_RENDER_SCALE * height / ClientUtil.DEFAULT_STAND_HEIGHT };
	}

	/** StandEntityRenderer#ownModelScale of the add-on's renderer, read in its source: its class is not here. */
	private static float ownModelScale(Row row, Path addons) throws IOException {
		if (!"rotp-grateful-dead".equals(row.module)) {
			return 1;
		}
		String renderer = Files.readString(addons.resolve(row.module)
				.resolve("src/main/java/rotp/addons/gratefuldead/client/GratefulDeadRenderer.java"));
		String constant = "LEGACY_MODEL_SCALE = ";
		int at = renderer.indexOf(constant) + constant.length();
		return Float.parseFloat(renderer.substring(at, renderer.indexOf("F;", at)));
	}

	/** The arm itself as the game draws it (PreFrameEntityAnimCalc: of the trunk's keys only the turn), or an afterimage of it. */
	private static void poseAsDrawn(ModelPart root, AfterimageArm arm, RotpAnimDefinition clip, AnimMolangVariables look, float seconds,
			ArmsModePlace place, boolean afterimage) {
		arm.setPlace(place);
		if (afterimage) {
			arm.pose(clip, look, seconds);
			return;
		}
		root.getAllParts().forEach(ModelPart::resetPose);
		AnimFramePose pose = clip.calcAnimPose(look, null, seconds, 1);
		pose.pose.forEach((bone, frame) -> {
			if (ArmsOnlyTrunk.BONES.contains(bone)) ArmsOnlyTrunk.keepOnlyTheTurn(frame.positionOffset, frame.rotationOffset);
			ModelPart part = find(root, bone);
			if (part != null) frame.apply(part);
		});
		arm.moveToPlace();
	}

	private static void verifyArmsModePlace(String what, ModelPart root, RotpAnimDefinition clip, float[] size, List<String> errors) {
		verifyArmsModePlace(what, root, clip, size, errors, false);
		verifyArmsModePlace(what + " afterimage", root, clip, size, errors, true);
	}

	private static void verifyArmsModePlace(String what, ModelPart root, RotpAnimDefinition clip, float[] size, List<String> errors,
			boolean afterimage) {
		for (HumanoidArm side : HumanoidArm.values()) {
			ModelPart part = armOf(root, side);
			if (part == null) continue;
			AfterimageArm arm = AfterimageArm.of(root, part, null);
			for (float pitch : new float[] { 0, -50, 50 }) {
				ArmsModePlace place = new ArmsModePlace(size[0], size[1], ARMS_ALONE, USERS_EYE, pitch, false, true, false, false);
				for (float t = 0; t <= clip.lengthInSeconds; t += Math.max(0.05F, clip.lengthInSeconds / 20)) {
					AnimMolangVariables look = AnimMolangVariables.set(pitch, 0, 0);
					poseAsDrawn(root, arm, clip, look, t, null, afterimage);
					Vector3f before = direction(arm);
					poseAsDrawn(root, arm, clip, look, t, place, afterimage);
					PoseStack pose = new PoseStack();
					arm.enter(pose).translateAndRotate(pose);
					Vector3f joint = pose.last().pose().transformPosition(new Vector3f());
					float out = (side == HumanoidArm.LEFT ? joint.x : -joint.x) * size[0];
					float height = (1.501F - joint.y) * size[1];
					String at = what + " " + side + " t " + t + " pitch " + pitch;
					if (out < ArmsModePlace.USER_SHOULDER_OUT - EPS || height < ArmsModePlace.USER_SHOULDER_HEIGHT - EPS
							|| height > ArmsModePlace.USER_SHOULDER_TOP + EPS || Math.abs(joint.z) > EPS) {
						errors.add(at + ": joint " + out + " out, " + height + " high, " + joint.z + " behind");
						return;
					}
					// towards the crosshair: the clip's own direction, turned by no more than the shoulder lies beside the look
					float turned = (float) Math.toDegrees(before.angle(direction(arm)));
					if (turned > 12) {
						errors.add(at + ": turned by " + turned + " degrees");
						return;
					}
					float near = pitch == 0 ? nearestToTheEye(arm, size) : Float.MAX_VALUE;
					if (near < CLEAR_OF_THE_EYE) {
						errors.add(at + ": " + near + " blocks from the eye");
						return;
					}
				}
			}
		}
	}

	/** R778 #873: in first person every guard of the arms' mode is seen and leaves the crosshair free. */
	private static void verifyArmsModeGuard(Path addons) throws IOException {
		JsonObject generic = readJson(CORE_ASSETS.resolve(CORE_NS).resolve("animations/stand_default.animation.json"))
				.getAsJsonObject("animations");
		List<String> errors = new ArrayList<>();
		int brought = 0;
		List<Row> rows = new ArrayList<>(List.of(SKINS));
		rows.add(row(null, "jojo_ripples:magicians_red", "jojo_ripples:magicians_red", null));
		rows.add(row(null, "jojo_ripples:hierophant_green", "jojo_ripples:hierophant_green", null));
		rows.add(row("rotp-echoes", "rotp_echoes:echoes_act1", "rotp_echoes:echoes_act1", null));
		rows.add(row("rotp-echoes", "rotp_echoes:echoes_act2", "rotp_echoes:echoes_act2", null));
		rows.add(row("rotp-the-fool", "rotp_the_fool:the_fool", "rotp_the_fool:the_fool", null));
		for (Row row : rows) {
			if (row.module != null && (addons == null || !Files.isDirectory(addons.resolve(row.module)))) continue;
			Path assets = row.module == null ? CORE_ASSETS : addons.resolve(row.module).resolve("src/main/resources/assets");
			String[] skin = row.skin.split(":");
			String[] stand = row.stand.split(":");
			Path anim = assets.resolve(skin[0]).resolve("stand_skins").resolve(skin[1]).resolve("assets").resolve(stand[0])
					.resolve("animations").resolve(stand[1] + ".animation.json");
			if (!Files.isDirectory(anim.getParent().getParent())) continue;
			JsonObject clips = Files.isRegularFile(anim) ? readJson(anim).getAsJsonObject("animations") : new JsonObject();
			String name = clips.has("armsOnly_block") ? "armsOnly_block" : clips.has("block") ? "block" : "guard";
			RotpAnimDefinition guard = ParseGeckoAnims.parseAnim(clips.has(name) ? clips.getAsJsonObject(name) : generic.getAsJsonObject("block"));
			ModelPart root = load(new Row(row.module, row.skin, row.stand, null, null), addons, generic).root;
			float[] size = sizeOf(row, addons);
			LivingAnimState held = new LivingAnimState();
			held.reset();
			held.actionPhase = ActionPhase.PERFORM;
			held.phaseTime = held.time = 40;
			held.phaseCompletion = 1;
			float seconds = guard.getAnimTime(held);
			for (float pitch : new float[] { 0, -40, 20, 40, 60 }) {
				ArmsModePlace place = guardsPlace(row, guard, size, pitch);
				List<AfterimageArm> arms = guardingArms(root, guard, seconds, place);
				if (arms.isEmpty()) continue;
				List<GuardInView.Arm> drawn = GuardInView.turnedWithTheLook(place, arms);
				boolean onCrosshair = GuardInView.onCrosshair(place, drawn);
				List<GuardInView.Move> moves = GuardInView.of(place, drawn);
				for (int i = 0; i < moves.size(); i++) arms.get(i).bringIntoView(moves.get(i), 1);
				List<GuardInView.Arm> seen = arms.stream().map(AfterimageArm::drawn).toList();
				float highest = Float.NEGATIVE_INFINITY;
				for (GuardInView.Arm arm : seen) {
					// of a guard that stays low the hands are looked for
					for (Vector3f[] box : place.staysLow() ? arm.boxes() : arm.forearm() != null ? List.<Vector3f[]>of(arm.forearm()) : List.<Vector3f[]>of()) {
						highest = Math.max(highest, highestInView(place, box, GuardInView.SIDE));
					}
				}
				Above above = Above.of(place, seen);
				String line = row.skin + " " + name + " pitch " + pitch + ": " + (moves.isEmpty() ? "as it is" : (onCrosshair ? "down " : "to its spot ")
						+ moves) + ", forearms at " + highest + ", clip at " + seconds + ", " + above;
				System.out.println("GUARD " + line);
				if (place.staysLow() && above.share > 0) errors.add("over the crosshair's height, " + line);
				if (pitch > 0 && !moves.isEmpty() && !onCrosshair && above.inTheMiddle > 0) errors.add("turned right before the eye, " + line);
				if (pitch == 0 && !moves.isEmpty() && !onCrosshair) brought++;
				if (GuardInView.onCrosshair(place, seen)) errors.add("on the crosshair, " + line);
				// a hundredth for the points between those looked at
				if (highest < GuardInView.SEEN - 0.01F) errors.add("out of the view, " + line);
			}
			verifyTheGuardGlides(row, root, guard, seconds, size, errors);
			verifyTheGuardStaysInOnePlace(row, root, guard, seconds, size, errors);
		}
		check(errors.isEmpty(), "Guards: " + errors.size() + "\n" + String.join("\n", errors));
		check(brought >= 3, "Setup: no guard had to be brought into the view");
	}

	private static ArmsModePlace guardsPlace(Row row, RotpAnimDefinition guard, float[] size, float pitch) {
		boolean followsLook = guard.armFollowsLook(HumanoidArm.LEFT) || guard.armFollowsLook(HumanoidArm.RIGHT);
		return new ArmsModePlace(size[0], size[1], ARMS_ALONE, USERS_EYE, pitch, true, true, "rotp-grateful-dead".equals(row.module), !followsLook);
	}

	/** Both arms, or those the rig has, as the clip has them, at their place. */
	private static List<AfterimageArm> guardingArms(ModelPart root, RotpAnimDefinition guard, float seconds, ArmsModePlace place) {
		List<AfterimageArm> arms = new ArrayList<>();
		for (HumanoidArm side : HumanoidArm.values()) {
			ModelPart part = armOf(root, side);
			if (part != null) arms.add(AfterimageArm.of(root, part, null));
		}
		if (arms.isEmpty()) return arms;
		poseAsDrawn(root, arms.get(0), guard, AnimMolangVariables.set(place.lookXRot(), 0, 0), seconds, place, false);
		for (AfterimageArm other : arms.subList(1, arms.size())) {
			other.setPlace(place);
			other.moveToPlace();
		}
		return arms;
	}

	/** Of the view's middle third, what may be an arm's from one degree of the look to the next and was not before, or no longer is. */
	private static final float MOST_A_DEGREE = 0.03F;

	/**
	 * R778 #959: from steeply up to steeply down, degree by degree, no arm stands at once in the middle of the view where there
	 * was none. A clip of the original's that turns its arms after the look in its own way may have one such change, never back.
	 */
	private static void verifyTheGuardStaysInOnePlace(Row row, ModelPart root, RotpAnimDefinition guard, float seconds, float[] size, List<String> errors) {
		boolean[][] before = null;
		StringBuilder steps = new StringBuilder();
		int changes = 0;
		boolean ownWay = false;
		for (int pitch = -80; pitch <= 80; pitch++) {
			ArmsModePlace place = guardsPlace(row, guard, size, pitch);
			ownWay = !place.needsLook();
			List<AfterimageArm> arms = guardingArms(root, guard, seconds, place);
			if (arms.isEmpty()) return;
			List<GuardInView.Arm> drawn = GuardInView.turnedWithTheLook(place, arms);
			boolean onCrosshair = GuardInView.onCrosshair(place, drawn);
			List<GuardInView.Move> moves = GuardInView.of(place, drawn);
			for (int i = 0; i < moves.size(); i++) arms.get(i).bringIntoView(moves.get(i), 1);
			boolean[][] now = Above.hit(place, arms.stream().map(AfterimageArm::drawn).toList(), GuardInView.SIDE * 16 / 9 / 3, -GuardInView.SIDE);
			if (before != null) {
				boolean[][] added = new boolean[now.length][now[0].length];
				boolean[][] gone = new boolean[now.length][now[0].length];
				for (int x = 0; x < now.length; x++) {
					for (int y = 0; y < now[x].length; y++) {
						added[x][y] = now[x][y] && !before[x][y];
						gone[x][y] = !now[x][y] && before[x][y];
					}
				}
				steps.append(' ').append(pitch).append(moves.isEmpty() ? "=" : onCrosshair ? "v" : "^").append(Math.round(Above.share(now) * 100))
						.append('+').append(Math.round(Above.share(added) * 100)).append('-').append(Math.round(Above.share(gone) * 100));
				if (Math.max(Above.share(added), Above.share(gone)) > MOST_A_DEGREE) changes++;
			}
			before = now;
		}
		System.out.println("MIDDLE " + row.skin + steps);
		if (changes > (ownWay ? 1 : 0)) errors.add(row.skin + " changes its place " + changes + " times while the look goes down:" + steps);
	}

	/** While its user's look turns by 160 degrees a second, 80 frames a second, no arm jumps, and it rests where it is wanted. */
	private static void verifyTheGuardGlides(Row row, ModelPart root, RotpAnimDefinition guard, float seconds, float[] size, List<String> errors) {
		float ticksPerFrame = 0.25F;
		for (int turning : new int[] { -2, 2 }) {
			ArmsGlide glide = new ArmsGlide();
			List<GuardInView.Move> wanted = List.of();
			List<GuardInView.Move> shown = List.of();
			float wantedStep = 0;
			float shownStep = 0;
			int frame = 0;
			for (; frame <= 40; frame++) {
				float pitch = frame * turning;
				ArmsModePlace place = guardsPlace(row, guard, size, pitch);
				List<AfterimageArm> arms = guardingArms(root, guard, seconds, place);
				if (arms.isEmpty()) return;
				List<GuardInView.Move> next = GuardInView.of(place, GuardInView.turnedWithTheLook(place, arms));
				List<GuardInView.Move> now = glide.follow(frame * ticksPerFrame, next, arms.size());
				check(now.equals(glide.follow(frame * ticksPerFrame, next, arms.size())), row.skin
						+ ": a frame's second pass has its arms elsewhere");
				if (frame == 0) {
					check(now == next, row.skin + ": a guard glides to its first place");
				}
				else {
					wantedStep = Math.max(wantedStep, step(wanted, next));
					shownStep = Math.max(shownStep, step(shown, now));
				}
				wanted = next;
				shown = now;
			}
			int count = Math.max(wanted.size(), shown.size());
			float rests = (frame - 1) * ticksPerFrame + ArmsGlide.GLIDE_TICKS;
			for (float ticks = (frame - 1) * ticksPerFrame + 1; ticks < rests; ticks++) {
				glide.follow(ticks, wanted, count);
			}
			if (count > 0 && glide.follow(rests, wanted, count) != wanted) {
				errors.add(row.skin + " does not rest where it is wanted");
			}
			String line = row.skin + " turning " + turning + ": " + wantedStep + " degrees in a frame, with the glide " + shownStep;
			System.out.println("GLIDE " + line);
			if (shownStep > MOST_DEGREES_A_FRAME) errors.add("jumps, " + line);
		}
	}

	private static final float MOST_DEGREES_A_FRAME = 15;

	/** The largest turn of an arm between two frames, in degrees. */
	private static float step(List<GuardInView.Move> before, List<GuardInView.Move> after) {
		float step = 0;
		for (int i = 0; i < Math.max(before.size(), after.size()); i++) {
			Quaternionf from = before.isEmpty() ? new Quaternionf() : before.get(i).turn();
			Quaternionf to = after.isEmpty() ? new Quaternionf() : after.get(i).turn();
			step = Math.max(step, (float) Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(from.dot(to))))));
		}
		return step;
	}

	/**
	 * What of the arms shows above the crosshair's height, in a view of 16 by 10, looked at along rays from the eye.
	 *
	 * @param share of the view's upper half
	 * @param inTheMiddle how high they reach there within its middle third, 1 its upper edge
	 */
	private record Above(float share, float inTheMiddle) {
		private static final int ACROSS = 96;
		private static final int UP = 30;

		static Above of(ArmsModePlace place, List<GuardInView.Arm> arms) {
			int highest = 0;
			boolean[][] hit = hit(place, arms, GuardInView.SIDE * 1.6F, 0);
			for (int x = ACROSS / 3; x < ACROSS * 2 / 3; x++) {
				for (int y = 0; y < UP; y++) if (hit[x][y]) highest = Math.max(highest, y + 1);
			}
			return new Above(share(hit), (float) highest / UP);
		}

		/**
		 * The share of the skill bar's ground that the arms cover on a screen of that size.
		 */
		static float beforeTheSkillBar(ArmsModePlace place, List<GuardInView.Arm> arms, Screen screen) {
			float beside = GuardInView.SIDE * screen.width / screen.height;
			boolean[][] hit = hit(place, arms, beside, -GuardInView.SIDE);
			int all = 0;
			int covered = 0;
			for (int x = 0; x < ACROSS; x++) {
				for (int y = 0; y < UP; y++) {
					// to the left is positive in the view, and the rows go up
					float right = screen.width / 2F * (2 - (x + 0.5F) / ACROSS * 2);
					float down = screen.height - (y + 0.5F) / UP * screen.height;
					if (Arrays.stream(SKILL_BAR).noneMatch(row -> right >= row[0] && down >= row[1] && right <= row[2] && down <= row[3])) continue;
					all++;
					if (hit[x][y]) covered++;
				}
			}
			return (float) covered / all;
		}

		static float share(boolean[][] hit) {
			int covered = 0;
			for (boolean[] column : hit) for (boolean at : column) if (at) covered++;
			return (float) covered / (ACROSS * UP);
		}

		/** Which rays meet the arms, across the view as far as given to each side and from that height to the upper edge. */
		static boolean[][] hit(ArmsModePlace place, List<GuardInView.Arm> arms, float beside, float bottom) {
			boolean[][] hit = new boolean[ACROSS][UP];
			for (GuardInView.Arm arm : arms) {
				for (Vector3f[] corners : arm.boxes()) {
					Vector3f[] box = Arrays.stream(corners).map(corner -> place.inView(corner, new Vector3f())).toArray(Vector3f[]::new);
					// from the view into the box, whose corners are 0 and 1 there
					Matrix3f in = new Matrix3f(new Vector3f(box[1]).sub(box[0]), new Vector3f(box[2]).sub(box[0]), new Vector3f(box[4]).sub(box[0]));
					if (Math.abs(in.determinant()) < 1e-9F) continue;
					in.invert();
					Vector3f eye = in.transform(new Vector3f(box[0]).negate());
					for (int x = 0; x < ACROSS; x++) {
						for (int y = 0; y < UP; y++) {
							Vector3f ray = in.transform(new Vector3f(((x + 0.5F) / ACROSS * 2 - 1) * beside,
									bottom + (y + 0.5F) / UP * (GuardInView.SIDE - bottom), 1));
							float from = 0.05F;
							float to = 100;
							for (int axis = 0; axis < 3; axis++) {
								float one = -eye.get(axis) / ray.get(axis);
								float other = (1 - eye.get(axis)) / ray.get(axis);
								from = Math.max(from, Math.min(one, other));
								to = Math.min(to, Math.max(one, other));
							}
							if (from < to) hit[x][y] = true;
						}
					}
				}
			}
			return hit;
		}
	}

	/** The bar's rows at its default place as photographed with six skills: the mouse rows and its own; left, top, right, bottom. */
	private static final int[][] SKILL_BAR = { { 0, 68, 83, 155 }, { 0, 168, 178, 198 } };

	/** A window in GUI pixels. */
	private record Screen(int width, int height) {
		List<GuardInView.Part> skillBar() {
			return Arrays.stream(SKILL_BAR).map(row -> GuardInView.Part.behind(row[0], row[1], row[2], row[3], width, height)).toList();
		}
	}

	/** An arm that covers less of the picture than this. */
	private static final float NOT_SEEN = 0.005F;

	/** 1920 by 1200 at GUI scale 3. */
	private static final Screen USUAL_SCREEN = new Screen(640, 400);

	/** On another screen as well an arm looking up leaves the bar free and is seen, or stays where it is without a bar. */
	private static void verifyTheBarOnOtherScreens(String what, RigAndClip rig, HumanoidArm striking, float seconds, ArmsModePlace place,
			Map<String, Integer> counts, List<String> errors) {
		for (Screen screen : new Screen[] { new Screen(427, 240), new Screen(960, 540) }) {
			AfterimageArm arm = AfterimageArm.of(rig.root, armOf(rig.root, striking), null);
			poseAsDrawn(rig.root, arm, rig.clip, AnimMolangVariables.set(place.lookXRot(), 0, 0), seconds, place, false);
			List<GuardInView.Arm> drawn = List.of(arm.drawn());
			List<GuardInView.Move> withoutBar = GuardInView.ofBlow(place, drawn, true, List.of());
			List<GuardInView.Move> moves = GuardInView.ofBlow(place, drawn, true, screen.skillBar());
			for (GuardInView.Move move : moves) arm.bringIntoView(move, 1);
			List<GuardInView.Arm> now = List.of(arm.drawn());
			boolean covered = Above.beforeTheSkillBar(place, now, screen) > 0;
			boolean stays = moves.equals(withoutBar);
			String at = what + " on " + screen + ", " + moves;
			if (covered && !stays) errors.add("moved and still before the skill bar, " + at);
			float seen = Above.share(Above.hit(place, now, GuardInView.SIDE, -GuardInView.SIDE));
			if (!stays && seen < NOT_SEEN) errors.add("pushed out of the view, " + at + ", covers " + seen);
			counts.merge(screen + (covered ? " stays before the bar" : stays ? " never before it" : " moved off it"), 1, Integer::sum);
		}
	}

	private static final Set<String> BLOWS = Set.of("punch", "punch2", "punch3", "punch4", "punch_right", "punch_left", "attack1", "attack2",
			"light_attack", "heavy_punch", "heavy_charged", "finisher");

	/** Main, R778, seventh start: the arm that strikes is seen however its user looks, as it is when they look level. */
	private static void verifyTheBlowsFollowTheLook(Path addons) throws IOException {
		JsonObject generic = readJson(CORE_ASSETS.resolve(CORE_NS).resolve("animations/stand_default.animation.json"))
				.getAsJsonObject("animations");
		List<String> errors = new ArrayList<>();
		Map<String, Integer> otherScreens = new TreeMap<>();
		List<Row> rows = new ArrayList<>(List.of(SKINS));
		rows.add(row(null, "jojo_ripples:magicians_red", "jojo_ripples:magicians_red", null));
		rows.add(row("rotp-echoes", "rotp_echoes:echoes_act1", "rotp_echoes:echoes_act1", null));
		rows.add(row("rotp-echoes", "rotp_echoes:echoes_act2", "rotp_echoes:echoes_act2", null));
		rows.add(row("rotp-the-fool", "rotp_the_fool:the_fool", "rotp_the_fool:the_fool", null));
		for (Row row : rows) {
			if (row.module != null && (addons == null || !Files.isDirectory(addons.resolve(row.module)))) continue;
			Path assets = row.module == null ? CORE_ASSETS : addons.resolve(row.module).resolve("src/main/resources/assets");
			String[] skin = row.skin.split(":");
			String[] stand = row.stand.split(":");
			Path anim = assets.resolve(skin[0]).resolve("stand_skins").resolve(skin[1]).resolve("assets").resolve(stand[0])
					.resolve("animations").resolve(stand[1] + ".animation.json");
			if (!Files.isRegularFile(anim)) continue;
			for (String name : readJson(anim).getAsJsonObject("animations").keySet()) {
				if (!BLOWS.contains(name.replace("armsOnly_", ""))) continue;
				RigAndClip rig = load(new Row(row.module, row.skin, row.stand, name, null), addons, generic);
				HumanoidArm striking = rig.clip.strikingArm();
				if (striking == null || armOf(rig.root, striking) == null) continue;
				float seconds = Float.isNaN(rig.clip.blowSeconds()) ? 0 : rig.clip.blowSeconds();
				float[] size = sizeOf(row, addons);
				boolean needsLook = !rig.clip.armFollowsLook(striking);
				StringBuilder shares = new StringBuilder();
				int brought = 0;
				float level = 0;
				for (float pitch : new float[] { 0, -20, -40, -50, -60, -80, 20, 40, 50, 60, 80 }) {
					AfterimageArm arm = AfterimageArm.of(rig.root, armOf(rig.root, striking), null);
					float[] share = new float[2];
					for (int now = 0; now < 2; now++) {
						ArmsModePlace place = new ArmsModePlace(size[0], size[1], ARMS_ALONE, USERS_EYE, pitch, false, true, false,
								now == 1 && needsLook);
						poseAsDrawn(rig.root, arm, rig.clip, AnimMolangVariables.set(pitch, 0, 0), seconds, place, false);
						if (now == 1) {
							float overTheBar = Above.beforeTheSkillBar(place, List.of(arm.drawn()), USUAL_SCREEN);
							for (GuardInView.Move move : GuardInView.ofBlow(place, List.of(arm.drawn()), true, USUAL_SCREEN.skillBar())) {
								arm.bringIntoView(move, 1);
								brought++;
								if (overTheBar > 0) {
									float left = Above.beforeTheSkillBar(place, List.of(arm.drawn()), USUAL_SCREEN);
									String at = row.skin + " " + name + " " + striking + " pitch " + pitch + ": covered " + overTheBar + " of the skill bar's ground, now "
											+ left + ", " + move;
									System.out.println("BAR " + at);
									if (pitch <= -20 && left > 0) errors.add("before the skill bar, " + at);
								}
							}
							if (pitch < 0 && Above.beforeTheSkillBar(place, List.of(arm.drawn()), USUAL_SCREEN) > 0) {
								System.out.println("BAR " + row.skin + " " + name + " " + striking + " pitch " + pitch + ": stays before the skill bar");
							}
						}
						share[now] = Above.share(Above.hit(place, List.of(arm.drawn()), GuardInView.SIDE, -GuardInView.SIDE));
						if (now == 1 && pitch <= -20) {
							verifyTheBarOnOtherScreens(row.skin + " " + name + " pitch " + pitch, rig, striking, seconds, place, otherScreens, errors);
						}
					}
					shares.append(String.format(java.util.Locale.ROOT, " %.0f:%.1f/%.1f", pitch, share[0] * 100, share[1] * 100));
					if (pitch == 0) level = share[1];
					String at = row.skin + " " + name + " pitch " + pitch + ": " + share[0] + ", now " + share[1];
					if (pitch == 0 && share[0] > 0.01F && share[1] != share[0]) errors.add("moved though it is seen, " + at);
					// heavy ones of some rigs strike short or low, and steeply up the shoulder is behind the eye
					if (level > 0.05F && Math.abs(pitch) <= 40 && !name.contains("heavy") && !name.equals("finisher") && share[1] < NOT_SEEN) {
						errors.add("not seen, " + at);
					}
				}
				System.out.println("LOOK " + row.skin + " " + name + (needsLook ? " turned" : " itself") + shares + " brought " + brought);
			}
		}
		System.out.println("SCREENS " + otherScreens);
		check(errors.isEmpty(), "Blows out of the view: " + errors.size() + "\n" + String.join("\n", errors));
	}

	/** The highest of a box's points that show no further to a side than that, as height over distance. */
	private static float highestInView(ArmsModePlace place, Vector3f[] box, float side) {
		float highest = Float.NEGATIVE_INFINITY;
		int steps = 40;
		// its surface is enough, and the highest of it lies on an edge or where the side cuts a face
		for (int axis = 0; axis < 3; axis++) {
			for (int end = 0; end <= 1; end++) {
				for (int i = 0; i <= steps; i++) {
					for (int k = 0; k <= steps; k++) {
						float[] at = { (float) i / steps, (float) k / steps };
						float x = axis == 0 ? end : at[0];
						float y = axis == 1 ? end : at[axis == 0 ? 0 : 1];
						float z = axis == 2 ? end : at[1];
						Vector3f point = new Vector3f(box[0]).fma(x, new Vector3f(box[1]).sub(box[0])).fma(y, new Vector3f(box[2]).sub(box[0]))
								.fma(z, new Vector3f(box[4]).sub(box[0]));
						place.inView(point, point);
						if (point.z > 0.05F && Math.abs(point.x) <= side * point.z) highest = Math.max(highest, point.y / point.z);
					}
				}
			}
		}
		return highest;
	}

	/** After a barrage as well something of the arms is seen for the ticks they rest, whichever stroke it ended with. */
	private static void verifyTheBarrageStays(Path addons) throws IOException {
		JsonObject generic = readJson(CORE_ASSETS.resolve(CORE_NS).resolve("animations/stand_default.animation.json"))
				.getAsJsonObject("animations");
		List<String> errors = new ArrayList<>();
		for (Row row : SKINS) {
			if (row.module != null && (addons == null || !Files.isDirectory(addons.resolve(row.module)))) continue;
			RigAndClip rig = load(row, addons, generic);
			float[] size = sizeOf(row, addons);
			ArmsModePlace place = new ArmsModePlace(size[0], size[1], ARMS_ALONE, USERS_EYE, 0, false, true, false, false);
			List<AfterimageArm> arms = new ArrayList<>();
			for (HumanoidArm side : HumanoidArm.values()) {
				ModelPart part = armOf(rig.root, side);
				if (part != null) arms.add(AfterimageArm.of(rig.root, part, null));
			}
			poseAsDrawn(rig.root, arms.get(0), rig.clip, AnimMolangVariables.set(0, 0, 0), rig.clip.furthestOutSeconds(), place, false);
			for (AfterimageArm other : arms.subList(1, arms.size())) {
				other.setPlace(place);
				other.moveToPlace();
			}
			List<GuardInView.Move> moves = GuardInView.of(place, arms.stream().map(AfterimageArm::drawn).toList());
			for (int i = 0; i < moves.size(); i++) arms.get(i).bringIntoView(moves.get(i), 1);
			float highest = Float.NEGATIVE_INFINITY;
			for (AfterimageArm arm : arms) {
				if (arm.drawn().forearm() != null) highest = Math.max(highest, highestInView(place, arm.drawn().forearm(), GuardInView.SIDE));
			}
			if (highest < GuardInView.SEEN - 0.01F) errors.add(row.skin + " rests from its barrage at " + highest);
			System.out.println("BARRAGE " + row.skin + " " + (moves.isEmpty() ? "as it is" : moves) + ", forearms at " + highest);
		}
		check(errors.isEmpty(), "Barrages: " + errors.size() + "\n" + String.join("\n", errors));
	}

	/** Owner, R778 #802: after a blow the arm stays out for a moment, then draws back to the shoulder. */
	private static void verifyTheBlowStays() throws IOException {
		JsonObject generic = readJson(CORE_ASSETS.resolve(CORE_NS).resolve("animations/stand_default.animation.json"))
				.getAsJsonObject("animations");
		for (String clip : new String[] { "armsOnly_punch", "armsOnly_punch2", "punch", "heavy_punch" }) {
			RigAndClip rig = load(new Row(null, CORE_NS + ":star_platinum", CORE_NS + ":star_platinum", clip, null), null, generic);
			HumanoidArm striking = rig.clip.strikingArm();
			check(striking != null && striking == (clip.endsWith("2") || clip.equals("punch") ? HumanoidArm.LEFT : HumanoidArm.RIGHT),
					clip + " strikes with " + striking);
			float held = rig.clip.blowSeconds();
			AfterimageArm arm = AfterimageArm.of(rig.root, armOf(rig.root, striking), null);
			ArmsModePlace place = new ArmsModePlace(SP_SIZE, SP_SIZE, ARMS_ALONE, USERS_EYE, 0, false, true, false, false);
			arm.setPlace(place);
			arm.pose(rig.clip, AnimMolangVariables.set(0, 0, 0), held);
			float ahead = 0;
			for (Vector3f corner : arm.drawn().forearm()) ahead = Math.max(ahead, place.inView(corner, new Vector3f()).z);
			check(!Float.isNaN(held) && held < rig.clip.lengthInSeconds && ahead > 0.7F,
					clip + " stays at " + held + " s, its fist " + ahead + " blocks ahead");
		}
	}

	private static final float SP_SIZE = ClientUtil.PLAYER_RENDER_SCALE * 0.7F / ClientUtil.DEFAULT_STAND_WIDTH;

	private static Vector3f direction(AfterimageArm arm) {
		PoseStack pose = new PoseStack();
		arm.enter(pose).translateAndRotate(pose);
		return pose.last().pose().transformDirection(new Vector3f(0, 1, 0)).normalize();
	}

	/** In blocks, over the corners, the edges' middles and the middles of the faces drawn. */
	private static float nearestToTheEye(AfterimageArm arm, float[] size) {
		Recorder drawn = new Recorder();
		PoseStack pose = new PoseStack();
		pose.scale(size[0], size[1], size[0]);
		arm.enter(pose).render(pose, drawn, 0, 0);
		Vector3f eye = new Vector3f(0, 1.501F * size[1] - USERS_EYE, (float) ARMS_ALONE.z);
		float nearest = Float.MAX_VALUE;
		for (int face = 0; face + 3 < drawn.vertices.size(); face += 4) {
			Vector3f middle = new Vector3f();
			for (int corner = 0; corner < 4; corner++) {
				Vector3f a = drawn.vertices.get(face + corner);
				Vector3f b = drawn.vertices.get(face + (corner + 1) % 4);
				middle.add(a.x / 4, a.y / 4, a.z / 4);
				nearest = Math.min(nearest, Math.min(a.distance(eye), new Vector3f(a).lerp(b, 0.5F).distance(eye)));
			}
			nearest = Math.min(nearest, middle.distance(eye));
		}
		return nearest;
	}

	private static RigAndClip load(Row row, Path addons, JsonObject generic) throws IOException {
		Path assets = row.module == null ? CORE_ASSETS : addons.resolve(row.module).resolve("src/main/resources/assets");
		String[] skin = row.skin.split(":");
		String[] stand = row.stand.split(":");
		Path base = assets.resolve(skin[0]).resolve("stand_skins").resolve(skin[1]).resolve("assets").resolve(stand[0]);
		ModelPart root = null;
		Path geo = base.resolve("geo").resolve(stand[1] + ".geo.json");
		if (Files.isRegularFile(geo)) {
			root = ParseModEntityModel.parse(readJson(geo), ModelFormat.GECKO).bakeRoot();
		}
		else {
			for (String extension : new String[] { ".bbmodel", ".bb.json" }) {
				Path bb = base.resolve("bb").resolve(stand[1] + extension);
				if (Files.isRegularFile(bb)) {
					root = ParseModEntityModel.parse(readJson(bb), ModelFormat.GENERIC).bakeRoot();
					break;
				}
			}
		}
		check(root != null, row.skin + ": no model file for " + row.stand);
		Path anim = base.resolve("animations").resolve(stand[1] + ".animation.json");
		String clipName = row.clip != null ? row.clip : "barrage";
		JsonObject clips = Files.isRegularFile(anim) ? readJson(anim).getAsJsonObject("animations") : null;
		JsonObject clipJson = clips != null && clips.has(clipName) ? clips.getAsJsonObject(clipName) : null;
		check(clipJson != null || row.clip == null, row.skin + ": no clip " + clipName);
		RotpAnimDefinition clip = ParseGeckoAnims.parseAnim(clipJson != null ? clipJson : generic.getAsJsonObject("barrage"));
		String swing = null;
		if (clip.instructionTimelines.hasStringTimeline(RotpAnimDefinition.TimelineKeys.BARRAGE)) {
			swing = firstSwing(clip);
		}
		int[] bones = { 0 };
		countBones(root, bones);
		return new RigAndClip(root, clip, swing, bones[0]);
	}

	private static String firstSwing(RotpAnimDefinition clip) {
		for (float t = 0; t <= clip.lengthInSeconds; t += 0.01F) {
			String value = clip.instructionTimelines.getStringTimelineVal(RotpAnimDefinition.TimelineKeys.BARRAGE, t);
			if (value != null) {
				return value;
			}
		}
		return null;
	}

	private static void countBones(ModelPart part, int[] bones) {
		bones[0]++;
		for (ModelPart child : part.children.values()) {
			countBones(child, bones);
		}
	}

	private static ModelPart armOf(ModelPart root, HumanoidArm side) {
		ModelPart arm = find(root, side == HumanoidArm.LEFT ? "left_arm" : "right_arm");
		return arm != null ? arm : find(root, side == HumanoidArm.LEFT ? "leftArm" : "rightArm");
	}

	private static JsonObject readJson(Path path) throws IOException {
		return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException(message);
		}
	}

	private static final class Recorder implements VertexConsumer {
		final List<Vector3f> vertices = new ArrayList<>();

		@Override public VertexConsumer addVertex(float x, float y, float z) { vertices.add(new Vector3f(x, y, z)); return this; }
		@Override public VertexConsumer setColor(int red, int green, int blue, int alpha) { return this; }
		@Override public VertexConsumer setUv(float u, float v) { return this; }
		@Override public VertexConsumer setUv1(int u, int v) { return this; }
		@Override public VertexConsumer setUv2(int u, int v) { return this; }
		@Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
	}
}
