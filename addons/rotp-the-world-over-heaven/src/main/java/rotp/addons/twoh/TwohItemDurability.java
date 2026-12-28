package rotp.addons.twoh;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.ItemRarity;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;

/** Prices and changes the vanilla components of a resolved stack. The caller owns target locks and payment. */
public final class TwohItemDurability {
    private TwohItemDurability() {}

    public enum Operation { REPAIR, UNCURSE, UNBREAKABLE, DURABILITY }

    /**
     * Value is the requested extra for durability or 0/1 for disabling/enabling unbreakable.
     * Repair and uncurse have no value.
     */
    public static Quote quote(ItemStack stack, Operation operation, int value, int maxFactor,
            OverwriteCost costs, double multiplier) {
        return quote(stack, operation, value, maxFactor, costs, multiplier, null);
    }

    /** Quotes the current server limits, clamping the requested extra durability before pricing it. */
    public static Quote quote(ServerPlayer player, ItemStack stack, Operation operation, int value,
            OverwriteCost costs, double multiplier) {
        int maxFactor = TwohConfig.value(TwohConfig.ITEM_EXTRA_DURABILITY_MAX_FACTOR);
        return quote(stack, operation, value, maxFactor, costs, multiplier, player);
    }

    private static Quote quote(ItemStack stack, Operation operation, int value, int maxFactor,
            OverwriteCost costs, double multiplier, @Nullable ServerPlayer player) {
        if (StandProof.protects(stack)) {
            return new Quote(Code.SPECIAL);
        }
        if (stack.isEmpty()) {
            return new Quote(Code.WRONG_TARGET);
        }
        ItemRarity rarity = ItemRarity.valueOf(stack.getRarity().name());
        return switch (operation) {
            case REPAIR -> {
                int damage = stack.getDamageValue();
                yield damage > 0
                        ? new Quote(stack, operation, 0, costs.repairItem(rarity, damage, multiplier))
                        : new Quote(Code.WRONG_TARGET);
            }
            case UNCURSE -> hasCurse(stack, DataComponents.ENCHANTMENTS)
                    || hasCurse(stack, DataComponents.STORED_ENCHANTMENTS)
                    ? new Quote(stack, operation, 0, costs.uncurseItem(rarity, multiplier))
                    : new Quote(Code.WRONG_TARGET);
            case UNBREAKABLE -> quoteUnbreakable(stack, value, costs.unbreakableItem(rarity, multiplier), player);
            case DURABILITY -> quoteDurability(stack, value, maxFactor, costs.unbreakableItem(rarity, multiplier), player);
        };
    }

    /** The durability a stack has above its item's own. */
    static int extra(ItemStack stack) {
        return Math.max(0, stack.getMaxDamage() - stack.getItem().getDefaultInstance().getMaxDamage());
    }

    private static Quote quoteDurability(ItemStack stack, int extra, int maxFactor, Price unbreakable,
            @Nullable ServerPlayer player) {
        int originalMax = stack.getItem().getDefaultInstance().getMaxDamage();
        if (originalMax <= 0 || stack.getMaxStackSize() != 1 || stack.getCount() != 1
                || maxFactor < 1 || maxFactor > 100 || extra < 0) {
            return new Quote(Code.WRONG_TARGET);
        }
        if (player != null && extra > 0) {
            var limits = TwohCorpseLimits.limitsFor(player, TheWorldOverHeavenAddon.id("item_durability"));
            double maxPercent = Math.min(100.0 * maxFactor, limits.number("max_bonus_percent", 100.0 * maxFactor));
            int maxExtra = (int) Math.min(Integer.MAX_VALUE - originalMax, Math.max(0, originalMax * maxPercent / 100));
            extra = Math.min(extra, maxExtra);
        }
        if (extra > (long) originalMax * maxFactor || (long) originalMax + extra > Integer.MAX_VALUE) {
            return new Quote(Code.WRONG_TARGET);
        }
        // Taking the bonus off gives the item back as it was.
        if (extra == 0) return new Quote(stack, Operation.DURABILITY, 0, Price.FREE);
        long souls = OverwriteCost.durabilityPrice(unbreakable.souls(), extra, originalMax, maxFactor);
        return new Quote(stack, Operation.DURABILITY, originalMax + extra, new Price(souls, true));
    }

