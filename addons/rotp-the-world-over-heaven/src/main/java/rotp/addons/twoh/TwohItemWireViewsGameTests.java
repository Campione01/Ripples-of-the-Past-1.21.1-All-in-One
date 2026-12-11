package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.Unbreakable;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.Grant;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemProperties.Effect;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.ItemRarity;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohItemWireViewsGameTests {
    private TwohItemWireViewsGameTests() {}

    @GameTest(template = "empty", batch = "twohItems")
    public static void itemWireViewsProjectLiveRulesAndStackState(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var settings = ItemGrantService.serverSettings();
        var rules = TwohItemWireViews.rules();
        var instantHealth = ResourceLocation.withDefaultNamespace("instant_health");
        helper.assertTrue(rules.maxSeconds() == settings.maxSeconds() && rules.maxPerItem() == settings.maxPerItem()
                        && rules.permanentFactor() == settings.permanentFactor()
                        && rules.durabilityFactor() == TwohConfig.value(TwohConfig.ITEM_EXTRA_DURABILITY_MAX_FACTOR)
                        && rules.aura().stream().noneMatch(rule -> rule.effect().equals(instantHealth))
                        && rules.meal().stream().anyMatch(rule -> rule.effect().equals(instantHealth)),
                "Item rules must carry live limits and the mode-specific effect catalogue");

        helper.assertValueEqual(TwohItemWireViews.props(player, new ItemStack(Items.STICK)).neverUses(),
                List.of("fuel"), "Vanilla sticks must advertise their fuel use");
        helper.assertTrue(TwohItemWireViews.props(player, new ItemStack(Items.STICK, 2)).neverUses().isEmpty(),
                "The preservation view must keep the server's single-item eligibility gate");
        helper.assertValueEqual(TwohItemWireViews.props(player, new ItemStack(Items.ARROW)).neverUses(),
                List.of("shot"), "Arrows must advertise their ammunition use");
        helper.assertValueEqual(TwohItemWireViews.props(player, new ItemStack(Items.SPLASH_POTION)).neverUses(),
                List.of("thrown"), "Splash potions must advertise the native throw use");
        var iron = TwohItemWireViews.props(player, new ItemStack(Items.IRON_INGOT));
        helper.assertTrue(iron.neverUses().isEmpty() && iron.neverConsumedBase() == -1,
                "A stack without a preservation use point must have no quote");

        var sword = new ItemStack(Items.IRON_SWORD);
        var speed = ResourceLocation.withDefaultNamespace("speed");
        int original = sword.getMaxDamage();
        sword.set(DataComponents.MAX_DAMAGE, original + 25);
        sword.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        sword.set(ItemGrantComponents.AURA.get(), new ItemGrantComponents.Aura(
                UUID.randomUUID(), List.of(new Effect(speed, 1)), 80, 40, player.getUUID()));
        var swordProps = TwohItemWireViews.props(player, sword);
        var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        helper.assertValueEqual(swordProps.aura(), new Grant(List.of(new EffectChoice(speed, 1)), 80, 40),
                "Aura wire state must keep the original duration and its separate remaining budget");
        helper.assertTrue(swordProps.originalMax() == original && swordProps.extraDurability() == 25 && swordProps.unbreakable()
                        && swordProps.unbreakablePrice() == cost.unbreakableItem(ItemRarity.valueOf(sword.getRarity().name()),
                                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).souls(),
                "Durability wire state must use native item components and the actual rarity quote");

        var potion = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        long nativeEffects = ItemGrantService.permanentUsePrice(potion, settings);
        var meal = ItemGrantService.prepare(potion, ItemGrantService.Mode.MEAL, List.of(new Effect(instantHealth, 1)), 20, settings);
        helper.assertTrue(meal.result() == ItemGrantService.Result.OK && meal.plan().apply(potion, player.getUUID()),
                "The potion fixture requires a native meal grant");
        potion.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), player.getUUID()));
        var potionProps = TwohItemWireViews.props(player, potion);
        helper.assertValueEqual(potionProps.meal(), new Grant(List.of(new EffectChoice(instantHealth, 1)), 20, 20),
                "Meal wire state must carry its stored effect and duration");
        helper.assertTrue(potionProps.neverConsumed() && potionProps.mealPaid() == meal.cost()
                        && potionProps.neverUses().equals(List.of("eaten"))
                        && potionProps.neverCooldownSeconds() == TwohConfig.value(TwohConfig.NEVER_CONSUMED_INSTANT_COOLDOWN_SECONDS)
                        && potionProps.neverConsumedBase() == OverwriteCost.itemNeverConsumedPrice(potion.getRarity().name(),
                                TwohItemScarcity.value(player.server, potion.getItem()), nativeEffects, 0)
                        && potion.get(DataComponents.POTION_CONTENTS).customEffects().size() == 1,
                "Preservation metadata must quote the native contents without changing the granted potion");
        helper.succeed();
    }
}
