package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.EffectRule;
import rotp.addons.twoh.net.OverwriteWire.Grant;
import rotp.addons.twoh.net.OverwriteWire.ItemProps;
import rotp.addons.twoh.net.OverwriteWire.ItemRules;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemProperties.Effect;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.ItemRarity;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.ProtectedAmmo;

/** Projects live item state and the server's base editor rules onto the overwrite wire. */
final class TwohItemWireViews {
    private TwohItemWireViews() {}

    static ItemProps props(ServerPlayer player, ItemStack stack) {
        var aura = stack.get(ItemGrantComponents.AURA.get());
        var meal = stack.get(ItemGrantComponents.MEAL.get());
        var auraView = aura == null ? null : new Grant(choices(aura.effects()), aura.ticks(), aura.remainingTicks());
        var mealView = meal == null ? null : new Grant(choices(meal.effects()), meal.ticks(), meal.ticks());
        int originalMax = stack.getItem().getDefaultInstance().getMaxDamage();
        int extra = Math.max(0, stack.getMaxDamage() - originalMax);
        var neverUses = neverUses(stack);
        long neverBase = neverUses.isEmpty() ? -1 : neverConsumedBase(player, stack, meal != null);
        return new ItemProps(auraView, mealView, meal == null ? 0 : meal.paidPerItem(), originalMax, extra,
                stack.has(DataComponents.UNBREAKABLE), unbreakablePrice(stack, originalMax), NeverConsumed.isPresent(stack),
                neverUses, neverBase, TwohConfig.value(TwohConfig.NEVER_CONSUMED_INSTANT_COOLDOWN_SECONDS));
    }

    static ItemRules rules() {
        var settings = ItemGrantService.serverSettings();
        return new ItemRules(effectRules(ItemGrantService.Mode.AURA, settings),
                effectRules(ItemGrantService.Mode.MEAL, settings), settings.maxSeconds(), settings.maxPerItem(),
                settings.permanentFactor(), TwohConfig.value(TwohConfig.ITEM_EXTRA_DURABILITY_MAX_FACTOR));
    }

    private static List<EffectChoice> choices(List<Effect> effects) {
        return effects.stream().map(effect -> new EffectChoice(effect.effect(), effect.level())).toList();
    }

    private static List<EffectRule> effectRules(ItemGrantService.Mode mode, ItemGrantService.Settings settings) {
        return ItemGrantService.rules(mode, settings).stream()
                .map(rule -> new EffectRule(rule.effect(), rule.maxLevel(), rule.weight())).toList();
    }

    private static long unbreakablePrice(ItemStack stack, int originalMax) {
        if (originalMax <= 0 && stack.getMaxDamage() <= 0) {
            return -1;
        }
        var costs = new OverwriteCost(OverwriteDefinitions.current().tuning());
        return costs.unbreakableItem(ItemRarity.valueOf(stack.getRarity().name()),
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).souls();
    }

    private static List<String> neverUses(ItemStack stack) {
        var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("item_never_consumed"));
        if (!TwohConfig.value(TwohConfig.ALLOW_NEVER_CONSUMED) || definition == null
                || OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), 1) != Code.OK
                || NeverConsumedUse.eligibility(stack) != Code.OK) {
            return List.of();
        }
        var uses = new ArrayList<String>(4);
        if (NeverConsumedUse.edibleOrDrinkable(stack)) {
            uses.add("eaten");
        }
        if (ProtectedAmmo.qualifies(stack)) {
            uses.add("shot");
        }
        if (stack.is(NeverConsumedUse.THROWABLES)) {
            uses.add("thrown");
        }
        if (NeverConsumedUse.fuel(stack)) {
            uses.add("fuel");
        }
        return uses;
    }

    /** The wire base excludes the edited meal, even when the grant is embedded in native potion contents. */
    private static long neverConsumedBase(ServerPlayer player, ItemStack stack, boolean hasMeal) {
        var settings = ItemGrantService.serverSettings();
        var ungranted = stack;
        if (hasMeal) {
            ungranted = stack.copy();
            var removal = ItemGrantService.prepare(ungranted, ItemGrantService.Mode.MEAL, List.of(), 0, settings).plan();
            if (removal == null || !removal.apply(ungranted, player.getUUID())) {
                return -1;
            }
        }
        return OverwriteCost.itemNeverConsumedPrice(ungranted.getRarity().name(),
                TwohItemScarcity.value(player.server, ungranted.getItem()), ItemGrantService.permanentUsePrice(ungranted, settings), 0);
    }
}
