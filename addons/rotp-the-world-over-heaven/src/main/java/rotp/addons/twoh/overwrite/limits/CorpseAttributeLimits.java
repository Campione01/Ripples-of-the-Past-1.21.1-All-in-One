package rotp.addons.twoh.overwrite.limits;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Magnitude;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.ValueOverwrites;
import rotp.addons.twoh.overwrite.RegistryAttributes;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.MOD_ID;
import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

public final class CorpseAttributeLimits {
    private static final ResourceLocation RANGE_PROBE = id("attr_range_probe");
    private static final Set<String> NATIVE_UNITS = Set.of("attack_knockback", "luck", "max_absorption",
            "oxygen_bonus", "spawn_reinforcements", "sweeping_damage_ratio");
    private static final Set<String> ADDITIVE_PERCENTAGES = Set.of("explosion_knockback_resistance",
            "knockback_resistance", "mining_efficiency", "movement_efficiency", "water_movement_efficiency");

    private CorpseAttributeLimits() {}

    public static double clamp(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
                               String option, double magnitude) {
        return clamp(target, definition, option, magnitude, operation -> TwohCorpseLimits.limitsFor(author, operation));
    }

    public static boolean valid(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
                                String option, double magnitude) {
        return clamp(author, target, definition, option, magnitude) == magnitude;
    }

    static double clamp(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude,
                        Function<ResourceLocation, Limits> limits) {
        Handler handler = definition.handler();
        if (handler != Handler.ATTRIBUTE && handler != Handler.ATTR_SET) {
            return magnitude;
        }
        if (!definition.acceptsParameters(magnitude, option, null)) {
            return Double.NaN;
        }
        if (handler == Handler.ATTR_SET) {
            return clampAbsolute(target, definition, definition.resolvedOption(option), magnitude, limits);
        }
        return clampRelative(target, definition, magnitude, limits);
    }

    public static double modifierAmount(OverwriteOperationDefinition definition, double magnitude) {
        return nativeUnits(definition) ? magnitude : magnitude / 100;
    }

    public static ResourceLocation relativeModifierId(ResourceLocation operation) {
        String path = operation.getNamespace().equals(MOD_ID) ? operation.getPath()
                : operation.getNamespace() + "/" + operation.getPath();
        return id("ow/" + path);
    }

    private static double clampRelative(LivingEntity target, OverwriteOperationDefinition definition, double magnitude,
                                        Function<ResourceLocation, Limits> limits) {
        Magnitude declared = definition.magnitude();
        double min = declared.min();
        double max = declared.max();
        for (ResourceLocation attribute : definition.attributes()) {
            AttributeInstance instance = attribute(target, attribute);
            if (instance == null) {
                return Double.NaN;
            }
            String key = canonicalKey(attribute);
            if (key == null) {
                continue;
            }
            Interval range = range(key, limits);
            if (range.min() > range.max()) {
                return Double.NaN;
            }
            double conversion = relativeConversion(definition, instance, key);
            double first = range.min() * conversion;
            double second = range.max() * conversion;
            min = Math.max(min, Math.min(first, second));
            max = Math.min(max, Math.max(first, second));
        }
        return clampToStep(magnitude, declared, min, max);
    }

    private static double relativeConversion(OverwriteOperationDefinition definition, AttributeInstance instance,
                                             String key) {
        Operation expected = canonicalOperation(key);
        Operation actual = Operation.valueOf(definition.attributeOperation().toUpperCase(Locale.ROOT));
        double unitScale = nativeAmount(key, 1) / modifierAmount(definition, 1);
        if (actual == expected) {
            return unitScale;
        }
        // Alternate data-pack operations share the same cap on their native contribution.
        // The product of existing total modifiers is common to all three operations and cancels out.
        ResourceLocation replaced = relativeModifierId(definition.id());
        double base = instance.getBaseValue();
        for (var modifier : instance.getModifiers(Operation.ADD_VALUE).values()) {
            if (!modifier.id().equals(replaced)) {
                base += modifier.amount();
            }
        }
        double multiplier = 1;
        for (var modifier : instance.getModifiers(Operation.ADD_MULTIPLIED_BASE).values()) {
            if (!modifier.id().equals(replaced)) {
                multiplier += modifier.amount();
            }
        }
        double actualSlope = switch (actual) {
            case ADD_VALUE -> multiplier;
            case ADD_MULTIPLIED_BASE -> base;
            case ADD_MULTIPLIED_TOTAL -> base * multiplier;
        };
        double expectedSlope = expected == Operation.ADD_VALUE ? multiplier : base;
        return actualSlope == 0 ? unitScale : unitScale * expectedSlope / actualSlope;
    }

