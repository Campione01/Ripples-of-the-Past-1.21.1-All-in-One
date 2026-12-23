package rotp.core.client.entityanim;

import static net.minecraft.world.entity.HumanoidArm.LEFT;
import static net.minecraft.world.entity.HumanoidArm.RIGHT;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.api.stand.StandWeaponProfile;
import rotp.core.client.entityanim.StandWeaponClips.Look;
import rotp.core.client.entityanim.gecko.ParseGeckoAnims;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.fml.loading.LoadingModList;

/**
 * The clips of a Stand that holds a weapon it knows how to fight with: which clip of the weapon's plays for a request, and
 * what becomes of the Stand's own clip where the weapon has none. The Stands' own clips are the core's files.
 */
public final class StandWeaponClipsSmokeTest {
	private static final Path SKINS = Path.of("src/main/resources/assets/jojo_ripples/stand_skins");
	private static final float EPS = 1.0E-4F;
	private static final Look ANY_STAND = new Look(false, true, true, false);
	private static final Look CHARIOT = new Look(true, true, true, false);
	private static final Supplier<RotpAnimDefinition> NOT_ASKED = () -> {
		throw new IllegalStateException("this clip needs no stance, and was asked for one");
	};

	private StandWeaponClipsSmokeTest() {}

	public static void main(String[] args) throws IOException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		KeyframesMolangEngine.init();
		verifyTheWeaponsClips();
		verifySilverChariotsLooks();
		verifyTheWeaponsOwnSet();
		verifyStrikingArms();
		verifyUsualClips();
		verifySilverChariotsOwnClips();
		verifyBarrages();
		verifyMirroring();
		System.out.println("Stand weapon clip checks passed");
	}

	// ---- which clip of the weapon's

	private static void verifyTheWeaponsClips() {
		AnimationSet skin = set("idle", "punch", "punch2", "barrage", "guard", "sweeping_attack", "blade_idle", "blade_punch_right",
				"blade_punch_right2", "blade_punch_left", "blade_barrage", "blade_heavyPunch", "armsOnly_blade_punch_right");
		StandWeaponClips right = clips(RIGHT, ANY_STAND, List.of(skin), List.of());
		plays(right, skin, "punch", RIGHT, "blade_punch_right");
		plays(right, skin, "punch2", RIGHT, "blade_punch_right2");
		plays(right, skin, "punch", LEFT, "blade_punch_left");
		plays(right, skin, "punch_left", LEFT, "blade_punch_left");
		plays(right, skin, "barrage", null, "blade_barrage");
		plays(right, skin, "idle", null, "blade_idle");
		// by another of its names, but not over a clip the Stand has for the move itself
		plays(right, skin, "melee_barrage", null, "blade_barrage");
		plays(right, skin, "heavy_punch", RIGHT, "blade_heavyPunch");
		plays(right, skin, "sweeping_attack", RIGHT, null);
		plays(right, skin, "block", null, null);
		plays(right, skin, "grab_punch", RIGHT, null);
		plays(right, skin, "my_stand_punch", RIGHT, "blade_punch_right");

		StandWeaponClips left = clips(LEFT, ANY_STAND, List.of(skin), List.of());
		plays(left, skin, "punch", LEFT, "blade_punch_right mirrored");
		plays(left, skin, "punch", RIGHT, "blade_punch_left mirrored");
		plays(left, skin, "idle", null, "blade_idle mirrored");

		StandWeaponClips armsOnly = clips(RIGHT, new Look(false, true, true, true), List.of(skin), List.of());
		plays(armsOnly, skin, "punch", RIGHT, "armsOnly_blade_punch_right");
		plays(armsOnly, skin, "punch", LEFT, "blade_punch_left");

		StandWeaponClips plain = new StandWeaponClips(StandWeaponProfile.builder().build(), RIGHT, ANY_STAND, List.of(skin), List.of(skin));
		plays(plain, skin, "punch", RIGHT, null);
		plays(plain, skin, "idle", null, null);
	}

	private static void verifySilverChariotsLooks() {
		AnimationSet skin = set("idle", "no_armor_idle", "light_attack", "melee_barrage", "blade_idle", "blade_no_armor_idle", "blade_no_rapier_idle",
				"blade_light_attack_right", "blade_light_attack_left", "blade_no_armor_light_attack_right", "blade_melee_barrage", "blade_no_armor_melee_barrage");
		StandWeaponClips armed = clips(RIGHT, CHARIOT, List.of(skin), List.of());
		plays(armed, skin, "idle", null, "blade_idle");
		plays(armed, skin, "light_attack", LEFT, "blade_light_attack_left");
		StandWeaponClips noArmor = clips(RIGHT, new Look(true, true, false, false), List.of(skin), List.of());
		plays(noArmor, skin, "no_armor_idle", null, "blade_no_armor_idle");
		plays(noArmor, skin, "light_attack", RIGHT, "blade_no_armor_light_attack_right");
		plays(noArmor, skin, "light_attack", LEFT, "blade_light_attack_left");
		plays(noArmor, skin, "melee_barrage", null, "blade_no_armor_melee_barrage");
		StandWeaponClips noRapier = clips(RIGHT, new Look(true, false, true, false), List.of(skin), List.of());
		plays(noRapier, skin, "idle", null, "blade_no_rapier_idle");
		plays(noRapier, skin, "light_attack", RIGHT, "blade_light_attack_right");
		StandWeaponClips neither = clips(RIGHT, new Look(true, false, false, false), List.of(skin), List.of());
		plays(neither, skin, "no_armor_idle", null, "blade_no_rapier_idle");
		plays(neither, skin, "melee_barrage", null, "blade_no_armor_melee_barrage");
	}

	private static void verifyTheWeaponsOwnSet() {
		AnimationSet weapons = set("blade_punch_right", "blade_idle", "blade_sweeping_attack");
		AnimationSet skin = set("idle", "sweeping_attack", "blade_idle");
		StandWeaponClips clips = clips(RIGHT, ANY_STAND, List.of(skin), List.of(weapons));
		plays(clips, skin, "idle", null, "blade_idle");
		plays(clips, weapons, "punch", RIGHT, "blade_punch_right");
		plays(clips, weapons, "sweeping_attack", RIGHT, "blade_sweeping_attack");
		StandWeaponClips withoutAnyOfItsOwn = clips(RIGHT, ANY_STAND, List.of(), List.of(weapons));
		plays(withoutAnyOfItsOwn, weapons, "punch", RIGHT, "blade_punch_right");
		plays(withoutAnyOfItsOwn, weapons, "barrage", null, null);
	}

	private static StandWeaponClips clips(HumanoidArm weaponArm, Look look, List<AnimationSet> skinSets, List<AnimationSet> weaponSets) {
		return new StandWeaponClips(StandWeaponProfile.builder().clipVariant("blade").build(), weaponArm, look, skinSets, weaponSets);
	}

	/** @param clip its name in the set, with " mirrored" behind it for its mirror image; null for the Stand's usual clip */
	private static void plays(StandWeaponClips clips, AnimationSet set, String request, @Nullable HumanoidArm arm, @Nullable String clip) {
		RotpAnimDefinition found = clips.variant(ActionAnimIdentifier.getOrCreate(request, false), arm,
				hasClip -> AnimationSet.portedActionClipName(request, "my_stand", "stand_kick", false, hasClip));
		String[] name = { found == null ? null : "a clip of another set" };
		set.namedAnimations.forEach((key, numbered) -> {
			for (int i = 0; i < numbered.size(); i++) {
				String numberedName = i > 0 ? key + (i + 1) : key;
				if (found == numbered.get(i)) name[0] = numberedName;
				else if (found == numbered.get(i).mirrored()) name[0] = numberedName + " mirrored";
			}
		});
		check(Objects.equals(name[0], clip), request + " with the " + arm + " arm plays " + name[0] + ", not " + clip);
	}

	private static AnimationSet set(String... names) {
		StringBuilder json = new StringBuilder("{\"animations\":{");
		for (int i = 0; i < names.length; i++) {
			json.append(i > 0 ? "," : "").append('"').append(names[i])
					.append("\":{\"animation_length\":1,\"bones\":{\"right_arm\":{\"rotation\":{\"0.0\":[").append(i).append(",0,0]}}}}");
		}
		AnimationSet.Builder builder = new AnimationSet.Builder();
		AnimationLoader.addAnimsToAnimSet(JsonParser.parseString(json.append("}}").toString()).getAsJsonObject(), builder, JojoMod.resLoc("test"));
		AnimationSet set = builder.build();
		check(set.allAnims().count() == names.length, "Fixture: " + set.allAnims().count() + " clips of " + names.length);
		return set;
	}

	// ---- what becomes of the Stand's own clip

	private static void verifyStrikingArms() throws IOException {
		strikesWith(LEFT, "star_platinum", "punch", "punch3");
		strikesWith(RIGHT, "star_platinum", "punch2", "punch4", "heavy_punch", "heavy_charged", "uppercut");
		strikesWith(LEFT, "crazy_diamond", "punch", "punch3", "finisher");
		strikesWith(RIGHT, "crazy_diamond", "punch2", "heavy_punch", "heavy_charged");
		strikesWith(RIGHT, "gold_experience", "punch", "heavy_punch");
		strikesWith(RIGHT, "silver_chariot", "light_attack", "no_armor_light_attack", "melee_barrage", "no_armor_melee_barrage");
		// both fists
		strikesWith(null, "gold_experience", "finisher");
		strikesWith(null, "star_platinum", "barrage");
	}

	private static void strikesWith(@Nullable HumanoidArm arm, String stand, String... clips) throws IOException {
		for (String clip : clips) {
			HumanoidArm read = clip(stand, clip).strikingArm();
			check(read == arm, clip + " of " + stand + " strikes with the " + arm + " arm, read as " + read);
		}
	}

	private static void verifyUsualClips() throws IOException {
		StandWeaponClips clips = clips(RIGHT, ANY_STAND, List.of(), List.of());
		RotpAnimDefinition ofTheLeft = clip("star_platinum", "punch");
		check(clips.usual(ofTheLeft, LEFT, NOT_ASKED) == ofTheLeft && clips.usual(ofTheLeft, null, NOT_ASKED) == ofTheLeft,
				"a clip that strikes with the right arm already was changed");
		check(clips.usual(ofTheLeft, RIGHT, NOT_ASKED) == ofTheLeft.mirrored() && ofTheLeft.mirrored().strikingArm() == RIGHT,
				"a clip of the other arm does not play mirrored");
		RotpAnimDefinition ofBoth = clip("gold_experience", "finisher");
		check(clips.usual(ofBoth, RIGHT, NOT_ASKED) == ofBoth, "a finisher with both fists was changed");
	}

	private static void verifySilverChariotsOwnClips() throws IOException {
		StandWeaponClips clips = clips(RIGHT, CHARIOT, List.of(), List.of());
		RotpAnimDefinition idle = clip("silver_chariot", "no_armor_idle");
		RotpAnimDefinition thrust = clip("silver_chariot", "light_attack");
		check(rotation(idle, "rapier", 0).length() > EPS && rotation(thrust, "rapier", 0).length() > EPS, "Fixture: the clips do not turn the rapier");
		RotpAnimDefinition stance = clips.usual(idle, null, NOT_ASKED);
		RotpAnimDefinition sword = clips.usual(thrust, RIGHT, () -> stance);
		RotpAnimDefinition rapier = clips.usual(thrust, LEFT, () -> stance);
		for (float time = 0; time <= thrust.lengthInSeconds; time += thrust.lengthInSeconds / 10) {
			swordArm(stance, idle, time, "the sword's arm stands as the rapier's did");
			rapierArm(stance, idle, time, "the rapier's arm stands as the mirror image");
			swordArm(sword, thrust, time, "the sword strikes as the rapier did");
			rapierArm(sword, idle, time, "the rapier's arm keeps the stance while the sword strikes");
			rapierArm(rapier, thrust, time, "the rapier strikes as the mirror image");
			swordArm(rapier, idle, time, "the sword's arm keeps the stance while the rapier strikes");
		}
		check(clips.usual(thrust, RIGHT, () -> stance) == sword && clips.usual(idle, null, NOT_ASKED) == stance,
				"the clip with two blades is made anew each time");

		StandWeaponClips alone = clips(RIGHT, new Look(true, false, true, false), List.of(), List.of());
		RotpAnimDefinition ofTheSword = alone.usual(thrust, RIGHT, NOT_ASKED);
		swordArm(ofTheSword, thrust, 0, "without the rapier the sword strikes as the rapier did");
		near(rotation(ofTheSword, "left_arm", 0), rotation(thrust, "left_arm", 0), "without the rapier the left arm moves as ever");
	}

	private static void swordArm(RotpAnimDefinition clip, RotpAnimDefinition madeForTheRapier, float time, String what) {
		near(rotation(clip, "right_arm", time), rotation(madeForTheRapier, "right_arm", time), what);
		near(rotation(clip, "right_item", time), rotation(madeForTheRapier, "rapier", time), what);
	}

	private static void rapierArm(RotpAnimDefinition clip, RotpAnimDefinition madeForTheRapier, float time, String what) {
		near(rotation(clip, "left_arm", time), mirrored(rotation(madeForTheRapier, "right_arm", time)), what);
		near(rotation(clip, "left_rapier", time), mirrored(rotation(madeForTheRapier, "rapier", time)), what);
	}

	private static void verifyBarrages() throws IOException {
		RotpAnimDefinition ofOne = clip("silver_chariot", "melee_barrage");
		RotpAnimDefinition idle = clip("star_platinum", "idle");
		StandWeaponClips both = clips(RIGHT, CHARIOT, List.of(), List.of());
		RotpAnimDefinition inTurn = both.usualBarrage(ofOne, null, true, () -> idle);
		float stroke = ofOne.armStrokeSeconds(RIGHT, 0);
		check(!Float.isNaN(stroke) && inTurn.armStrokeSeconds(RIGHT, 0) == stroke && inTurn.armStrokeSeconds(LEFT, 0) == stroke,
				"two blades do not both stroke in Silver Chariot's barrage: right " + inTurn.armStrokeSeconds(RIGHT, 0) + ", left "
						+ inTurn.armStrokeSeconds(LEFT, 0) + ", the rapier alone " + stroke);
		near(rotation(inTurn, "left_arm", stroke), mirrored(rotation(ofOne, "right_arm", stroke)), "the left blade's stroke is the right one's mirror image");
		StandWeaponClips alone = clips(RIGHT, new Look(true, false, true, false), List.of(), List.of());
		RotpAnimDefinition ofTheSword = alone.usualBarrage(ofOne, RIGHT, false, () -> idle);
		check(!Float.isNaN(ofTheSword.armStrokeSeconds(RIGHT, 0)) && Float.isNaN(ofTheSword.armStrokeSeconds(LEFT, 0)),
				"without the rapier the sword's arm does not barrage alone");

		StandWeaponClips clips = clips(RIGHT, ANY_STAND, List.of(), List.of());
		RotpAnimDefinition ofBoth = clip("star_platinum", "barrage");
		check(clips.usualBarrage(ofBoth, null, true, () -> idle) == ofBoth && clips.usualBarrage(ofBoth, null, false, () -> idle) == ofBoth,
				"a barrage of both arms was changed for hands that take turns");
		RotpAnimDefinition ofTheWeapon = clips.usualBarrage(ofBoth, RIGHT, false, () -> idle);
		check(ofTheWeapon.armStrokeSeconds(RIGHT, 0) == ofBoth.armStrokeSeconds(RIGHT, 0) && Float.isNaN(ofTheWeapon.armStrokeSeconds(LEFT, 0)),
				"the empty hand strikes in a barrage of the weapon's hand");
		near(rotation(ofTheWeapon, "left_arm", 0), rotation(idle, "left_arm", 0), "the empty hand's arm does not rest as in the idle");
	}

	private static void verifyMirroring() {
		String[][] bones = { { "left_arm", "right_arm" }, { "left_arm_bend", "right_arm_bend" }, { "leftArm", "rightArm" }, { "leftForeArm", "rightForeArm" },
				{ "left hand", "right hand" }, { "loincloth_left", "loincloth_right" }, { "left_rapier", "rapier" }, { "left_rapier_blade", "rapier_blade" },
				{ "head", "head" }, { "leftovers", "leftovers" } };
		for (String[] pair : bones) {
			check(AnimationMirror.otherHandBone(pair[0]).equals(pair[1]) && AnimationMirror.otherHandBone(pair[1]).equals(pair[0]),
					pair[0] + " mirrors to " + AnimationMirror.otherHandBone(pair[0]) + ", " + pair[1] + " to " + AnimationMirror.otherHandBone(pair[1]));
		}
		RotpAnimDefinition looks = ParseGeckoAnims.parseAnim(JsonParser.parseString("{\"animation_length\":1,\"bones\":{"
				+ "\"right_arm\":{\"rotation\":{\"0.0\":[\"query.head_x_rotation - 90\",\"query.head_y_rotation\",15]}},"
				+ "\"head\":{\"rotation\":{\"0.0\":[\"query.head_x_rotation\",\"query.head_y_rotation\",0]}}}}").getAsJsonObject());
		Vector3f head = rotation(looks, "head", 0, 10, 20);
		Vector3f mirroredHead = rotation(looks.mirrored(), "head", 0, 10, 20);
		check(head.length() > 0.1F, "Fixture: the head does not follow the look");
		near(mirroredHead, head, "in the mirrored clip the head still turns to the side the Stand looks to");
		near(rotation(looks.mirrored(), "left_arm", 0, 10, 20), mirrored(rotation(looks, "right_arm", 0, 10, -20)),
				"an arm that follows the look points to the other side in the mirrored clip");
		near(rotation(looks, "head", 0, 10, 20), head, "the mirrored clip left the look turned over");
		check(looks.mirrored().mirrored() == looks, "a clip mirrored twice is another clip");
	}

	// ---- fixture

	private static RotpAnimDefinition clip(String stand, String name) throws IOException {
		Path file = SKINS.resolve(stand).resolve("assets/jojo_ripples/animations").resolve(stand + ".animation.json");
		JsonObject clips = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("animations");
		check(clips.has(name), "Fixture: " + stand + " has no clip " + name);
		return ParseGeckoAnims.parseAnim(clips.getAsJsonObject(name));
	}

	private static Vector3f rotation(RotpAnimDefinition clip, String bone, float seconds) {
		return rotation(clip, bone, seconds, 0, 0);
	}

	private static Vector3f rotation(RotpAnimDefinition clip, String bone, float seconds, float xRot, float yRot) {
		AnimFramePose pose = clip.calcAnimPose(AnimMolangVariables.set(xRot, yRot, 0), null, seconds, 1, new AnimFramePose(), new Vector3f());
		ModelPartFrame frame = pose.getIfPresent(bone);
		return frame != null ? new Vector3f(frame.rotationOffset) : new Vector3f();
	}

	private static Vector3f mirrored(Vector3f rotation) {
		return new Vector3f(rotation.x, -rotation.y, -rotation.z);
	}

	private static void near(Vector3f got, Vector3f expected, String what) {
		check(got.distance(expected) < EPS, what + ": expected " + expected + ", got " + got);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException(message);
		}
	}
}
