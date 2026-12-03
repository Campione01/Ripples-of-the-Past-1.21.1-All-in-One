package rotp.core.powersystem.ability.controls;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import rotp.core.powersystem.ability.controls.ControlSchemeTemplate.AbilitiesHotbar;

/**
 * The HUD shows the bars of every control scheme a power has (PowerType.makeDefaultControlSchemeTemplate merges them):
 * a bar another scheme repeats, slot for slot, is drawn once; different bars, and repeats inside one scheme, as before.
 */
public final class HotbarMergeSmokeTest {
	private HotbarMergeSmokeTest() {}

	public static void main(String[] args) {
		List<AbilitiesHotbar> hotbarScheme = new ArrayList<>(List.of(bar("time_stop", "ts_punch", "knife_throw")));
		ControlSchemeTemplate.addOtherSchemeHotbars(hotbarScheme, List.of(bar("time_stop", "ts_punch", "knife_throw")));
		check(hotbarScheme.size() == 1, "a bar declared in both \"hotbar\" and \"keybinds\" is drawn once, not "
				+ hotbarScheme.size() + " times");

		ControlSchemeTemplate.addOtherSchemeHotbars(hotbarScheme, List.of(bar("time_stop", "knife_throw")));
		check(hotbarScheme.size() == 2, "a different bar from another scheme still shows");
		ControlSchemeTemplate.addOtherSchemeHotbars(hotbarScheme, List.of(bar("knife_throw", "ts_punch", "time_stop")));
		check(hotbarScheme.size() == 3, "the same abilities in another order are another bar");
		AbilitiesHotbar held = bar("time_stop", "ts_punch", "knife_throw");
		held.slots.get(0).get(null).put(InputMethod.HOLD, "time_stop_charge");
		ControlSchemeTemplate.addOtherSchemeHotbars(hotbarScheme, List.of(held));
		check(hotbarScheme.size() == 4, "a bar with one more input on a slot is another bar");

		List<AbilitiesHotbar> twice = new ArrayList<>();
		ControlSchemeTemplate.addOtherSchemeHotbars(twice, List.of(bar("heal"), bar("heal")));
		check(twice.size() == 2, "repeats inside one scheme stay as the add-on declared them");
		System.out.println("HotbarMergeSmokeTest: passed");
	}

	private static AbilitiesHotbar bar(String... abilities) {
		AbilitiesHotbar hotbar = new AbilitiesHotbar(null, null);
		for (String ability : abilities) {
			Map<InputKey.Modifier, Map<InputMethod, String>> slot = new HashMap<>();
			Map<InputMethod, String> inputs = new EnumMap<>(InputMethod.class);
			inputs.put(InputMethod.CLICK, ability);
			slot.put(null, inputs);
			hotbar.slots.add(slot);
		}
		return hotbar;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
