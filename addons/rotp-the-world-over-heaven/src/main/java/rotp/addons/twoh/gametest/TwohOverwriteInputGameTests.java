package rotp.addons.twoh.gametest;

import java.util.List;
import java.util.Map;
import java.util.Set;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOverwriteInputGameTests {
    private static final Set<String> OVERWRITE_ABILITIES = Set.of(
            "overwrite_touch", "overwrite_page", "overwrite_quick");

    private TwohOverwriteInputGameTests() {}

    @GameTest(template = "empty", batch = "twohOverwriteInputs")
    public static void o50OverwriteUsesTouchBookAndWheelOnOneSlot(GameTestHelper helper) {
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var schemes = stand.getDefaultMoveset().controlSchemes;
        helper.assertTrue(schemes.keySet().equals(Set.of("hotbar", "keybinds")),
                "Expected both TWOH control schemes");

        // the client draws the merged template (PowerType.makeDefaultControlSchemeTemplate adds every scheme's hotbars):
        // a hotbar in "keybinds" as well drew the skill bar twice
        helper.assertTrue(schemes.get("keybinds").groups.values().stream().allMatch(group -> group.hotbars.isEmpty()),
                "The keybinds scheme must hold no hotbar: the core merges the schemes into one skill bar");
        var merged = stand.makeDefaultControlSchemeTemplate();
        long bars = merged.groups.values().stream().mapToLong(group -> group.hotbars.size()).sum();
        helper.assertTrue(bars == 1, "The merged controls must draw one skill bar, not " + bars);

        Map.of("hotbar", schemes.get("hotbar"), "merged", merged).forEach((name, scheme) -> {
            List<Map<InputKey.Modifier, Map<InputMethod, String>>> slots = scheme.groups.values().stream()
                    .flatMap(group -> group.hotbars.stream())
                    .flatMap(hotbar -> hotbar.slots.stream())
                    .filter(slot -> slot.values().stream().flatMap(actions -> actions.values().stream())
                            .anyMatch(OVERWRITE_ABILITIES::contains))
                    .toList();
            helper.assertTrue(slots.size() == 1, name + " must put all overwrite inputs on one slot");

            var slot = slots.getFirst();
            helper.assertTrue(slot.size() == 2, name + " must have exactly two overwrite modifier states");
            helper.assertTrue(Map.of(InputMethod.CLICK, "overwrite_touch").equals(slot.get(null)),
                    name + " must tap to write, world writes included, and leave holding free: " + slot.get(null));
            helper.assertTrue(Map.of(InputMethod.CLICK, "overwrite_page", InputMethod.HOLD, "overwrite_quick")
                    .equals(slot.get(InputKey.Modifier.SHIFT)), name + " Variation click and hold did not match");
        });

        var moveset = stand.getBaseMoveset();
        for (String id : OVERWRITE_ABILITIES) {
            Ability ability = moveset.getAbility(id);
            helper.assertTrue(ability != null && ability.isPartRequired(StandPart.ARMS),
                    id + " must be a registered moveset ability requiring arms");
        }
        helper.assertTrue(moveset.getAbility("overwrite_touch") instanceof StandEntityAbility touch
                && !touch.isHoldAction() && touch.getCooldownTechnical(null) == 0,
                "Touch must be a click with no overwrite cooldown");
        helper.assertTrue(moveset.getAbility("over_heaven") instanceof StandEntityAbility overHeaven && overHeaven.isHoldAction(),
                "Over Heaven must keep its held action");
        var skills = stand.getUnlockableSkills();
        helper.assertTrue(skills.containsKey("over_heaven")
                        && skills.containsKey("grab_throw") && skills.get("grab_throw").expToUnlock == 0
                        && skills.containsKey("time_stop") && skills.get("time_stop").unlocksAbilities.contains("time_stop_blink")
                        && skills.containsKey("knife_attack") && skills.get("knife_attack").unlocksAbilities.contains("knife_volley")
                        && skills.containsKey("dark_energy") && skills.get("dark_energy").unlocksAbilities.contains("dark_tornado"),
                "The missing combat abilities must have reachable skill cards: " + skills.keySet());
        var slots = merged.groups.values().stream().flatMap(group -> group.hotbars.stream())
                .flatMap(hotbar -> hotbar.slots.stream()).toList();
        helper.assertValueEqual(slots.size(), 11, "The marks preference has no slot beside the ten ordinary slots and absorption");
        helper.assertTrue(slots.getLast().size() == 1 && Map.of(InputMethod.CLICK, "ascension").equals(slots.getLast().get(null))
                        && !moveset.getAbility("ascension").addToControlSchemeEditing()
                        && !skills.containsKey("ascension") && skills.values().stream()
                                .noneMatch(skill -> skill.unlocksAbilities.contains("ascension")),
                "Absorption must be the last click, with no skill card or marks preference slot");
        var armament = slots.stream().filter(slot -> Map.of(InputMethod.CLICK, "heaven_peerless").equals(slot.get(null)))
                .findFirst().orElse(null);
        helper.assertTrue(armament != null, "Heaven's Armament must keep its own skill-bar slot");
        var armamentVariation = armament.get(InputKey.Modifier.SHIFT);
        helper.assertTrue(armamentVariation != null && "black_hole".equals(armamentVariation.get(InputMethod.HOLD)),
                "Black Hole must use the Heaven's Armament variation hold: " + armament);
        helper.succeed();
    }
}
