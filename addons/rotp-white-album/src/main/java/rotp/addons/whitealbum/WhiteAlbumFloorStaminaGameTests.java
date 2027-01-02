package rotp.addons.whitealbum;

import static rotp.addons.whitealbum.WhiteAlbumAddon.FREEZE_FLOOR_NAME;
import static rotp.addons.whitealbum.WhiteAlbumIcePlacementGameTests.EMPTY;

import com.google.gson.JsonObject;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandTuning;

@GameTestHolder(WhiteAlbumAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhiteAlbumFloorStaminaGameTests {
    private static final short KEY = 77;

    private WhiteAlbumFloorStaminaGameTests() {}

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_floor_cost")
    public static void onlySwitchingOnNeedsTheScaledFirstTick(GameTestHelper helper) {
        WhiteAlbumIcePlacementGameTests.withWearer(helper, (player, level) -> {
            var power = StandPower.get(player);
            var stand = WhiteAlbumAddon.controller(player);
            stand.summonLockTicks = 0;
            helper.setBlock(EMPTY, Blocks.WATER);
            var stack = new ItemStack(Items.FLINT, 2);
            player.setItemInHand(InteractionHand.OFF_HAND, stack.copy());
            var tuning = power.getPowerType().getTuning();
            var costs = StandTuning.Percent.STAMINA_COSTS;
            int previous = tuning.percent(costs);
            var config = new JsonObject();
            try {
                config.addProperty(costs.nameInJson, 500);
                tuning.applyConfig(config);
                power.setStamina(4);
                helper.assertTrue(!click(player, power) && stand.getCurStandAction() == null
                                && !stand.isFreezeFloorActive() && !power.isAbilityOnCooldown(FREEZE_FLOOR_NAME)
                                && power.getStamina() == 4 && ItemStack.matches(stack, player.getOffhandItem())
                                && helper.getBlockState(EMPTY).is(Blocks.WATER),
                        "Four stamina started Frost Walker or spent something");

                power.setStamina(5);
                helper.assertTrue(click(player, power), "Five stamina did not start Frost Walker");
                LivingComponentAction.getComponent(stand).tick();
                EventHooks.firePlayerTickPost(player);
                helper.assertTrue(stand.isFreezeFloorActive() && power.isAbilityOnCooldown(FREEZE_FLOOR_NAME)
                                && helper.getBlockState(EMPTY).is(Blocks.FROSTED_ICE), "The first paid tick froze no water");
                float gain = power.getStaminaTickGain();
                power.tick();
                helper.assertTrue(Math.abs(power.getStamina() - gain) < 0.001F, "The first tick did not cost five");

                power.resetAbilityCooldowns();
                power.setStamina(0);
                helper.assertTrue(click(player, power), "An empty bar prevented switching off Frost Walker");
                LivingComponentAction.getComponent(stand).tick();
                helper.assertTrue(!stand.isFreezeFloorActive() && power.getStamina() == 0, "Frost Walker stayed on");
            } finally {
                config.addProperty(costs.nameInJson, previous);
                tuning.applyConfig(config);
            }
        });
    }

    private static boolean click(FakePlayer player, StandPower power) {
        var floor = power.recomputeAvailableMoves().getContextVariationContainer(FREEZE_FLOOR_NAME);
        if (!AbilityInput.withConditionCheck(floor, player, InputMethod.CLICK)) {
            return false;
        }
        var result = BufferingState.clickOnly();
        AbilityInput.keyPress(KEY, floor.ability, player, null, InputMethod.CLICK, 0, result, floor.ability.abilityId);
        AbilityInput.keyRelease(KEY, player);
        return result.isActionSuccess;
    }
}
