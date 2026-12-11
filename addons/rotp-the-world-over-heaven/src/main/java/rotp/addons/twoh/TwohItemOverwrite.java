package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteOrder.GrantChoice;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemProperties;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;

/** Prepares a priced edit of a locked item stack for server settlement. */
final class TwohItemOverwrite {
    private TwohItemOverwrite() {}

    enum Kind { REPAIR, UNCURSE, UNBREAKABLE, DURABILITY, AURA, MEAL, NEVER_CONSUMED, ENCHANT }

    static @Nullable Kind kind(@Nullable OverwriteOperationDefinition definition) {
        if (definition == null) {
            return null;
        }
        return switch (definition.handler()) {
            case ITEM_REPAIR -> Kind.REPAIR;
            case ITEM_UNCURSE -> Kind.UNCURSE;
            case ITEM_UNBREAKABLE -> Kind.UNBREAKABLE;
            case ITEM_DURABILITY -> Kind.DURABILITY;
            case ITEM_AURA -> Kind.AURA;
            case ITEM_MEAL -> Kind.MEAL;
            case ITEM_NEVER_CONSUMED -> Kind.NEVER_CONSUMED;
            case ITEM_ENCHANT -> Kind.ENCHANT;
            default -> null;
        };
    }

    record Preparation(Code code, long cost, @Nullable Requirement need, @Nullable Plan plan) {
        private static Preparation fail(Code code) {
            return new Preparation(code, 0, null, null);
        }

        private static Preparation needsLeftArm() {
            var need = new Requirement(TwohCorpseLimits.part("left_arm"), 1, false);
            return new Preparation(Code.CORPSE_PART_REQUIRED, 0, need, null);
        }

        private static Preparation success(long cost, ItemStack stack, Predicate<ItemStack> edit) {
            return new Preparation(Code.OK, cost, null, new Plan(stack, edit));
        }
    }

    static final class Plan {
        private final ItemStack stack;
        private final Predicate<ItemStack> edit;

        private Plan(ItemStack stack, Predicate<ItemStack> edit) {
            this.stack = stack;
            this.edit = edit;
        }

        /** Builds the replacement for the caller to commit through the same item target lock. */
        @Nullable ItemStack replacement() {
            ItemStack copy = stack.copy();
            return edit.test(copy) ? copy : null;
        }
    }

