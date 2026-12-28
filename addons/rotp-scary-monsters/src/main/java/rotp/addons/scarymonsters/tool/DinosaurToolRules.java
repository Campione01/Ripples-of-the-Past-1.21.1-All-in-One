package rotp.addons.scarymonsters.tool;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import rotp.addons.scarymonsters.ScaryInfections;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.object.ObjectRules;

public final class DinosaurToolRules {
    private static final List<ToolRefusal> ORDER = List.of(ToolRefusal.EMPTY_HAND, ToolRefusal.BLOCK_ITEM,
            ToolRefusal.NO_DURABILITY, ToolRefusal.UNBREAKABLE, ToolRefusal.MOD_MANAGED, ToolRefusal.ENCHANTED,
            ToolRefusal.ALREADY, ToolRefusal.BLACKLISTED, ToolRefusal.CAP_FULL);
    private static final ClassValue<Boolean> CUSTOM_DURABILITY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return overrides(type, "getMaxDamage", ItemStack.class)
                    || overrides(type, "getDamage", ItemStack.class)
                    || overrides(type, "setDamage", ItemStack.class, int.class)
                    || overrides(type, "damageItem", ItemStack.class, int.class, LivingEntity.class, Consumer.class)
                    || overrides(type, "isDamageable", ItemStack.class);
        }
    };

    @Nullable private static volatile HolderLookup.RegistryLookup<Enchantment> serverEnchantments;
    @Nullable private static volatile HolderLookup.RegistryLookup<Enchantment> clientEnchantments;

    private DinosaurToolRules() {}

    public static void enchantmentLookup(boolean fromClient, @Nullable HolderLookup.RegistryLookup<Enchantment> lookup) {
        if (fromClient) clientEnchantments = lookup;
        else serverEnchantments = lookup;
    }

    public static boolean enchanted(ItemStack stack) {
        var lookup = DinosaurTools.clientView() ? clientEnchantments : serverEnchantments;
        return lookup != null ? !stack.getAllEnchantments(lookup).isEmpty() : stack.isEnchanted();
    }

    public static Optional<ToolRefusal> refusal(ItemStack stack) {
        boolean home = hostsAnubis(stack);
        return firstRefusal(reason -> switch (reason) {
            case EMPTY_HAND -> stack.isEmpty();
            case BLOCK_ITEM -> !home && stack.getItem() instanceof BlockItem;
            case NO_DURABILITY -> !home && (!stack.has(DataComponents.MAX_DAMAGE) || !stack.has(DataComponents.DAMAGE));
            case UNBREAKABLE -> !home && stack.has(DataComponents.UNBREAKABLE);
            case MOD_MANAGED -> !home && customDurability(stack.getItem().getClass());
            case ENCHANTED -> !home && enchanted(stack);
            case ALREADY -> DinosaurTools.isDinosaurized(stack);
            case BLACKLISTED -> ObjectRules.neverDinosaurify(home ? rotp.addons.anubis.dwelling.Dwellings.plainCopyOf(stack) : stack)
                    || ScaryInfections.isCorpsePart(stack)
                    || BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_replica"));
            case CAP_FULL, NOT_YOURS -> false;
        });
    }

    static boolean hostsAnubis(ItemStack stack) {
        var mods = net.neoforged.fml.ModList.get();
        return mods != null && mods.isLoaded("rotp_anubis") && rotp.addons.anubis.api.Dwelling.of(stack) != null;
    }

    static Optional<ToolRefusal> firstRefusal(Predicate<ToolRefusal> fails) {
        for (ToolRefusal reason : ORDER) if (fails.test(reason)) return Optional.of(reason);
        return Optional.empty();
    }

    static boolean customDurability(Class<?> type) {
        return CUSTOM_DURABILITY.get(type);
    }

    private static boolean overrides(Class<?> type, String name, Class<?>... parameters) {
        try {
            return type.getMethod(name, parameters).getDeclaringClass()
                    != Item.class.getMethod(name, parameters).getDeclaringClass();
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("Missing NeoForge durability method " + name, e);
        }
    }

    public static Set<ToolKind> kinds(ItemStack stack) {
        if (stack.isEmpty()) return Set.of();
        var result = EnumSet.noneOf(ToolKind.class);
        if (stack.has(DataComponents.TOOL)) result.add(ToolKind.TOOL);
        if (stack.getItem() instanceof ProjectileWeaponItem || stack.getItem() instanceof TridentItem) result.add(ToolKind.RANGED);
        var defaults = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        if (defaults.modifiers().isEmpty()) defaults = stack.getItem().getDefaultAttributeModifiers(stack);
        sums(defaults.modifiers()).forEach((key, amount) -> {
            if (amount > 0) result.add(key.attribute().equals(Attributes.ATTACK_DAMAGE) ? ToolKind.MELEE : ToolKind.ARMOR);
        });
        return Set.copyOf(result);
    }

    private record Key(Holder<Attribute> attribute, EquipmentSlotGroup slot) {}

    private static Map<Key, Double> sums(List<ItemAttributeModifiers.Entry> defaults) {
        Map<Key, Double> totals = new LinkedHashMap<>();
        for (var entry : defaults) {
            if (entry.modifier().operation() != AttributeModifier.Operation.ADD_VALUE) continue;
            var attribute = entry.attribute();
            if (attribute.equals(Attributes.ATTACK_DAMAGE) || isDefense(attribute, entry.slot())) {
                totals.merge(new Key(attribute, entry.slot()), entry.modifier().amount(), Double::sum);
            }
        }
        return totals;
    }

    private static boolean isDefense(Holder<Attribute> attribute, EquipmentSlotGroup slot) {
        return (attribute.equals(Attributes.ARMOR) || attribute.equals(Attributes.ARMOR_TOUGHNESS))
                && switch (slot) {
                    case HEAD, CHEST, LEGS, FEET, ARMOR, BODY -> true;
                    default -> false;
                };
    }

    public static List<ItemAttributeModifiers.Entry> bonuses(boolean tool, List<ItemAttributeModifiers.Entry> defaults,
            DinosaurTools.Tuning tuning) {
        List<ItemAttributeModifiers.Entry> bonuses = new ArrayList<>();
        if (tool && tuning.efficiency() > 0) {
            bonuses.add(new ItemAttributeModifiers.Entry(Attributes.BLOCK_BREAK_SPEED,
                    new AttributeModifier(ResourceLocation.fromNamespaceAndPath("scary_monsters", "dinosaurized/block_break_speed"), tuning.efficiency(),
                            AttributeModifier.Operation.ADD_MULTIPLIED_BASE), EquipmentSlotGroup.MAINHAND));
        }
        sums(defaults).forEach((key, amount) -> {
            if (!(amount > 0)) return;
            var attribute = key.attribute();
            boolean attack = attribute.equals(Attributes.ATTACK_DAMAGE);
            String path = attack ? "attack_damage" : attribute.equals(Attributes.ARMOR) ? "armor" : "armor_toughness";
            double extra = attack ? (amount + 1) * tuning.damage() : amount * tuning.defense();
            if (extra > 0) {
                var id = ResourceLocation.fromNamespaceAndPath("scary_monsters", "dinosaurized/" + path + "/" + key.slot().getSerializedName());
                bonuses.add(new ItemAttributeModifiers.Entry(attribute,
                        new AttributeModifier(id, extra, AttributeModifier.Operation.ADD_VALUE), key.slot()));
            }
        });
        return bonuses;
    }

    public static int repairAmount(double maxHealth, double perHealth, int minimum, int maximum) {
        return Math.min(maximum, Math.max(minimum, (int) Math.ceil(maxHealth * perHealth)));
    }

    public static int boostedMax(int base, double bonus) {
        if (base <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, base + Math.max(1L, (long) Math.floor(base * bonus)));
    }

    public static int scaleDamage(int damage, int before, int after) {
        if (before <= 0 || after <= 0 || damage <= 0) return 0;
        long scaled = ((long) damage * after + before - 1) / before;
        return (int) Math.min(after - 1L, scaled);
    }

    public static int cap(int resolveLevel, DinosaurTools.Tuning tuning) {
        return cap(resolveLevel, ScaryMonstersConfig.TOOL_CAP.get(), ScaryMonstersConfig.TOOL_CAP_RISES.get());
    }

    public static int cap(int resolveLevel, int base, List<? extends Integer> rises) {
        return base + (int) rises.stream().distinct().filter(level -> level <= resolveLevel).count();
    }

    public static int nextRise(int resolveLevel, List<? extends Integer> rises) {
        return rises.stream().mapToInt(Integer::intValue).filter(level -> level > resolveLevel).min().orElse(-1);
    }
}
