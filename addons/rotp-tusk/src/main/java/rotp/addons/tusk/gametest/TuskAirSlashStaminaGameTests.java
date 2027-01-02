package rotp.addons.tusk.gametest;

import com.google.gson.JsonObject;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.util.NailAirSlashMotion;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandTuning;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskAirSlashStaminaGameTests {
    private static final short KEY = 92;

    private TuskAirSlashStaminaGameTests() {}

    @GameTest(template = "empty", batch = "tusk_air_slash_cost", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void bothAirSlashesNeedTheScaledFirstTick(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskNailGameTests.summon(helper, "TuskSlash", TuskAddon.ACT_1, 0);
            var tuning = fixture.power().getPowerType().getTuning();
            var costs = StandTuning.Percent.STAMINA_COSTS;
            int previous = tuning.percent(costs);
            var config = new JsonObject();
            try {
                config.addProperty(costs.nameInJson, 500);
                tuning.applyConfig(config);
                checkSlash(helper, fixture, "guard", InputMethod.HOLD);
                checkSlash(helper, fixture, "tusk_heavy_punch", InputMethod.CLICK);
            } finally {
                config.addProperty(costs.nameInJson, previous);
                tuning.applyConfig(config);
                fixture.level.getEntities(TuskAddon.NAIL_AIR_BLADE_ENTITY.get(), blade -> blade.getOwner() == fixture.owner)
                        .forEach(Entity::discard);
            }
            helper.succeed();
        });
    }

    private static void checkSlash(GameTestHelper helper, TuskFixture fixture, String base, InputMethod method) {
        var power = fixture.power();
        var owner = fixture.owner;
        var slot = LivingComponentAction.getComponent(owner, PowerClass.STAND);
        String slash = method == InputMethod.HOLD ? "tusk_nail_air_slash" : "tusk_nail_air_slash_charge";
        int nails = TuskAddon.state(owner).getNailCount();
        power.setStamina(9);
        var shortBar = TuskNailGameTests.resolved(fixture, base);
        helper.assertTrue(shortBar != null && shortBar.ability == power.getAbility(slash)
                        && !AbilityInput.withConditionCheck(shortBar, owner, method)
                        && ConditionCheck.message("not_enough_stamina").equals(shortBar.conditionCheck.getWarning())
                        && slot.getAction() == null && !power.isAbilityOnCooldown(slash) && power.getStamina() == 9
                        && TuskAddon.state(owner).getNailCount() == nails && NailAirSlashMotion.readyCount(owner) == 5,
                "Nine stamina admitted or spent something on " + slash);

        power.setStamina(10);
        var exact = TuskNailGameTests.resolved(fixture, base);
        helper.assertTrue(exact != null && exact.ability == power.getAbility(slash)
                && AbilityInput.withConditionCheck(exact, owner, method), "Ten stamina did not admit " + slash);
        var result = BufferingState.clickOnly();
        AbilityInput.keyPress(KEY, exact.ability, owner, null, method, 0, result, power.getAbility(base).abilityId);
        try {
            slot.tick();
            helper.assertTrue(result.isActionSuccess && slot.getAction() != null && slot.getAction().ability == exact.ability
                            && !slot.getAction().isOver(), "The first tick of " + slash + " failed");
            if (method == InputMethod.HOLD) {
                helper.assertTrue(fixture.level.getEntities(TuskAddon.NAIL_AIR_BLADE_ENTITY.get(),
                        blade -> blade.getOwner() == owner).size() == 1, "The first paid tick emitted no blade");
            }
            float gain = power.getStaminaTickGain();
            power.tick();
            helper.assertTrue(Math.abs(power.getStamina() - gain) < 0.001F && TuskAddon.state(owner).getNailCount() == nails,
                    "The first tick of " + slash + " must take ten stamina and no nails");
        } finally {
            AbilityInput.keyRelease(KEY, owner);
        }
        if (method == InputMethod.HOLD) {
            slot.tick();
        }
    }
}
