package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemProperties.Effect;
import rotp.addons.twoh.overwrite.NeverConsumed;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohNeverConsumedPricingGameTests {
    private TwohNeverConsumedPricingGameTests() {}

    @GameTest(template = "empty", batch = "twohItems")
    public static void b48MealPlansSettleTheSameActualStackInBothOrders(GameTestHelper helper) {
        var settings = new ItemGrantService.Settings(600, 4, 3, 3);
        var effects = List.of(new Effect(ResourceLocation.withDefaultNamespace("regeneration"), 2));
        var author = UUID.randomUUID();
        var mealThenPreserve = new ItemStack(Items.APPLE);
        var first = ItemGrantService.prepare(mealThenPreserve, ItemGrantService.Mode.MEAL, effects, 600, settings);
        helper.assertTrue(first.result() == ItemGrantService.Result.OK && first.plan().apply(mealThenPreserve, author),
                "B48 the timed meal could not be written");
        long credit = mealThenPreserve.get(ItemGrantComponents.MEAL.get()).paidPerItem();
        long settle = OverwriteCost.itemNeverConsumedPrice("COMMON", 1,
                ItemGrantService.permanentUsePrice(mealThenPreserve, settings), credit);
        var preserveThenMeal = new ItemStack(Items.APPLE);
        long preservePrice = OverwriteCost.itemNeverConsumedPrice("COMMON", 1,
                ItemGrantService.permanentUsePrice(preserveThenMeal, settings), 0);
        preserveThenMeal.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), author));
        var second = ItemGrantService.prepare(preserveThenMeal, ItemGrantService.Mode.MEAL, effects, 600, settings);
        helper.assertTrue(second.result() == ItemGrantService.Result.OK && second.plan().apply(preserveThenMeal, author),
                "B48 the meal could not be integrated with the existing component");
        helper.assertValueEqual(first.cost(), 40L, "B48 timed meal price");
        helper.assertValueEqual(settle, 3_762L, "B48 already-paid grant credit");
        helper.assertValueEqual(first.cost() + settle, preservePrice + second.cost(), "B48 order-independent settlement");
        helper.assertValueEqual(first.cost() + settle, 3_802L, "B48 actual components and prices");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItems")
    public static void b48NeverConsumedAndMealCostTheSameInEitherOrder(GameTestHelper helper) {
        var weights = new double[] {20};
        var levels = new int[] {2};
        long mealFirst = OverwriteCost.itemEffectsPrice(weights, levels, 600, 1, 600, 4);
        long permanent = OverwriteCost.itemEffectsPrice(weights, levels, -1, 1, 600, 4);
        long neverSecond = OverwriteCost.itemNeverConsumedPrice("COMMON", 1, permanent, mealFirst);
        long neverFirst = OverwriteCost.itemNeverConsumedPrice("COMMON", 1, 0, 0);
        long mealSecond = OverwriteCost.itemMealOnNeverConsumedPrice(permanent, 0);
        helper.assertValueEqual(mealFirst, 40L, "B48 the original timed regeneration meal");
        helper.assertValueEqual(neverSecond, 3_762L, "B48 never-consumed charged the paid meal again");
        helper.assertValueEqual(neverFirst + mealSecond, 3_802L, "B48 the full combined price");
        helper.assertValueEqual(mealFirst + neverSecond, neverFirst + mealSecond, "B48 the two write orders disagree");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItems")
    public static void b46NeverConsumedUsesIntrinsicItemAndPermanentEffectCosts(GameTestHelper helper) {
        long strength = OverwriteCost.itemEffectsPrice(new double[] {20}, new int[] {1}, -1, 1, 600, 4);
        helper.assertValueEqual(OverwriteCost.itemNeverConsumedPrice("COMMON", 1, 0, 0), 602L, "B46 arrow");
        helper.assertValueEqual(OverwriteCost.itemNeverConsumedPrice("COMMON", 2, 0, 0), 604L, "B46 plain food");
        helper.assertValueEqual(OverwriteCost.itemNeverConsumedPrice("COMMON", 30, strength, 0), 1_460L,
                "B46 potion with Strength I");
        helper.succeed();
    }
}