    private static double clampAbsolute(LivingEntity target, OverwriteOperationDefinition definition,
                                        String option, double magnitude, Function<ResourceLocation, Limits> limits) {
        ResourceLocation attribute = ResourceLocation.tryParse(option);
        AttributeInstance instance = attribute == null ? null : attribute(target, attribute);
        if (instance == null) {
            return Double.NaN;
        }
        boolean toggle = RegistryAttributes.toggle(instance.getAttribute().value());
        var input = definition.attributeInput();
        if (toggle) {
            return input == RegistryAttributes.Input.TOGGLE && (magnitude == 0 || magnitude == 1) ? magnitude : Double.NaN;
        }
        if (input == RegistryAttributes.Input.TOGGLE) return Double.NaN;
        var absolute = absoluteRange(target, attribute, instance, limits);
        Bounds allowed = input == RegistryAttributes.Input.PERCENT ? percentRange(attribute, instance, absolute, limits) : absolute;
        double min = Math.max(definition.magnitude().min(), allowed.min());
        double max = Math.min(definition.magnitude().max(), allowed.max());
        return min <= max ? Math.clamp(magnitude, min, max) : Double.NaN;
    }

    public static Bounds percentBounds(ServerPlayer author, @Nullable LivingEntity target, ResourceLocation attribute) {
        return percentBounds(target, attribute, operation -> TwohCorpseLimits.limitsFor(author, operation));
    }

    private static Bounds percentBounds(@Nullable LivingEntity target, ResourceLocation attribute,
            Function<ResourceLocation, Limits> limits) {
        var instance = target == null ? null : attribute(target, attribute);
        return instance == null ? registryPercentRange(attribute, limits)
                : percentRange(attribute, instance, absoluteRange(target, attribute, instance, limits), limits);
    }

    @Nullable
    public static Bounds absoluteBounds(ServerPlayer author, LivingEntity target, ResourceLocation attribute) {
        var instance = attribute(target, attribute);
        return instance == null ? null
                : absoluteRange(target, attribute, instance, operation -> TwohCorpseLimits.limitsFor(author, operation));
    }

    private static Bounds percentRange(ResourceLocation attribute, AttributeInstance instance, Bounds absolute,
            Function<ResourceLocation, Limits> limits) {
        if (RegistryAttributes.toggle(instance.getAttribute().value())) return new Bounds(0, 1);
        var baseline = RegistryAttributes.baseline(instance, attribute);
        double up = RegistryAttributes.unit(baseline);
        double from = RegistryAttributes.referenceValue(baseline);
        var registry = registryPercentRange(attribute, limits);
        double min = Math.max(registry.min(), (absolute.min() - from) / up * 100);
        double max = Math.min(registry.max(), (absolute.max() - from) / up * 100);
        // An outside modifier can put the baseline beyond our inscription bounds.
        return min <= max ? new Bounds(min, max) : new Bounds(0, 0);
    }

    private static Bounds registryPercentRange(ResourceLocation attribute, Function<ResourceLocation, Limits> limits) {
        if (attribute.equals(ResourceLocation.withDefaultNamespace("generic.scale"))) {
            var scale = range("scale", limits);
            return new Bounds(scale.min(), scale.max());
        }
        var defaults = limits.apply(id("attribute_registry_default"));
        var namespace = limits.apply(id("attribute_namespace/" + attribute.getNamespace()));
        var exact = limits.apply(id("attribute_id/" + attribute.getNamespace() + "/" + attribute.getPath()));
        double min = exact.number("min_percent", namespace.number("min_percent", defaults.number("min_percent", -25)));
        double max = exact.number("max_percent", namespace.number("max_percent", defaults.number("max_percent", 25)));
        min = Math.clamp(min, -100, 1500);
        max = Math.clamp(max, -100, 1500);
        return min <= max ? new Bounds(min, max) : new Bounds(0, 0);
    }

