package rotp.core.client.entityanim;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.joml.Vector3f;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.client.entityanim.barrage.BarrageSwings;
import rotp.core.client.entityanim.gecko.ParseGeckoAnims;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;

import net.minecraft.resources.ResourceLocation;

/**
 * The core's side of an add-on's clip on a Stand, through the real clip parser and clip player: which clip a request
 * selects (numbered variants, a 0 or an overflowing number selecting none instead of failing the frame), the arms-only
 * clip first, the arms-only trunk rule on the add-on's pose, no add-on frame left for a punch combo to blend from, the
 * Stand's own perform pose ending under the add-on's clip as it would have shown, and missing clips reported a bounded
 * number of times. Not the drawn game.
 */
public final class AddonStandOverrideSmokeTest {
	private static final float EPSILON = 1.0E-4F;

	private AddonStandOverrideSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		KeyframesMolangEngine.init();
		selectors();
		clips();
		armsOnlyTrunk();
		noComboHistory();
		performPose();
		missingReportsAreBounded();
		System.out.println("Addon Stand override smoke test passed: selectors, clips, arms-only trunk, combo history, "
				+ "perform pose, missing reports");
	}

	private static void selectors() {
		selects("strike", "strike", 0);
		selects("strike1", "strike", 0);
		selects("strike2", "strike", 1);
		selects("strike01", "strike", 0);
		selects("strike2147483647", "strike", Integer.MAX_VALUE - 1);
		check(AddonStandOverride.selector("strike0") == null, "strike0 selects a variant (index -1)");
		check(AddonStandOverride.selector("strike2147483648") == null, "a number past the int range selects a variant");
		check(AddonStandOverride.selector("strike99999999999999999999") == null, "a 20-digit number selects a variant");
		check(AddonStandOverride.selector("2") == null, "a name of digits only selects a variant");
	}

	private static void selects(String animation, String name, int index) {
		ActionAnimIdentifier selector = AddonStandOverride.selector(animation);
		check(selector != null && selector.name().equals(name) && selector.index() == index && !selector.isIdle(),
				animation + " selects " + selector + ", not " + name + " #" + index);
	}

	private static void clips() {
		RotpAnimDefinition strike1 = clip(rotationClip("body", 10));
		RotpAnimDefinition strike2 = clip(rotationClip("body", 20));
		RotpAnimDefinition wave = clip(rotationClip("right_arm", 30));
		RotpAnimDefinition armsOnlyWave = clip(rotationClip("right_arm", 40));
		AnimationSet.Builder builder = new AnimationSet.Builder();
		builder.putNamedAnim("strike1", strike1);
		builder.putNamedAnim("strike2", strike2);
		builder.putNamedAnim("wave", wave);
		builder.putNamedAnim("armsOnly_wave", armsOnlyWave);
		AnimationSet set = builder.build();

		check(AddonStandOverride.clip(set, "strike0", false) == null, "strike0 found a clip");
		check(AddonStandOverride.clip(set, "strike2147483648", false) == null, "an overflowing number found a clip");
		check(AddonStandOverride.clip(set, "strike1", false) == strike1, "strike1 is not the first variant");
		check(AddonStandOverride.clip(set, "strike2", false) == strike2, "strike2 is not the second variant");
		check(AddonStandOverride.clip(set, "strike", false) == strike1, "strike is not the first variant");
		check(AddonStandOverride.clip(set, "wave", false) == wave, "wave is not the full-body clip");
		check(AddonStandOverride.clip(set, "wave", true) == armsOnlyWave, "an arms-only Stand did not get armsOnly_wave");
		check(AddonStandOverride.clip(set, "strike2", true) == strike2,
				"an arms-only Stand with no armsOnly_ clip did not fall back to the clip itself");
		check(AddonStandOverride.clip(set, "missing", false) == null, "a missing clip was found");
		check(AddonStandOverride.clip(null, "strike1", false) == null, "a missing animation set found a clip");
	}

	private static void armsOnlyTrunk() {
		// a full-body clip that shifts and leans the trunk, turns it, and raises the right arm
		RotpAnimDefinition anim = clip(parse("""
				{ "animation_length": 1.0, "bones": {
				  "body": { "position": { "0.0": [0, 4, 2] }, "rotation": { "0.0": [20, 30, 10] } },
				  "torso": { "position": { "0.0": [1, 0, 0] }, "rotation": { "0.0": [15, -20, 5] } },
				  "right_arm": { "position": { "0.0": [0, 1, 0] }, "rotation": { "0.0": [-80, 0, 15] } } } }"""));
		AnimMolangVariables molang = AnimMolangVariables.set(0, 0, 0);
		AnimFramePose.ModelPartFrame bodyFull = copy(AddonStandOverride.pose(anim, molang, 5, false, null), "body");
		AnimFramePose.ModelPartFrame torsoFull = copy(AddonStandOverride.pose(anim, molang, 5, false, null), "torso");
		AnimFramePose.ModelPartFrame armFull = copy(AddonStandOverride.pose(anim, molang, 5, false, null), "right_arm");
		check(bodyFull.positionOffset.length() > 0.1F && Math.abs(bodyFull.rotationOffset.x) > 0.1F,
				"Fixture: the full-body pose does not shift and lean the body");
		AnimFramePose.ModelPartFrame body = copy(AddonStandOverride.pose(anim, molang, 5, true, null), "body");
		AnimFramePose.ModelPartFrame torso = copy(AddonStandOverride.pose(anim, molang, 5, true, null), "torso");
		AnimFramePose.ModelPartFrame arm = copy(AddonStandOverride.pose(anim, molang, 5, true, null), "right_arm");
		check(body.positionOffset.length() < EPSILON && torso.positionOffset.length() < EPSILON,
				"an arms-only Stand's trunk still shifts under an add-on's clip");
		check(Math.abs(body.rotationOffset.x) < EPSILON && Math.abs(body.rotationOffset.z) < EPSILON
				&& Math.abs(torso.rotationOffset.x) < EPSILON && Math.abs(torso.rotationOffset.z) < EPSILON,
				"an arms-only Stand's trunk still leans under an add-on's clip");
		check(Math.abs(body.rotationOffset.y - bodyFull.rotationOffset.y) < EPSILON
				&& Math.abs(torso.rotationOffset.y - torsoFull.rotationOffset.y) < EPSILON,
				"an arms-only Stand's trunk lost its turn under an add-on's clip");
		check(arm.positionOffset.distance(armFull.positionOffset) < EPSILON
				&& arm.rotationOffset.distance(armFull.rotationOffset) < EPSILON,
				"the arms-only trunk rule changed the arm's own pose");
	}

	private static void noComboHistory() {
		FakeAnimatedEntity stand = new FakeAnimatedEntity();
		AnimFramePose nativeFrame = new AnimFramePose();
		nativeFrame.getForModelPart("right_arm").rotationOffset.set(1, 2, 3);
		stand.jojo_ripples$setModelPose(AnimatedEntity.PoseType.UNMODIFIED, nativeFrame);
		stand.jojo_ripples$setModelPose(AnimatedEntity.PoseType.FINAL, nativeFrame);
		AddonStandOverride.keepOutOfComboHistory(stand);
		// what LivingComponentAction saves as a chained punch's previous frame
		check(stand.jojo_ripples$getModelPose(AnimatedEntity.PoseType.UNMODIFIED) == null,
				"a punch chained under an add-on's clip would blend from the add-on's frame");
		check(stand.jojo_ripples$getModelPose(AnimatedEntity.PoseType.FINAL) == nativeFrame,
				"keeping the add-on's frame out of the combo history touched the drawn pose");
	}

	private static void performPose() {
		Path root = Path.of(System.getProperty("user.dir"));
		JsonObject defaults = read(root.resolve("src/main/resources/assets/jojo_ripples/animations/stand_default.animation.json"))
				.getAsJsonObject("animations");
		RotpAnimDefinition sectioned = ParseGeckoAnims.parseAnim(defaults.getAsJsonObject("grab_throw"));
		RotpAnimDefinition plain = clip(rotationClip("body", 10));
		check(sectioned.instructionTimelines.phases != null, "Fixture: grab_throw has no action sections");
		check(plain.instructionTimelines.phases == null, "Fixture: the plain clip has action sections");

		FakePerformPose state = new FakePerformPose("time_stop");
		AddonStandOverride.keepPerformPoseCurrent(state, action -> new AddonStandOverride.NativeClip(sectioned, 0.1F));
		check(!state.ended, "a perform pose still playing its section was ended under an add-on's clip");

		AddonStandOverride.keepPerformPoseCurrent(state,
				action -> new AddonStandOverride.NativeClip(sectioned, sectioned.lengthInSeconds));
		check(state.ended, "a perform pose whose clip has played out survived the add-on's clip");

		state = new FakePerformPose("time_stop");
		AddonStandOverride.keepPerformPoseCurrent(state, action -> new AddonStandOverride.NativeClip(plain, 0.0F));
		check(state.ended, "a perform pose drawn with a clip that has no sections survived the add-on's clip");

		state = new FakePerformPose("time_stop");
		AddonStandOverride.keepPerformPoseCurrent(state, action -> null);
		check(state.ended, "a perform pose with no clip on this skin survived the add-on's clip");

		// the Stand's own slot took an action (a guard) under the add-on's clip: asking drops the pose, nothing to end
		state = new FakePerformPose(null);
		boolean[] looked = new boolean[1];
		AddonStandOverride.keepPerformPoseCurrent(state, action -> {
			looked[0] = true;
			return null;
		});
		check(state.asked && !looked[0] && !state.ended,
				"a perform pose the Stand's own task replaced was not asked for (and so dropped) under the add-on's clip");
	}

	private static void missingReportsAreBounded() {
		ResourceLocation set = ResourceLocation.fromNamespaceAndPath("rotp_test", "missing_moves");
		check(AddonStandOverride.reportMissing(set, "never_there"), "a first missing clip was not reported");
		check(!AddonStandOverride.reportMissing(set, "never_there"), "the same missing clip was reported twice");
		for (int i = 0; i < AddonStandOverride.MAX_MISSING_REPORTS + 20; i++) {
			AddonStandOverride.reportMissing(set, "generated_name_" + i);
		}
		check(AddonStandOverride.missingReports() == AddonStandOverride.MAX_MISSING_REPORTS,
				"missing clip reports are not bounded: " + AddonStandOverride.missingReports());
		check(!AddonStandOverride.reportMissing(set, "one_more"), "a report past the bound was logged");
	}

	private static final class FakePerformPose implements AddonStandOverride.PerformPoseState<String> {
		private final String action;
		boolean asked;
		boolean ended;

		FakePerformPose(String action) {
			this.action = action;
		}

		@Override
		public String current() {
			asked = true;
			return ended ? null : action;
		}

		@Override
		public void end() {
			ended = true;
		}
	}

	private static final class FakeAnimatedEntity implements AnimatedEntity {
		private AnimFramePose finalPose;
		private AnimFramePose unmodifiedPose;

		@Override
		public void jojo_ripples$setModelPose(PoseType poseType, AnimFramePose pose) {
			if (poseType == PoseType.UNMODIFIED) {
				unmodifiedPose = pose;
			}
			else {
				finalPose = pose;
			}
		}

		@Override
		public AnimFramePose jojo_ripples$getModelPose(PoseType poseType) {
			return poseType == PoseType.UNMODIFIED ? unmodifiedPose : finalPose;
		}

		@Override
		public BarrageSwings jojo_ripples$getBarrageSwings() {
			return null;
		}

		@Override
		public boolean jojo_ripples$crouchDisabled() {
			return false;
		}
	}

	private static AnimFramePose.ModelPartFrame copy(AnimFramePose pose, String bone) {
		AnimFramePose.ModelPartFrame frame = pose.getIfPresent(bone);
		check(frame != null, "Fixture: the pose has no " + bone);
		AnimFramePose.ModelPartFrame copy = new AnimFramePose.ModelPartFrame();
		copy.positionOffset = new Vector3f(frame.positionOffset);
		copy.rotationOffset = new Vector3f(frame.rotationOffset);
		return copy;
	}

	private static String rotationClip(String bone, float degrees) {
		return "{ \"animation_length\": 1.0, \"bones\": { \"" + bone + "\": { \"rotation\": { \"0.0\": [" + degrees
				+ ", 0, 0] } } } }";
	}

	private static RotpAnimDefinition clip(String json) {
		return clip(parse(json));
	}

	private static RotpAnimDefinition clip(JsonObject json) {
		return ParseGeckoAnims.parseAnim(json);
	}

	private static JsonObject parse(String json) {
		return JsonParser.parseString(json).getAsJsonObject();
	}

	private static JsonObject read(Path file) {
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + file, e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