    private static Quote quoteUnbreakable(ItemStack stack, int value, Price enabledPrice, @Nullable ServerPlayer player) {
        if (value != 0 && value != 1 || value == 1 && stack.getMaxDamage() <= 0) {
            return new Quote(Code.WRONG_TARGET);
        }
        if (stack.has(DataComponents.UNBREAKABLE) == (value == 1)) {
            return new Quote(Code.ALREADY_EXISTS);
        }
        if (player != null && value == 1) {
            var limits = TwohCorpseLimits.limitsFor(player, TheWorldOverHeavenAddon.id("item_unbreakable"));
            if (stack.getItem().getDefaultInstance().getMaxDamage() > limits.number("max_durability", Integer.MAX_VALUE)) {
                return new Quote(Code.CORPSE_PART_REQUIRED, new Requirement(TwohCorpseLimits.part("left_arm"), 0, false));
            }
        }
        return new Quote(stack, Operation.UNBREAKABLE, value, value == 1 ? enabledPrice : Price.FREE);
    }

    private static boolean hasCurse(ItemStack stack, DataComponentType<ItemEnchantments> component) {
        return stack.getOrDefault(component, ItemEnchantments.EMPTY).keySet().stream()
                .anyMatch(enchantment -> enchantment.is(EnchantmentTags.CURSE));
    }

    private static void removeCurses(ItemStack stack, DataComponentType<ItemEnchantments> component) {
        if (hasCurse(stack, component)) {
            var enchantments = new ItemEnchantments.Mutable(stack.get(component));
            enchantments.removeIf(enchantment -> enchantment.is(EnchantmentTags.CURSE));
            stack.set(component, enchantments.toImmutable());
        }
    }

    public static final class Quote {
        private final Code code;
        private final Price price;
        private final @Nullable Requirement need;
        private final ItemStack target;
        private final ItemStack before;
        private final Operation operation;
        private final int value;
        private boolean applied;

        private Quote(Code code) {
            this(code, null);
        }

        private Quote(Code code, @Nullable Requirement need) {
            this.code = code;
            this.price = Price.FREE;
            this.need = need;
            this.target = ItemStack.EMPTY;
            this.before = ItemStack.EMPTY;
            this.operation = null;
            this.value = 0;
        }

        private Quote(ItemStack stack, Operation operation, int value, Price price) {
            this.code = Code.OK;
            this.price = price;
            this.need = null;
            this.target = stack;
            this.before = stack.copy();
            this.operation = operation;
            this.value = value;
        }

        public Code code() {
            return code;
        }

        public Price price() {
            return price;
        }

        public @Nullable Requirement need() {
            return need;
        }

        /** Apply once, on the server thread, to the caller's freshly revalidated stack. */
        public Code apply(ItemStack stack) {
            return apply(stack, stack);
        }

        /** Apply to a pending replacement while the original stack remains locked for settlement. */
        Code applyToReplacement(ItemStack original, ItemStack replacement) {
            return apply(original, replacement);
        }

        private Code apply(ItemStack original, ItemStack stack) {
            if (StandProof.protects(original)) {
                return Code.SPECIAL;
            }
            if (code != Code.OK) {
                return code;
            }
            if (applied || original != target || !ItemStack.matches(before, original) || !ItemStack.matches(before, stack)) {
                return Code.TARGET_LOST;
            }
            applied = true;
            switch (operation) {
                case REPAIR -> stack.setDamageValue(0);
                case UNCURSE -> {
                    removeCurses(stack, DataComponents.ENCHANTMENTS);
                    removeCurses(stack, DataComponents.STORED_ENCHANTMENTS);
                }
                case UNBREAKABLE -> {
                    if (value == 0) {
                        stack.remove(DataComponents.UNBREAKABLE);
                    }
                    else {
                        stack.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
                    }
                }
                case DURABILITY -> {
                    // Setting the prototype value clears the patch rather than masking the item's default.
                    Integer maxDamage = value == 0 ? stack.getPrototype().get(DataComponents.MAX_DAMAGE)
                            : Integer.valueOf(value);
                    stack.set(DataComponents.MAX_DAMAGE, maxDamage);
                }
            }
            return Code.OK;
        }
    }
}
