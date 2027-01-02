package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.SOFTEN_GROUND;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class OasisStaminaGameTests {
    private OasisStaminaGameTests() {}

    @GameTest(template = "empty", batch = "oasis_soften_cost", timeoutTicks = 120)
    public static void onlySofteningCostsTwenty(GameTestHelper helper) {
        var scene = new OasisScene(helper);
        var user = scene.user;
        scene.at(0, user::summon);
        scene.at(10, () -> {
            var power = user.power();
            var stand = user.stand();
            var stack = new ItemStack(Items.FLINT, 2);
            user.player.setItemInHand(InteractionHand.OFF_HAND, stack.copy());
            power.setStamina(19);
            scene.check(!user.tries(SOFTEN_GROUND, InputMethod.CLICK) && !stand.isGroundSoft()
                    && stand.getCurStandAction() == null && power.getStamina() == 19
                    && !power.isAbilityOnCooldown(SOFTEN_GROUND) && ItemStack.matches(stack, user.player.getOffhandItem()),
                    "A short bar started softening or spent something");

            power.setStamina(20);
            user.press(SOFTEN_GROUND, InputMethod.CLICK);
            LivingComponentAction.getComponent(stand).tick();
            scene.check(stand.isGroundSoft() && power.getStamina() == 0 && power.isAbilityOnCooldown(SOFTEN_GROUND),
                    "Twenty stamina did not soften the ground for its exact price");

            power.resetAbilityCooldowns();
            user.press(SOFTEN_GROUND, InputMethod.CLICK);
            LivingComponentAction.getComponent(stand).tick();
            scene.check(!stand.isGroundSoft() && power.getStamina() == 0, "Hardening required stamina");
            helper.succeed();
        });
    }
}
