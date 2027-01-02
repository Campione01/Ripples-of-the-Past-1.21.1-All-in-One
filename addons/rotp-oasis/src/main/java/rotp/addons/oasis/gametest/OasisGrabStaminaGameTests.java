package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.GRAB_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class OasisGrabStaminaGameTests {
    private OasisGrabStaminaGameTests() {}

    @GameTest(template = "empty", batch = "oasis_grab_cost", timeoutTicks = 120)
    public static void grabbingAPassengerNeedsTheFirstTick(GameTestHelper helper) {
        var scene = new OasisScene(helper);
        var user = scene.user;
        scene.at(0, user::summon);
        scene.at(10, () -> {
            var passenger = scene.mob(EntityType.ZOMBIE, 2, 0);
            var boat = new Boat(EntityType.BOAT, scene.level);
            boat.setPos(passenger.position());
            scene.remember(boat);
            scene.check(scene.level.addFreshEntity(boat) && passenger.startRiding(boat, true), "No passenger");
            boat.positionRider(passenger);
            user.look(-90, 5);
            var power = user.power();
            var stand = user.stand();
            var stack = new ItemStack(Items.FLINT, 2);
            user.player.setItemInHand(InteractionHand.OFF_HAND, stack.copy());
            power.setStamina(4);
            var grab = power.recomputeAvailableMoves().getContextVariationContainer(power.getAbility(GRAB_MOVE));
            scene.check(grab != null && !AbilityInput.withConditionCheck(grab, user.player, InputMethod.HOLD)
                    && ConditionCheck.message("not_enough_stamina").equals(grab.conditionCheck.getWarning())
                    && stand.getCurStandAction() == null && power.getStamina() == 4 && !power.isAbilityOnCooldown(GRAB_MOVE)
                    && ItemStack.matches(stack, user.player.getOffhandItem()) && passenger.getVehicle() == boat,
                    "Four stamina admitted the grab or changed the wearer or passenger");

            power.setStamina(5);
            user.press(GRAB_MOVE, InputMethod.HOLD);
            var action = LivingComponentAction.getComponent(stand);
            action.tick();
            action.tick();
            scene.check(stand.getCurStandAction() != null, "Five stamina did not hold the passenger");
            scene.check(passenger.getVehicle() == boat, "The grab unseated the passenger");
            scene.check(!power.isAbilityOnCooldown(GRAB_MOVE), "The grab took cooldown before release");
            float gain = power.getStaminaTickGain();
            power.tick();
            scene.check(Math.abs(power.getStamina() - gain) < 0.001F, "The first paid tick did not cost five");
            user.letGo();
            scene.check(power.isAbilityOnCooldown(GRAB_MOVE), "Letting go of the passenger gave no cooldown");
            helper.succeed();
        });
    }
}
