package rotp.addons.ger.gametest;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.client.input.controlscheme.HotbarSelectionRules;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerHealingControlsGameTests {
    private GerHealingControlsGameTests() {}

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 20,
            batch = "ger_healing_controls")
    public static void gerHealHasNoStandaloneBodyPartSlot(GameTestHelper helper) {
        var group = GoldExperienceRequiemAddon.GER_STAND.get().makeDefaultControlSchemeTemplate().defaultGroup;
        var slots = group.hotbars.getFirst().slots;
        helper.assertTrue(slots.stream().noneMatch(slot -> slot.values().stream()
                        .anyMatch(methods -> methods.containsValue("healing_item"))),
                "GER still has a separate Create Body Part slot");
        helper.assertTrue(slots.size() == 12, "GER must have twelve special slots with Eject the Arrow");
        var healSlot = slots.stream().filter(slot -> "heal".equals(slot.get(null).get(InputMethod.CLICK)))
                .findFirst().orElseThrow();
        String variation = healSlot.getOrDefault(InputKey.Modifier.SHIFT, Map.of()).get(InputMethod.CLICK);
        helper.assertTrue("heal_other".equals(variation), "Heal must retain Heal Other on the Variation key");

        new Sequence(helper, "heal/variation", 10) {
            @Override
            boolean step() {
                Actor actor = scene.actor();
                var power = actor.power();
                // Both aims are checked in one tick, so refresh the same evaluator used by the power's per-tick cache.
                AvailableAbilities available = new AvailableAbilities();
                available.update(power, power.getMoveset());
                var atEmptyAim = available.getContextVariation(variation);
                helper.assertTrue(atEmptyAim != null && "healing_item".equals(atEmptyAim.name()),
                        "Variation + Heal without a living target must resolve to Create Body Part, got " + atEmptyAim);

                ObservedCow cow = scene.cow(scene.origin.add(0, 0, 2));
                cow.setHealth(cow.getMaxHealth() - 4.0F);
                scene.aim(actor, cow);
                available.update(power, power.getMoveset());
                var atCow = available.getContextVariation(variation);
                helper.assertTrue(atCow != null && "heal_other".equals(atCow.name()),
                        "Variation + Heal on a wounded target must resolve to Heal Other, got " + atCow);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_healing_controls")
    public static void savedGerBarDropsRemovedBodyPartSlot(GameTestHelper helper) {
        var group = GoldExperienceRequiemAddon.GER_STAND.get().makeDefaultControlSchemeTemplate().defaultGroup;
        List<String> templateOrder = group.hotbars.getFirst().slots.stream()
                .map(slot -> slot.get(null).values().iterator().next()).toList();
        String oldSettings = """
                {"groups":{"moveset_default_group":{"hotbars":[{"order":[
                "mark_item","choose_lifeform","create_lifeform","bone_meal","life_detector","heal","healing_item",
                "ger_undie_punch","ger_life_shot","ger_return_to_zero","ger_disabler"]}]}}}
                """;
        var saved = ControlSchemeSettings.fromJson(JsonParser.parseString(oldSettings).getAsJsonObject());
        List<String> savedOrder = saved.groups.get(group.name).hotbars.getFirst().order;
        List<String> order = ControlSchemeSettings.mergeOrder(templateOrder, savedOrder);
        helper.assertTrue(order.equals(List.of("mark_item", "choose_lifeform", "create_lifeform", "bone_meal",
                        "life_detector", "heal", "ger_undie_punch", "ger_life_shot", "ger_return_to_zero", "ger_disabler",
                        "gene_extract", "ger_eject_arrow")),
                "Old controls must drop Create Body Part, keep the surviving order, and append Gene Extraction and Eject the Arrow: " + order);

        boolean[] selectable = new boolean[order.size()];
        Arrays.fill(selectable, true);
        int selected = HotbarSelectionRules.keepOnUsableSlot(savedOrder.indexOf("healing_item"),
                order.indexOf("healing_item"), selectable);
        helper.assertTrue(selected >= 0 && selected < order.size() && "ger_undie_punch".equals(order.get(selected)),
                "A stale selection must fall back to Undie Punch: " + selected);
        helper.succeed();
    }
}
