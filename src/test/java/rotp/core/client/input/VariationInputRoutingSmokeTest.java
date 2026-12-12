package rotp.core.client.input;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import rotp.core.client.input.controlscheme.AllControlSchemes;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientInputBind;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;

public final class VariationInputRoutingSmokeTest {
	private VariationInputRoutingSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		List<String> failures = new ArrayList<>();
		var ctrl = InputConstants.Type.KEYSYM.getOrCreate(341);
		var shift = InputConstants.Type.KEYSYM.getOrCreate(340);
		var alt = InputConstants.Type.KEYSYM.getOrCreate(342);
		var rightAlt = InputConstants.Type.KEYSYM.getOrCreate(346);
		var mouse5 = InputConstants.Type.MOUSE.getOrCreate(4);
		var letter = InputConstants.Type.KEYSYM.getOrCreate(86);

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

			for (var reboundKey : List.of(letter, mouse5)) {
				binding.setKey(reboundKey);
				checkSavedAltChord(failures, reboundKey, alt, rightAlt);
			}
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

	private static void checkSavedAltChord(List<String> failures, InputConstants.Key variationKey, InputConstants.Key alt,
			InputConstants.Key rightAlt) {
		var scheme = new ClientControlScheme();
		var group = new ClientControlScheme.MoveGroup("test", Component.empty(), null);
		var variation = new ClientControlScheme.AbilityControlsEntry(null, "variation");
		var chord = new ClientControlScheme.AbilityControlsEntry(null, "alt_chord");
		var button = InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_LEFT);
		scheme.moveGroups.put(group.internalName, group);
		group.binds.add(new ClientControlScheme.Bind(
				ClientInputBind.toClientInput(InputKey.LMB.withModifier(InputKey.Modifier.SHIFT)), InputMethod.CLICK, variation));
		// the Key overload of the saved-bind loader: parsing the saved key name would load the GLFW natives
		var custom = new ClientControlScheme.Bind(AllControlSchemes.toInput(button, KeyModifier.ALT), InputMethod.CLICK, chord);
		custom.custom = true;
		group.binds.add(custom);
		ClientKey lmb = ClientKey.make(button.getType(), button.getValue());
		var onButton = group.getBinds(true).get(lmb);
		var physicalAlt = onButton.movesByModifier.get(KeyModifier.ALT);
		boolean separate = physicalAlt != null && List.of(chord).equals(physicalAlt.get(InputMethod.CLICK));
		check(failures, separate,
				"Saved Alt + LMB must have its own routing data when Variation is " + variationKey.getName());
		if (!separate) return;

		// The first assertion uses the existing data API on both versions. Probe the new gameplay route after it passes.
		checkRoute(failures, onButton, List.of(alt), "ALT", chord);
		checkRoute(failures, onButton, List.of(rightAlt), "ALT", chord);
		checkRoute(failures, onButton, List.of(variationKey), "VARIATION", variation);
		checkRoute(failures, onButton, List.of(variationKey, alt), "ALT", chord);
		checkRoute(failures, onButton, List.of(alt, variationKey), "VARIATION", variation);
		checkRoute(failures, onButton, List.of(), "NONE", null);

		var slot = new ClientControlScheme.HotbarSlot(0);
		slot.binds.declare(InputKey.Modifier.SHIFT, InputMethod.CLICK, variation);
		slot.binds.applyDeclaredMoves();
		var shift = InputConstants.Type.KEYSYM.getOrCreate(340);
		checkRoute(failures, slot.binds, List.of(variationKey, shift), "VARIATION", variation);
		checkRoute(failures, slot.binds, List.of(shift, variationKey), "VARIATION", variation);
	}

	private static void checkRoute(List<String> failures, ClientControlScheme.InputsByKeyModifier binds,
			List<InputConstants.Key> held, String expectedRoute, ClientControlScheme.AbilityControlsEntry expectedAbility) {
		try {
			Object modifiers = InputHandler.class.getDeclaredMethod("getHeldModifiers", List.class).invoke(null, held);
			Object route = binds.getClass().getMethod("resolveModifier", modifiers.getClass()).invoke(binds, modifiers);
			var abilities = binds.getClass().getMethod("getAll", route.getClass(), InputMethod.class)
					.invoke(binds, route, InputMethod.CLICK);
			check(failures, expectedRoute.equals(route.toString()), held + " must select " + expectedRoute + ", got " + route);
			check(failures, (expectedAbility == null ? List.of() : List.of(expectedAbility)).equals(abilities),
					held + " resolved to the wrong click ability: " + abilities);
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError("Could not inspect the control routes", exception);
		}
	}

	private static void check(List<String> failures, boolean condition, String message) {
		if (!condition) {
			failures.add(message);
		}
	}
}
