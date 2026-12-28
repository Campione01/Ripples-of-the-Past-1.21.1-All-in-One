package rotp.addons.rokakaka;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VampireDrainGameTests {
    private VampireDrainGameTests() {}

    @GameTest(template = "empty")
    public static void vampireDrainHealsOneStep(GameTestHelper helper) {
        try (var user = new PenaltyTestPlayer(helper)) {
            var power = PowerClass.PLAYER_POWER.attachGet(user);
            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            var vampire = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
            vampire.setVampireFullPower(true, user);
            helper.assertTrue(vampire.consumeBlood(user, 20.0F), "Could not make room for drained blood");
            var state = RokakakaState.get(user);
            state.neuroPetrification = 2;
            user.finishDrink(Content.item("rokakaka_6251_vial"));
            helper.assertTrue(user.getMainHandItem().is(Items.GLASS_BOTTLE) && state.brain() == 3
                    && state.tempLimbZone >= 0 && state.tempLimbRemainingOnlineTicks > 0,
                    "A vampire must still pay the limb and brain cost of a 6251 dose");
            user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            state.disease(2);
            state.zoneSeverities[6] = 2;
            state.zoneSeverities[5] = 2;
            Penalties.apply(user);

            short key = 73;
            var actions = LivingComponentAction.getComponent(user);
            var cow = helper.spawn(EntityType.COW, new BlockPos(1, 2, 2));
            try {
                cow.setInvulnerable(true);
                actions.entityAim.setTarget(new ActionTarget(cow));
                var drain = power.getAbility("vampirism_blood_drain");
                helper.assertTrue(drain != null && drain.checkConditions(power).isPositive(),
                        "Registered Blood Drain is unavailable on the cow");
                float health = cow.getHealth();
                float blood = vampire.getBloodLevel();
                var held = AbilityInput.keyPress(key, drain, user, null, InputMethod.HOLD, 0.0F,
                        BufferingState.clickOnly(), drain.getAbilityId());
                helper.assertTrue(held != null && actions.getAction() != null
                        && actions.getAction().getPhase() == ActionPhase.PERFORM, "Blood Drain did not start");
                actions.tick();
                helper.assertTrue(cow.getHealth() == health && vampire.getBloodLevel() == blood
                        && state.zoneSeverities[6] == 2 && state.zoneSeverities[5] == 2
                        && state.diseaseStage() == 2 && state.brain() == 3,
                        "An unsuccessful drain repaired the vampire or took blood");

                cow.setInvulnerable(false);
                actions.tick();
                helper.assertTrue(cow.getHealth() < health && vampire.getBloodLevel() > blood,
                        "The held attack did not drain blood after invulnerability ended");
                helper.assertTrue(state.zoneSeverities[6] == 0 && state.zoneSeverities[5] == 2
                        && state.diseaseStage() == 1 && state.brain() == 2,
                        "One drain must clear the whole heart first, spare the lungs and reduce disease and brain by one");
            } finally {
                AbilityInput.keyRelease(key, user);
                actions.entityAim.setTarget(ActionTarget.EMPTY);
                actions.setAction(null, user, SyncType.NO_SYNC);
                cow.discard();
            }
        }
        helper.succeed();
    }
}
