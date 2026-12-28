package rotp.core.client.standskin;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import org.joml.Vector3f;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.client.entityanim.HeadChestLimitPaths;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.StandHeadChestLimit;
import rotp.core.client.entityanim.gecko.ParseGeckoAnims;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.util.functions.MathUtil;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;

/**
 * "head_chest_limit" in skin.json: read as a number of degrees, inherited from the default skin, and applied to a pose
 * from a real clip whose head is already twisted away from the chest (the shape of a Stand idle with a chest turn and a head
 * counter-turn): the head's turn against the chest stops at the limit on both sides, the body takes the rest, the head keeps
 * its direction, pitch and clips inside the limit are untouched. The same on the add-on override clip path and on the
 * no-clip fallback pose of the model's head and body parts. Not the drawn game.
 */
public final class HeadChestLimitSmokeTest {
	private static final float LIMIT = 60F;
	private static final float TWISTED_HEAD = -57.5F;
	private static final float CHEST_TURN = 52.5F;
	private static final float[] LOOKS = { -90, -60, -30, 0, 30, 60, 90 };
	private static final String CLIP = "{\"animation_length\":1.0,\"bones\":{"
			+ "\"body_rot\":{\"rotation\":{\"vector\":[0,%s,0]}},"
			+ "\"head\":{\"rotation\":{\"vector\":[0,%s,0]}},"
			+ "\"head_rot\":{\"rotation\":{\"vector\":[\"query.head_x_rotation\",\"query.head_y_rotation\",0]}}}}";