    static Preparation prepare(ServerPlayer player, @Nullable TwohItemWriteTarget target, @Nullable Entity entity,
            OverwriteOperationDefinition definition, double magnitude, String option, @Nullable GrantChoice grant) {
        Kind kind = kind(definition);
        if (target == null || kind == null) {
            return Preparation.fail(Code.WRONG_TARGET);
        }
        ItemStack stack = target.current(player, entity);
        if (stack.isEmpty()) {
            return Preparation.fail(Code.TARGET_LOST);
        }
        Code allowed = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), magnitude);
        if (allowed != Code.OK) {
            return Preparation.fail(allowed);
        }
        return switch (kind) {
            case AURA -> prepareGrant(player, stack, grant, ItemGrantService.Mode.AURA);
            case MEAL -> prepareGrant(player, stack, grant, ItemGrantService.Mode.MEAL);
            case NEVER_CONSUMED -> prepareNeverConsumed(player, stack, definition, magnitude);
            case ENCHANT -> prepareEnchantment(player, stack, definition, magnitude, option);
            case REPAIR, UNCURSE, UNBREAKABLE, DURABILITY -> prepareDurability(player, stack,
                    TwohItemDurability.Operation.valueOf(kind.name()), (int) magnitude);
        };
    }

    private static Preparation prepareDurability(ServerPlayer player, ItemStack stack,
            TwohItemDurability.Operation operation, int value) {
        var costs = new OverwriteCost(OverwriteDefinitions.current().tuning());
        var quote = TwohItemDurability.quote(player, stack, operation, value, costs,
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER));
        return quote.code() == Code.OK
                ? Preparation.success(quote.price().souls(), stack, copy -> quote.applyToReplacement(stack, copy) == Code.OK)
                : new Preparation(quote.code(), quote.price().souls(), quote.need(), null);
    }

    private static Preparation prepareGrant(ServerPlayer player, ItemStack stack, @Nullable GrantChoice grant,
            ItemGrantService.Mode mode) {
        if (grant == null || grant.effects().isEmpty() && !grant.remove()) {
            return Preparation.fail(Code.WRONG_TARGET);
        }
        List<ItemProperties.Effect> effects = grant.remove() ? List.of()
                : grant.effects().stream().map(effect -> new ItemProperties.Effect(effect.effect(), effect.level())).toList();
        var settings = ItemGrantService.serverSettings();
        var quote = ItemGrantService.prepare(stack, mode, effects, grant.ticks(), settings);
        if (quote.result() != ItemGrantService.Result.OK) {
            return Preparation.fail(switch (quote.result()) {
                case SPECIAL -> Code.SPECIAL;
                case NOT_EDIBLE -> Code.NOT_EDIBLE;
                default -> Code.WRONG_TARGET;
            });
        }
        var limits = TwohCorpseLimits.limitsFor(player, TheWorldOverHeavenAddon.id("item_aura"));
        int maxEffects = (int) limits.number("max_effects", settings.maxPerItem());
        if (effects.size() > maxEffects) {
            return Preparation.needsLeftArm();
        }
        int maxLevel = (int) limits.number("max_level", settings.maxLevel());
        if (effects.stream().anyMatch(effect -> effect.level() > maxLevel)) {
            var limited = effects.stream().map(effect -> new ItemProperties.Effect(
                    effect.effect(), Math.min(effect.level(), maxLevel))).toList();
            quote = ItemGrantService.prepare(stack, mode, limited, grant.ticks(), settings);
        }
        var plan = quote.plan();
        return plan == null ? Preparation.fail(Code.WRONG_TARGET)
                : Preparation.success(quote.cost(), stack, copy -> plan.apply(copy, player.getUUID()));
    }

    private static Preparation prepareNeverConsumed(ServerPlayer player, ItemStack stack,
            OverwriteOperationDefinition definition, double magnitude) {
        if (!TwohConfig.value(TwohConfig.ALLOW_NEVER_CONSUMED)) {
            return Preparation.fail(Code.DISABLED);
        }
        var component = NeverConsumed.TYPE.get();
        var existing = stack.get(component);
        if (StandProof.protects(stack)) {
            return Preparation.fail(Code.SPECIAL);
        }
        if (magnitude == 0) {
            return existing == null ? Preparation.fail(Code.WRONG_TARGET)
                    : Preparation.success(1, stack, copy -> copy.remove(component) != null);
        }
        Code valid = NeverConsumedUse.eligibility(stack);
        if (valid != Code.OK) {
            return Preparation.fail(valid);
        }
        var limits = TwohCorpseLimits.limitsFor(player, definition);
        double preserve = Math.max(0, Math.min(1, limits.number("preserve_chance", 1)));
        if (existing != null && existing.preserveChance() == preserve) {
            return Preparation.fail(Code.ALREADY_EXISTS);
        }
        var meal = stack.get(ItemGrantComponents.MEAL.get());
        long alreadyPaid = meal == null ? 0 : meal.paidPerItem();
        long effects = ItemGrantService.permanentUsePrice(stack, ItemGrantService.serverSettings());
        long cost = OverwriteCost.itemNeverConsumedPrice(stack.getRarity().name(),
                TwohItemScarcity.value(player.server, stack.getItem()), effects, alreadyPaid);
        return Preparation.success(cost, stack, copy -> {
            copy.set(component, new NeverConsumed(UUID.randomUUID(), player.getUUID(), preserve));
            return true;
        });
    }

    private static Preparation prepareEnchantment(ServerPlayer player, ItemStack stack,
            OverwriteOperationDefinition definition, double magnitude, String option) {
        if (!TwohConfig.value(TwohConfig.ALLOW_ENCHANT_OVERWRITE)) {
            return Preparation.fail(Code.DISABLED);
        }
        if (StandProof.protects(stack)) {
            return Preparation.fail(Code.SPECIAL);
        }
        var id = ResourceLocation.tryParse(option);
        var registry = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var enchantment = id == null ? null : registry.getHolder(id).orElse(null);
        int requested = (int) magnitude;
        if (enchantment == null || requested < 0 || requested > Enchantment.MAX_LEVEL) {
            return Preparation.fail(Code.WRONG_TARGET);
        }
        int config = TwohConfig.value(TwohConfig.ENCHANT_OVERWRITE_MAX_LEVEL);
        int limit = config == 0 ? Enchantment.MAX_LEVEL : config;
        if (requested > limit) {
            return Preparation.fail(Code.WRONG_TARGET);
        }
        var grades = TwohCorpseLimits.limitsFor(player, definition);
        if (requested != 0 && grades.enabled("compatible_only") && !enchantment.value().canEnchant(stack)) {
            return Preparation.needsLeftArm();
        }
        if (grades.enabled("vanilla_max_only")) {
            limit = Math.min(limit, enchantment.value().getMaxLevel());
        } else if (!grades.enabled("server_max")) {
            limit = Math.min(limit, (int) grades.number("max_level", limit));
        }
        int written = Math.min(requested, limit);
        var component = stack.is(Items.ENCHANTED_BOOK) ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS;
        var prior = stack.getOrDefault(component, ItemEnchantments.EMPTY);
        if (prior.getLevel(enchantment) == written) {
            return Preparation.fail(Code.ALREADY_EXISTS);
        }
        var costs = new OverwriteCost(OverwriteDefinitions.current().tuning());
        var rarity = OverwriteCost.ItemRarity.valueOf(stack.getRarity().name());
        long cost = costs.enchantItem(rarity, TwohItemScarcity.enchantment(player.server, id), written,
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).souls();
        return Preparation.success(cost, stack, copy -> {
            var replacement = new ItemEnchantments.Mutable(prior);
            replacement.set(enchantment, written);
            copy.set(component, replacement.toImmutable());
            return true;
        });
    }
}
