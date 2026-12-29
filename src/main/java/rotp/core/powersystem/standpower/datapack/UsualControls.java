package rotp.core.powersystem.standpower.datapack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.datafixers.util.Pair;

import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate.AbilitiesHotbar;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate.GroupTemplate;
import rotp.core.powersystem.ability.controls.InputBindTemplate;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * Controls for the moves that only a data pack's file names, which has none to give: each gets the input that a move of its
 * kind has on the registered Stands, and one of a kind that no Stand has goes into the bar.
 */
public final class UsualControls {
	private UsualControls() {}

	/** Its key, or its place in the bar if that is null; a kind no Stand gives any input to, such as a combo's later punches, has null for both. */
	private record Usual(@Nullable InputMethod method, @Nullable InputBindTemplate key) {
		private static final Usual NONE = new Usual(null, null);
	}

	public static ControlSchemeTemplate addMissing(ControlSchemeTemplate template, StandType stand) {
		Map<String, ?> declared = stand.getDefaultMoveset().abilities;
		Map<String, Ability> moves = new HashMap<>(stand.getBaseMoveset().abilities);
		moves.keySet().removeAll(declared.keySet());
		if (moves.isEmpty()) {
			return template;
		}
		Map<AbilityType<?>, Usual> usual = ofRegisteredStands();
		stand.getBaseMoveset().abilities.forEach((name, ability) -> {
			if (moves.containsKey(name)) {
				add(template, name, usual.getOrDefault(ability.abilityType, new Usual(InputMethod.CLICK, null)));
			}
		});
		return template;
	}

	private static void add(ControlSchemeTemplate template, String move, Usual usual) {
		if (usual.method() == null) {
			return;
		}
		template.setMovesetGroup(null);
		if (usual.key() != null) {
			template.bind(move, usual.method(), usual.key());
			return;
		}
		List<AbilitiesHotbar> bars = template.defaultGroup.hotbars;
		if (bars.isEmpty()) {
			template.makeHotbar(0, ModStands.USE_SPECIAL, ModStands.SWITCH_SPECIAL);
		}
		bars.getFirst().slots.add(ControlSchemeTemplate.slotOf(move, usual.method()));
	}

	private static Map<AbilityType<?>, Usual> ofRegisteredStands() {
		Map<AbilityType<?>, Usual> usual = new HashMap<>();
		for (StandType stand : JojoRegistries.DEFAULT_STANDS_REG) {
			ControlSchemeTemplate template = stand.makeDefaultControlSchemeTemplate();
			stand.getBaseMoveset().abilities.forEach((name, ability) ->
					usual.merge(ability.abilityType, inputOf(template, name), (first, next) -> first == Usual.NONE ? next : first));
		}
		return usual;
	}

	private static Usual inputOf(ControlSchemeTemplate template, String move) {
		for (GroupTemplate group : template.groups.values()) {
			Pair<InputMethod, InputBindTemplate> bind = group.separateBinds.get(move);
			if (bind != null) {
				return new Usual(bind.getFirst(), bind.getSecond());
			}
			for (AbilitiesHotbar bar : group.hotbars) {
				for (var slot : bar.slots) {
					for (Map<InputMethod, String> byMethod : slot.values()) {
						for (var entry : byMethod.entrySet()) {
							if (entry.getValue().equals(move)) {
								return new Usual(entry.getKey(), null);
							}
						}
					}
				}
			}
		}
		return Usual.NONE;
	}
}
