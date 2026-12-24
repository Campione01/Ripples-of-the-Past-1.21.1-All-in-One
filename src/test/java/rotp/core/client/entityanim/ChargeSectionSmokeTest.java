package rotp.core.client.entityanim;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.client.entityanim.PreFrameEntityAnimCalc.LivingAnimState;
import rotp.core.client.entityanim.gecko.ParseGeckoAnims;
import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.powersystem.entityaction.ActionPhase;

/**
 * BUTTON_CHARGE on the real clips through the real clip player: a clip with a charge section starts it at the press, with no jump to its windup mark; a
 * 1.16 clip with none draws the charge in its windup. Not the drawn game.
 */
public final class ChargeSectionSmokeTest {
	private ChargeSectionSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		KeyframesMolangEngine.init();
		Path root = Path.of(System.getProperty("user.dir"));
		String assets = "src/main/resources/assets/jojo_ripples/";
		RotpAnimDefinition withSection = clip(root.resolve(assets + "animations/stand_default.animation.json"), "grab_throw");
		atCompletion(withSection, ActionPhase.BUTTON_CHARGE, 0, 0, "grab_throw at the press");
		atCompletion(withSection, ActionPhase.BUTTON_CHARGE, 1, 0.5F, "grab_throw at the end of the charge");
		RotpAnimDefinition withoutSection = clip(root.resolve(assets
				+ "stand_skins/gold_experience/assets/jojo_ripples/animations/gold_experience.animation.json"), "heavy_punch");
		float windupEnd = firstMark(withoutSection, ActionPhase.PERFORM);
		atCompletion(withoutSection, ActionPhase.BUTTON_CHARGE, 0, 0, "a clip with no charge section at the press");
		atCompletion(withoutSection, ActionPhase.BUTTON_CHARGE, 1, windupEnd, "a clip with no charge section at the end of the charge");
		for (String stand : List.of("gold_experience", "magicians_red", "the_world")) {
			heldBlow(root.resolve(assets + "stand_skins/" + stand + "/assets/jojo_ripples/animations/" + stand + ".animation.json"), stand);
		}
		System.out.println("Charge section smoke test passed: a clip's charge section starts at the press, a clip with none charges in its windup, "
				+ "a held heavy blow stays drawn back");
	}

	/**
	 * The hold is a windup without an end, so it stands on the start of its section: right before the strike. A Stand without the clip is passed over,
	 * its charged blow is the ordinary one's clip.
	 */
	private static void heldBlow(Path file, String stand) {
		JsonObject clips = clips(file);
		if (!clips.has("heavy_charged")) {
			return;
		}
		JsonObject held = clips.getAsJsonObject("heavy_charged");
		JsonObject heavy = clips.getAsJsonObject("heavy_punch");
		if (!held.get("bones").equals(heavy.get("bones")) || !held.get("animation_length").equals(heavy.get("animation_length"))) {
			throw new AssertionError(stand + "'s charged heavy blow is not the ordinary one's motion");
		}
		RotpAnimDefinition anim = ParseGeckoAnims.parseAnim(held);
		float drawnBack = firstMark(anim, ActionPhase.WINDUP);
		float strike = firstMark(anim, ActionPhase.PERFORM);
		if (drawnBack <= 0 || strike <= drawnBack || strike - drawnBack >= 0.001F) {
			throw new AssertionError(stand + " holds the blow at " + drawnBack + " s, the strike begins at " + strike + " s");
		}
		atCompletion(anim, ActionPhase.BUTTON_CHARGE, 0, 0, stand + "'s charged blow at the press");
		atCompletion(anim, ActionPhase.BUTTON_CHARGE, 1, drawnBack, stand + "'s charged blow at the end of the charge");
		atCompletion(anim, ActionPhase.WINDUP, 0, drawnBack, stand + "'s held blow");
		atCompletion(anim, ActionPhase.PERFORM, 1, firstMark(anim, ActionPhase.RECOVERY), stand + "'s charged blow at the hit");
	}

	private static void atCompletion(RotpAnimDefinition anim, ActionPhase phase, float completion, float seconds, String what) {
		LivingAnimState state = new LivingAnimState();
		state.reset();
		state.actionPhase = phase;
		state.phaseCompletion = completion;
		state.phaseTime = 0;
		state.time = 0;
		float got = anim.getAnimTime(state);
		if (Math.abs(got - seconds) > 1.0E-4F) {
			throw new AssertionError(what + " draws the clip at " + got + " s, not " + seconds + " s");
		}
	}

	private static float firstMark(RotpAnimDefinition anim, ActionPhase phase) {
		for (var section : anim.instructionTimelines.phases.getEntries()) {
			if (section.getValue().phase == phase) {
				return section.getFloatKey();
			}
		}
		throw new AssertionError("setup: the clip has no " + phase + " mark");
	}

	private static RotpAnimDefinition clip(Path file, String name) {
		return ParseGeckoAnims.parseAnim(clips(file).getAsJsonObject(name));
	}

	private static JsonObject clips(Path file) {
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("animations");
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + file, e);
		}
	}
}