	private HeadChestLimitSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		KeyframesMolangEngine.init();
		reading();
		inheritance();
		RotpAnimDefinition twisted = clip(CHEST_TURN, TWISTED_HEAD);
		RotpAnimDefinition straight = clip(0, 0);
		StringBuilder table = new StringBuilder("look, head against chest before/after, body turn after:");
		for (float look : LOOKS) {
			table.append(String.format(" [%+.0f: %+.1f/%+.1f, %+.1f]", look, turn(pose(twisted, look)),
					turn(limited(twisted, look)), degrees(limited(twisted, look), "body_rot")));
			twistedHead("native", pose(twisted, look), limited(twisted, look), look);
			straightHead("native", limited(straight, look), look);
			twistedHead("add-on override", pose(twisted, look), overridden(twisted, look, LIMIT), look);
			straightHead("add-on override", overridden(straight, look, LIMIT), look);
			fallbackHead(look);
		}
		System.out.println(table);
		unchangedWithoutALimit(twisted);
		overrideWithoutALimit(twisted);
		fallbackWithoutABodyPart();
		System.out.println("Head chest limit smoke test passed: " + LIMIT + " degrees on both sides, the body takes the rest, the head keeps its direction");
	}

	private static void twistedHead(String path, AnimFramePose free, AnimFramePose cut, float look) {
		float freeTurn = turn(free);
		float cutTurn = turn(cut);
		if (Math.abs(cutTurn) > LIMIT + 1.0E-3F) {
			throw new AssertionError(path + ", look " + look + ": the head turns " + cutTurn + " degrees against the chest, past " + LIMIT);
		}
		if (Math.abs(freeTurn) <= LIMIT && Math.abs(cutTurn - freeTurn) > 1.0E-3F) {
			throw new AssertionError(path + ", look " + look + ": a turn inside the limit changed from " + freeTurn + " to " + cutTurn);
		}
		if (Math.abs(freeTurn) > LIMIT && Math.abs(Math.abs(cutTurn) - LIMIT) > 1.0E-3F) {
			throw new AssertionError(path + ", look " + look + ": the turn is " + cutTurn + ", not held at the limit " + LIMIT);
		}
		float freeHead = degrees(free, "body_rot") + freeTurn;
		float cutHead = degrees(cut, "body_rot") + cutTurn;
		if (Math.abs(freeHead - cutHead) > 1.0E-3F) {
			throw new AssertionError(path + ", look " + look + ": the head points " + cutHead + " degrees, not " + freeHead + " as before the limit");
		}
		if (Math.abs(degrees(free, "head_rot", 0) - degrees(cut, "head_rot", 0)) > 1.0E-4F) {
			throw new AssertionError(path + ", look " + look + ": the limit changed the head's pitch");
		}
	}

	private static void straightHead(String path, AnimFramePose cut, float look) {
		float expected = Math.max(-LIMIT, Math.min(LIMIT, look));
		if (Math.abs(turn(cut) - expected) > 1.0E-3F) {
			throw new AssertionError(path + ", a straight clip, look " + look + ": the head turns " + turn(cut) + " degrees, not " + expected);
		}
		float net = degrees(cut, "body_rot") + turn(cut);
		if (Math.abs(net - look) > 1.0E-3F) {
			throw new AssertionError(path + ", a straight clip, look " + look + ": the head points " + net + " degrees");
		}
	}

	private static void unchangedWithoutALimit(RotpAnimDefinition clip) {
		AnimFramePose free = pose(clip, -90);
		if (Math.abs(turn(free) - (TWISTED_HEAD - 90)) > 1.0E-3F || Math.abs(degrees(free, "body_rot") - CHEST_TURN) > 1.0E-3F) {
			throw new AssertionError("a pose with no limit applied is not the clip's own");
		}
		AnimFramePose noHeadRot = new AnimFramePose();
		noHeadRot.getForModelPart("head").rotationOffset.y = -2F;
		if (StandHeadChestLimit.apply(noHeadRot, LIMIT) || noHeadRot.getIfPresent("body_rot") != null) {
			throw new AssertionError("a pose with no head_rot bone was changed");
		}
	}

	private static void overrideWithoutALimit(RotpAnimDefinition clip) {
		AnimFramePose free = pose(clip, -90);
		AnimFramePose through = overridden(clip, -90, null);
		if (Math.abs(turn(through) - turn(free)) > 1.0E-4F
				|| Math.abs(degrees(through, "body_rot") - degrees(free, "body_rot")) > 1.0E-4F) {
			throw new AssertionError("the add-on override path changed a pose whose skin states no limit");
		}
	}

	private static void fallbackHead(float look) {
		ModelPart head = new ModelPart(List.of(), Map.of());
		ModelPart body = new ModelPart(List.of(), Map.of());
		body.yRot = 0.2F;
		head.yRot = look * MathUtil.DEG_TO_RAD;
		StandHeadChestLimit.applyToParts(head, body, LIMIT);
		float cut = head.yRot * MathUtil.RAD_TO_DEG;
		float expected = Math.max(-LIMIT, Math.min(LIMIT, look));
		if (Math.abs(cut - expected) > 1.0E-3F) {
			throw new AssertionError("no clip, look " + look + ": the head part turns " + cut + " degrees, not " + expected);
		}
		float net = (body.yRot - 0.2F) * MathUtil.RAD_TO_DEG + cut;
		if (Math.abs(net - look) > 1.0E-3F) {
			throw new AssertionError("no clip, look " + look + ": the head points " + net + " degrees from the body's first turn");
		}
	}

	private static void fallbackWithoutABodyPart() {
		ModelPart head = new ModelPart(List.of(), Map.of());
		head.yRot = 90 * MathUtil.DEG_TO_RAD;
		if (StandHeadChestLimit.applyToParts(head, null, LIMIT) || head.yRot != 90 * MathUtil.DEG_TO_RAD) {
			throw new AssertionError("a model with no body_rot part had its head turn changed");
		}
	}

	private static void reading() {
		check(StandSkin.headChestLimitFrom(json("{\"head_chest_limit\":60}")) == 60F, "skin.json's 60 is not read");
		check(StandSkin.headChestLimitFrom(json("{\"head_chest_limit\":-45.5}")) == 45.5F, "a negative limit is not read as its size");
		check(StandSkin.headChestLimitFrom(json("{\"stand_type\":\"a:b\"}")) == null, "a skin that says nothing has a limit");
		check(StandSkin.headChestLimitFrom(json("{\"head_chest_limit\":\"60\"}")) == null, "text is read as a limit");
		check(StandSkin.headChestLimitFrom(json("{\"head_chest_limit\":[60,60]}")) == null, "a list is read as a limit");
		check(StandSkin.headChestLimitFrom(json("{\"head_chest_limit\":true}")) == null, "a flag is read as a limit");
	}

	private static void inheritance() {
		ResourceLocation stand = ResourceLocation.fromNamespaceAndPath("rotp_test", "chest_stand");
		StandSkin base = skin(stand, stand);
		StandSkin plain = skin(ResourceLocation.fromNamespaceAndPath("rotp_test", "chest_stand_plain"), stand);
		StandSkin own = skin(ResourceLocation.fromNamespaceAndPath("rotp_test", "chest_stand_own"), stand);
		base.withHeadChestLimit(LIMIT);
		own.withHeadChestLimit(30F);
		new StandSkinIndex().rebuild(List.of(base, plain, own));
		check(base.getHeadChestLimit() != null && base.getHeadChestLimit() == LIMIT, "the default skin lost its limit");
		check(plain.getHeadChestLimit() != null && plain.getHeadChestLimit() == LIMIT, "a skin with none did not take the default skin's");
		check(own.getHeadChestLimit() != null && own.getHeadChestLimit() == 30F, "a skin with its own limit took the default skin's");
		check(skin(stand, stand).getHeadChestLimit() == null, "a skin with no limit anywhere has one");
	}

	private static AnimFramePose pose(RotpAnimDefinition clip, float look) {
		AnimFramePose frame = new AnimFramePose();
		clip.calcAnimPose(AnimMolangVariables.set(0, look, 0), null, 0.5F, 1, frame, new Vector3f());
		return frame;
	}

	private static AnimFramePose limited(RotpAnimDefinition clip, float look) {
		AnimFramePose frame = pose(clip, look);
		StandHeadChestLimit.apply(frame, LIMIT);
		return frame;
	}

	private static AnimFramePose overridden(RotpAnimDefinition clip, float look, Float limit) {
		return HeadChestLimitPaths.overridePose(clip, AnimMolangVariables.set(0, look, 0), false, limit);
	}

	private static RotpAnimDefinition clip(float chestTurn, float headTurn) {
		return ParseGeckoAnims.parseAnim(JsonParser.parseString(String.format(java.util.Locale.ROOT, CLIP, chestTurn, headTurn)).getAsJsonObject());
	}

	private static float turn(AnimFramePose frame) {
		return degrees(frame, "head", 1) + degrees(frame, "head_rot", 1);
	}

	private static float degrees(AnimFramePose frame, String bone) {
		return degrees(frame, bone, 1);
	}

	private static float degrees(AnimFramePose frame, String bone, int axis) {
		AnimFramePose.ModelPartFrame part = frame.getIfPresent(bone);
		if (part == null) {
			return 0;
		}
		Vector3f rotation = part.rotationOffset;
		return (axis == 0 ? rotation.x : axis == 1 ? rotation.y : rotation.z) * MathUtil.RAD_TO_DEG;
	}

	private static StandSkin skin(ResourceLocation skinId, ResourceLocation standId) {
		return new StandSkin(skinId, standId, OptionalInt.empty(), Optional.empty());
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
