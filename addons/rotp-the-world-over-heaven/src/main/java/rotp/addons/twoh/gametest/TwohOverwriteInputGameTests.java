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
            "overwrite_touch", "reality_overwrite", "overwrite_page", "overwrite_quick");

    private TwohOverwriteInputGameTests() {}

    @GameTest(template = "empty", batch = "twohOverwriteInputs")
    public static void o50OverwriteWheelUsesFourInputsInEachScheme(GameTestHelper helper) {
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
            helper.assertTrue(Map.of(InputMethod.CLICK, "overwrite_touch", InputMethod.HOLD, "reality_overwrite")
                    .equals(slot.get(null)), name + " plain click and hold overwrite inputs did not match");
            helper.assertTrue(Map.of(InputMethod.CLICK, "overwrite_page", InputMethod.HOLD, "overwrite_quick")
                    .equals(slot.get(InputKey.Modifier.SHIFT)), name + " Variation click and hold did not match");
        });

        var moveset = stand.getBaseMoveset();
        for (String id : OVERWRITE_ABILITIES) {
            Ability ability = moveset.getAbility(id);
            helper.assertTrue(ability != null && ability.isPartRequired(StandPart.ARMS),
                    id + " must be a registered moveset ability requiring arms");
        }
        helper.assertTrue(moveset.getAbility("reality_overwrite") instanceof StandEntityAbility charge
                && charge.isHoldAction() && !charge.shouldSetCooldownOnKeyPress(InputMethod.HOLD),
                "The charge must be held till release and leave its cooldown to the result");
        helper.assertTrue(moveset.getAbility("overwrite_touch") instanceof StandEntityAbility touch
                && !touch.isHoldAction() && touch.getCooldownTechnical(null) == 20,
                "Touch must be a click with a 20-tick cooldown");
        helper.succeed();
    }
}
