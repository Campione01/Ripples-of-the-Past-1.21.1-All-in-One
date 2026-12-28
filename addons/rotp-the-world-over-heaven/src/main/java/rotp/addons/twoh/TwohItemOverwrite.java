package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteOrder.GrantChoice;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.overwrite.ArenaHold;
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
import rotp.addons.twoh.realm.RealmPricing;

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

    /** One change of an item edit, what it costs, and whether it only takes something off again. */
    record Part(ResourceLocation id, long cost, boolean takesOff) {
        /** The same parts at this share of their price. Rounded up as one sum, they still add up to it. */
        static List<Part> share(List<Part> parts, RealmPricing.Quote realm) {
            var shares = new ArrayList<Part>();
            long full = 0;
            long paid = 0;
            for (var part : parts) {
                full += Math.min(Long.MAX_VALUE - full, part.cost());
                shares.add(new Part(part.id(), realm.of(full) - paid, part.takesOff()));
                paid = realm.of(full);
            }
            return shares;
        }
    }

    /** {@code parts} are the changes of an item edit, {@code refused} the one that a refusal is about. */
    record Preparation(Code code, long cost, @Nullable Requirement need, @Nullable Plan plan, List<Part> parts,
            @Nullable ResourceLocation refused) {
        private Preparation(Code code, long cost, @Nullable Requirement need, @Nullable Plan plan) {
            this(code, cost, need, plan, List.of(), null);
        }

        private Preparation about(ResourceLocation change) {
            return new Preparation(code, 0, need, null, List.of(), change);
        }

        static Preparation fail(Code code) {
            return new Preparation(code, 0, null, null);
        }

        private static Preparation needsLeftArm() {
            var need = new Requirement(TwohCorpseLimits.part("left_arm"), 1, false);
            return new Preparation(Code.CORPSE_PART_REQUIRED, 0, need, null);
        }

        static Preparation success(long cost, ItemStack stack, Predicate<ItemStack> edit) {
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

    /** @param arena the arena that it ends with; null for what lasts. The price is the whole one either way */
    static Preparation prepare(ServerPlayer player, @Nullable TwohItemWriteTarget target, @Nullable Entity entity,
            OverwriteOperationDefinition definition, double magnitude, String option, @Nullable GrantChoice grant,
            @Nullable UUID arena) {
        Kind kind = kind(definition);
        if (target == null || kind == null) {
            return Preparation.fail(Code.WRONG_TARGET);
        }
        ItemStack stack = target.current(player, entity);
        if (stack.isEmpty()) {
            return Preparation.fail(Code.TARGET_LOST);
        }
        return prepare(player, stack, kind, definition, magnitude, option, grant, arena);
    }

    /** {@code stack} is what lies in a cell; it stays as it is. {@code arena} as above. */
    static Preparation prepare(ServerPlayer player, ItemStack stack, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, @Nullable UUID arena) {
        return order.edit() != null ? prepareEdit(player, stack, definition, order.edit(), arena)
                : prepare(player, stack, java.util.Objects.requireNonNull(kind(definition)), definition, order.magnitude(),
                        order.option(), order.grant(), arena);
    }

    private static Preparation prepare(ServerPlayer player, ItemStack stack, Kind kind, OverwriteOperationDefinition definition,
            double magnitude, String option, @Nullable GrantChoice grant, @Nullable UUID arena) {
        var base = arena == null ? lasting(player, stack, kind, definition.id(), option) : stack;
        var prepared = prepareOn(player, base, kind, definition, magnitude, option, grant, arena);
        boolean isSo = prepared.code() == Code.ALREADY_EXISTS
                || prepared.code() == Code.WRONG_TARGET && takesOff(kind, magnitude, grant != null && grant.remove());
        return base != stack && isSo ? Preparation.success(0, base, copy -> true) : prepared;
    }

    /**
     * What lasts is priced and written as if nothing of its kind on the stack ended with an arena.
     *
     * @return the stack without that; the stack itself when there is nothing of it
     */
    private static ItemStack lasting(ServerPlayer player, ItemStack stack, Kind kind, ResourceLocation operation, String option) {
        var bare = stack.copy();
        boolean had = switch (kind) {
            case AURA, MEAL -> ArenaHold.takeOff(bare, ArenaHold.Kind.EFFECTS);
            case NEVER_CONSUMED -> ArenaHold.takeOff(bare, ArenaHold.Kind.NEVER_CONSUMED);
            case UNBREAKABLE, DURABILITY, ENCHANT -> OwnItems.takeOffBound(bare, operation, option, player.registryAccess());
            case REPAIR, UNCURSE -> false;
        };
        return had ? bare : stack;
    }

    /**
     * Every change the item editor asks for, made one after the other on a copy of the stack and paid as one sum. The
     * first refusal refuses them all and names its change; what the stack already is costs nothing and is left alone.
     *
     * @param arena the arena that they end with; null for what lasts. The price is the whole one either way
     */
    static Preparation prepareEdit(ServerPlayer player, @Nullable TwohItemWriteTarget target, @Nullable Entity entity,
            OverwriteOperationDefinition chief, ItemEdit edit, @Nullable UUID arena) {
        if (target == null || kind(chief) == null) {
            return Preparation.fail(Code.WRONG_TARGET);
        }
        ItemStack stack = target.current(player, entity);
        return stack.isEmpty() ? Preparation.fail(Code.TARGET_LOST) : prepareEdit(player, stack, chief, edit, arena);
    }

    private static Preparation prepareEdit(ServerPlayer player, ItemStack stack, OverwriteOperationDefinition chief,
            ItemEdit edit, @Nullable UUID arena) {
        ItemStack written = stack;
        var parts = new ArrayList<Part>();
        long total = 0;
        for (Kind kind : changes(edit)) {
            var id = TheWorldOverHeavenAddon.id("item_" + kind.name().toLowerCase(Locale.ROOT));
            ItemStack base = arena == null ? lasting(player, written, kind, id, "") : written;
            ItemStack next = base;
            long cost = 0;
            if (asked(kind, base, edit)) {
                var definition = OverwriteDefinitions.current().operation(id);
                var part = definition == null ? Preparation.fail(Code.DISABLED)
                        : prepareOn(player, base, kind, definition, magnitude(kind, edit), "", GrantChoice.of(edit), arena);
                next = part.plan() == null ? null : part.plan().replacement();
                if (next == null) {
                    return (part.code() == Code.OK ? Preparation.fail(Code.TARGET_LOST) : part).about(id);
                }
                // held to a limit the stack already stands at
                if (same(kind, base, next)) next = base;
                else cost = part.cost();
            }
            if (next == written) continue;
            parts.add(new Part(id, cost, next == base || takesOff(kind, magnitude(kind, edit), edit.removeGrant())));
            total += Math.min(Long.MAX_VALUE - total, cost);
            written = next;
        }
        return parts.isEmpty() ? Preparation.fail(Code.ALREADY_EXISTS).about(chief.id())
                : new Preparation(Code.OK, total, null, new Plan(written, copy -> true), List.copyOf(parts), null);
    }

    /** Never consumed is taken off first, so that a grant is priced for what the stack then is, and put on last. */
    private static List<Kind> changes(ItemEdit edit) {
        var kinds = new ArrayList<>(List.of(Kind.UNBREAKABLE, Kind.DURABILITY));
        if (edit.removeGrant() || !edit.effects().isEmpty()) kinds.addFirst(eaten(edit) ? Kind.MEAL : Kind.AURA);
        if (edit.neverConsumed()) kinds.addLast(Kind.NEVER_CONSUMED);
        else kinds.addFirst(Kind.NEVER_CONSUMED);
        return kinds;
    }

    /** The editor says how the effects work, a quick-write slot which operation it holds. */
    private static boolean eaten(ItemEdit edit) {
        return edit.mode().equalsIgnoreCase("EATEN") || edit.mode().equalsIgnoreCase(Kind.MEAL.name());
    }

    private static boolean asked(Kind kind, ItemStack stack, ItemEdit edit) {
        return switch (kind) {
            case AURA -> edit.removeGrant() ? stack.has(ItemGrantComponents.AURA.get()) : !edit.effects().isEmpty();
            case MEAL -> edit.removeGrant() ? stack.has(ItemGrantComponents.MEAL.get()) : !edit.effects().isEmpty();
            case UNBREAKABLE -> edit.unbreakable() != stack.has(DataComponents.UNBREAKABLE);
            case DURABILITY -> edit.extraDurability() != TwohItemDurability.extra(stack);
            case NEVER_CONSUMED -> edit.neverConsumed() != NeverConsumed.isPresent(stack);
            default -> false;
        };
    }

    private static double magnitude(Kind kind, ItemEdit edit) {
        return switch (kind) {
            case UNBREAKABLE -> edit.unbreakable() ? 1 : 0;
            case DURABILITY -> edit.extraDurability();
            case NEVER_CONSUMED -> edit.neverConsumed() ? 1 : 0;
            default -> 0;
        };
    }

    /** Whether an order only takes something off its item again. {@code written} are the changes an edit made. */
    static boolean takesOff(ServerPlayer player, TwohOverwriteOrder order, List<Part> written) {
        if (order.edit() != null) return written.stream().allMatch(Part::takesOff);
        Kind kind = kind(order.definition());
        if (kind == null) return false;
        if (kind == Kind.ENCHANT) {
            return order.itemTarget() != null && OwnItems.takesBack(order.itemTarget().snapshot(), OwnItems.ENCHANT,
                    order.option(), (int) order.magnitude(), player);
        }
        return takesOff(kind, order.magnitude(), order.grant() != null && order.grant().remove());
    }

    private static boolean takesOff(Kind kind, double magnitude, boolean removesGrant) {
        return switch (kind) {
            case UNBREAKABLE, DURABILITY, NEVER_CONSUMED -> magnitude == 0;
            case AURA, MEAL -> removesGrant;
            case REPAIR, UNCURSE, ENCHANT -> false;
        };
    }

    /** A grant carries a new identity every time it is written, so its effects and its time are compared. */
    private static boolean same(Kind kind, ItemStack before, ItemStack after) {
        if (kind != Kind.AURA && kind != Kind.MEAL) {
            return ItemStack.matches(before, after);
        }
        var aura = before.get(ItemGrantComponents.AURA.get());
        var newAura = after.get(ItemGrantComponents.AURA.get());
        var meal = before.get(ItemGrantComponents.MEAL.get());
        var newMeal = after.get(ItemGrantComponents.MEAL.get());
        return (aura == null ? newAura == null : newAura != null && aura.ticks() == newAura.ticks()
                        && aura.effects().equals(newAura.effects()))
                && (meal == null ? newMeal == null : newMeal != null && meal.ticks() == newMeal.ticks()
                        && meal.effects().equals(newMeal.effects()));
    }

    private static Preparation prepareOn(ServerPlayer player, ItemStack stack, Kind kind, OverwriteOperationDefinition definition,
            double magnitude, String option, @Nullable GrantChoice grant, @Nullable UUID arena) {
        Code allowed = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), magnitude);
        if (allowed != Code.OK) {
            return Preparation.fail(allowed);
        }
        return switch (kind) {
            case AURA -> prepareGrant(player, stack, grant, ItemGrantService.Mode.AURA, arena);
            case MEAL -> prepareGrant(player, stack, grant, ItemGrantService.Mode.MEAL, arena);
            case NEVER_CONSUMED -> prepareNeverConsumed(player, stack, definition, magnitude, arena);
            case ENCHANT -> prepareEnchantment(player, stack, definition, magnitude, option, arena);
            case REPAIR, UNCURSE, UNBREAKABLE, DURABILITY -> prepareDurability(player, stack,
                    TwohItemDurability.Operation.valueOf(kind.name()), (int) magnitude, arena);
        };
    }

    private static Preparation prepareDurability(ServerPlayer player, ItemStack stack,
            TwohItemDurability.Operation operation, int value, @Nullable UUID arena) {
        var costs = new OverwriteCost(OverwriteDefinitions.current().tuning());
        var quote = TwohItemDurability.quote(player, stack, operation, value, costs,
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER));
        return quote.code() == Code.OK
                ? Preparation.success(quote.price().souls(), stack, copy -> {
                    if (quote.applyToReplacement(stack, copy) != Code.OK) return false;
                    switch (operation) {
                        case DURABILITY -> OwnItems.note(stack, copy, OwnItems.DURABILITY, "", player, arena);
                        case UNBREAKABLE -> OwnItems.note(stack, copy, OwnItems.UNBREAKABLE, "", player, arena);
                        case REPAIR, UNCURSE -> {}
                    }
                    return true;
                })
                : new Preparation(quote.code(), quote.price().souls(), quote.need(), null);
    }

    private static Preparation prepareGrant(ServerPlayer player, ItemStack stack, @Nullable GrantChoice grant,
            ItemGrantService.Mode mode, @Nullable UUID arena) {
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
                : Preparation.success(quote.cost(), stack, copy -> {
                    if (!plan.apply(copy, player.getUUID(), now(player))) return false;
                    if (arena != null) ArenaHold.cover(stack, copy, ArenaHold.Kind.EFFECTS, arena);
                    return true;
                });
    }

    private static long now(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    private static Preparation prepareNeverConsumed(ServerPlayer player, ItemStack stack,
            OverwriteOperationDefinition definition, double magnitude, @Nullable UUID arena) {
        if (!TwohConfig.value(TwohConfig.ALLOW_NEVER_CONSUMED)) {
            return Preparation.fail(Code.DISABLED);
        }
        var component = NeverConsumed.TYPE.get();
        var existing = stack.get(component);
        if (StandProof.protects(stack)) {
            return Preparation.fail(Code.SPECIAL);
        }
        if (magnitude == 0) {
            return existing == null ? Preparation.fail(Code.WRONG_TARGET) : Preparation.success(0, stack, copy -> {
                if (copy.remove(component) == null) return false;
                if (arena != null) ArenaHold.cover(stack, copy, ArenaHold.Kind.NEVER_CONSUMED, arena);
                return true;
            });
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
            copy.set(component, new NeverConsumed(UUID.randomUUID(), player.getUUID(), preserve, now(player)));
            if (arena != null) ArenaHold.cover(stack, copy, ArenaHold.Kind.NEVER_CONSUMED, arena);
            return true;
        });
    }

    private static Preparation prepareEnchantment(ServerPlayer player, ItemStack stack,
            OverwriteOperationDefinition definition, double magnitude, String option, @Nullable UUID arena) {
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
        // Back to the level before his first write: that takes his own write away, so it is free and no limit asks.
        if (OwnItems.takesBack(stack, definition.id(), id.toString(), requested, player)) {
            return Preparation.success(0, stack, copy -> writeEnchantment(player, stack, copy, enchantment, requested, arena));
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
        var prior = stack.getOrDefault(OwnItems.storage(stack), ItemEnchantments.EMPTY);
        if (prior.getLevel(enchantment) == written) {
            return Preparation.fail(Code.ALREADY_EXISTS);
        }
        var costs = new OverwriteCost(OverwriteDefinitions.current().tuning());
        var rarity = OverwriteCost.ItemRarity.valueOf(stack.getRarity().name());
        long cost = costs.enchantItem(rarity, TwohItemScarcity.enchantment(player.server, id), written,
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).souls();
        return Preparation.success(cost, stack, copy -> writeEnchantment(player, stack, copy, enchantment, written, arena));
    }

    private static boolean writeEnchantment(ServerPlayer player, ItemStack stack, ItemStack copy,
            Holder.Reference<Enchantment> enchantment, int level, @Nullable UUID arena) {
        OwnItems.enchant(copy, enchantment, level);
        OwnItems.note(stack, copy, OwnItems.ENCHANT, enchantment.key().location().toString(), player, arena);
        return true;
    }
}
