package rotp.core.client.input;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import net.neoforged.neoforge.client.settings.KeyConflictContext;
import rotp.core.client.input.controlscheme.VariationKey;

public final class VariationInputRoutingSmokeTest {
	private VariationInputRoutingSmokeTest() {}

	public static void run() {
		List<String> failures = new ArrayList<>();
		var ctrl = InputConstants.Type.KEYSYM.getOrCreate(341);
		var shift = InputConstants.Type.KEYSYM.getOrCreate(340);
		var alt = InputConstants.Type.KEYSYM.getOrCreate(342);
		var mouse5 = InputConstants.Type.MOUSE.getOrCreate(4);

		var binding = new VanillaKeybinds.SingleKeyMapping("test.variation_route", KeyConflictContext.IN_GAME,
				InputConstants.Type.KEYSYM, ctrl.getValue(), "test.controls");
		VariationKey.useMapping(binding);
		try {
			check(failures, InputHandler.isVariationKeyHeld(List.of(ctrl)), "Left Ctrl must count");
			check(failures, InputHandler.isVariationKeyHeld(List.of(ctrl, shift)), "Shift must not release held Left Ctrl");
			check(failures, InputHandler.isVariationKeyHeld(List.of(shift, ctrl)), "Left Ctrl must count after Shift");
			check(failures, !InputHandler.isVariationKeyHeld(List.of(shift)), "Shift alone must not count for Ctrl");

			binding.setKey(mouse5);
			check(failures, !InputHandler.isVariationKeyHeld(List.of(alt)), "Physical Alt alone must not count for Mouse 5");
			check(failures, InputHandler.isVariationKeyHeld(List.of(alt, mouse5)), "Mouse 5 must count while Alt is held");
			check(failures, InputHandler.isVariationKeyHeld(List.of(mouse5, alt)), "Alt must not release held Mouse 5");
			check(failures, InputHandler.isVariationKeyHeld(List.of(mouse5, shift)), "Shift must not release held Mouse 5");
			check(failures, !InputHandler.isVariationKeyHeld(List.of(alt)), "Releasing Mouse 5 must clear Variation even with Alt held");
		}
		finally {
			VariationKey.useMapping(null);
		}

		check(failures, StandVanillaClickInput.clickGoesToStand(false, false, false, true),
				"A plain right-click belongs to the Stand that can use it");
		check(failures, !StandVanillaClickInput.clickGoesToStand(true, false, false, true),
				"Vanilla Sneak must leave right-click to the player even when Grab is not bound to it");
		check(failures, !StandVanillaClickInput.clickGoesToStand(false, true, false, true),
				"Variation must reserve its own alternate input");
		check(failures, !StandVanillaClickInput.clickGoesToStand(false, false, true, true),
				"The independent Grab chord must keep the shared click");
		check(failures, !StandVanillaClickInput.clickGoesToStand(false, false, false, false),
				"A Stand that cannot use the click must leave it to the player");
		if (!failures.isEmpty()) {
			throw new AssertionError(String.join("\n", failures));
		}
		System.out.println("Variation input and right-click routing checks passed");
	}

	private static void check(List<String> failures, boolean condition, String message) {
		if (!condition) {
			failures.add(message);
		}
	}
}