    private static Bounds absoluteRange(LivingEntity target, ResourceLocation attribute, AttributeInstance instance,
            Function<ResourceLocation, Limits> limits) {
        if (RegistryAttributes.toggle(instance.getAttribute().value())) return new Bounds(0, 1);
        var probe = RegistryAttributes.baseline(instance, attribute);
        // The native baseline includes equipment and unrelated modifiers. Earlier TWOH writes cannot move the bounds.
        for (var record : OverwriteStates.records(target)) {
            if (record.handler() == Handler.ATTRIBUTE) {
                probe.removeModifier(relativeModifierId(record.operation()));
            }
        }
        String key = canonicalKey(attribute);
        if (key == null) {
            var range = registryPercentRange(attribute, limits);
            var nativeAttribute = probe.getAttribute().value();
            return new Bounds(nativeAttribute.sanitizeValue(RegistryAttributes.atPercent(probe, range.min())),
                    nativeAttribute.sanitizeValue(RegistryAttributes.atPercent(probe, range.max())));
        }
        Interval range = range(key, limits);
        Operation operation = canonicalOperation(key);
        if (operation == Operation.ADD_MULTIPLIED_BASE && probe.getValue() == 0) {
            var nativeAttribute = probe.getAttribute().value();
            return new Bounds(nativeAttribute.sanitizeValue(RegistryAttributes.atPercent(probe, range.min())),
                    nativeAttribute.sanitizeValue(RegistryAttributes.atPercent(probe, range.max())));
        }
        probe.addOrUpdateTransientModifier(new AttributeModifier(RANGE_PROBE, nativeAmount(key, range.min()), operation));
        double first = probe.getValue();
        probe.addOrUpdateTransientModifier(new AttributeModifier(RANGE_PROBE, nativeAmount(key, range.max()), operation));
        double second = probe.getValue();
        return new Bounds(Math.min(first, second), Math.max(first, second));
    }

    private static double clampToStep(double value, Magnitude magnitude, double min, double max) {
        if (min > max) {
            return Double.NaN;
        }
        if (value >= min && value <= max) {
            return value;
        }
        double boundary = value < min ? min : max;
        if (magnitude.accepts(boundary)) {
            return boundary;
        }
        double stepIndex = (boundary - magnitude.min()) / magnitude.step();
        double clamped = Math.fma(value < min ? Math.ceil(stepIndex) : Math.floor(stepIndex),
                magnitude.step(), magnitude.min());
        return clamped >= min && clamped <= max && magnitude.accepts(clamped) ? clamped : Double.NaN;
    }

    private static Operation canonicalOperation(String key) {
        return NATIVE_UNITS.contains(key) || ADDITIVE_PERCENTAGES.contains(key)
                ? Operation.ADD_VALUE : Operation.ADD_MULTIPLIED_BASE;
    }

    private static double nativeAmount(String key, double magnitude) {
        return NATIVE_UNITS.contains(key) ? magnitude : magnitude / 100;
    }

    private static boolean nativeUnits(OverwriteOperationDefinition definition) {
        return definition.attributeOperation().equals("add_value") && definition.magnitude().unit().equals("attribute")
                && definition.attributes().stream().allMatch(attribute -> {
                    String key = canonicalKey(attribute);
                    return key != null && (key.equals("armor") || canonicalOperation(key) == Operation.ADD_VALUE);
                });
    }

    @Nullable
    private static AttributeInstance attribute(LivingEntity target, ResourceLocation attribute) {
        return RegistryAttributes.instance(target, attribute);
    }

    @Nullable
    private static String canonicalKey(ResourceLocation attribute) {
        if (!attribute.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) {
            return null;
        }
        return switch (attribute.getPath()) {
            case "generic.armor", "generic.armor_toughness" -> "armor";
            case "player.block_interaction_range", "player.entity_interaction_range" -> "interaction_range";
            case "generic.attack_damage", "generic.attack_knockback", "generic.attack_speed", "generic.burning_time",
                    "generic.explosion_knockback_resistance", "generic.fall_damage_multiplier", "generic.flying_speed",
                    "generic.follow_range", "generic.gravity", "generic.jump_strength", "generic.knockback_resistance",
                    "generic.luck", "generic.max_absorption", "generic.max_health", "generic.movement_efficiency",
                    "generic.movement_speed", "generic.oxygen_bonus", "generic.safe_fall_distance", "generic.scale",
                    "generic.step_height", "generic.water_movement_efficiency", "player.block_break_speed",
                    "player.mining_efficiency", "player.sneaking_speed", "player.submerged_mining_speed",
                    "player.sweeping_damage_ratio", "zombie.spawn_reinforcements" ->
                    attribute.getPath().substring(attribute.getPath().indexOf('.') + 1);
            default -> null;
        };
    }

    private static Interval range(String key, Function<ResourceLocation, Limits> limits) {
        ResourceLocation operation = id("attr/" + key);
        var data = limits.apply(operation);
        var definition = OverwriteDefinitions.current().operation(operation);
        Magnitude magnitude = definition == null ? null : definition.magnitude();
        // Definition fallbacks may use a different unit than the canonical corpse-limit data.
        double conversion = magnitude == null ? 0 : modifierAmount(definition, 1) / nativeAmount(key, 1);
        double fallbackMin = magnitude == null ? 0 : magnitude.min() * conversion;
        double fallbackMax = magnitude == null ? 0 : magnitude.max() * conversion;
        return new Interval(data.number("min", fallbackMin), data.number("max", fallbackMax));
    }

    private record Interval(double min, double max) {}

    public record Bounds(double min, double max) {}
}
