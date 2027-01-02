package rotp.addons.twoh.overwrite;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.neoforged.neoforge.common.BooleanAttribute;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.limits.CorpseAttributeLimits;

/** Runtime attribute identity and arithmetic shared by the editor, the price and state installation. */
public final class RegistryAttributes {
    public enum Input { VALUE, PERCENT, TOGGLE }

    private static final TagKey<Attribute> CONTEXTUAL = TagKey.create(Registries.ATTRIBUTE,
            ResourceLocation.fromNamespaceAndPath("puffish_attributes", "dynamic"));
    private static final String MODIFIER_PREFIX = "ow/";

    private RegistryAttributes() {}

    public static List<ResourceLocation> ids() {
        return BuiltInRegistries.ATTRIBUTE.keySet().stream().sorted().toList();
    }

    static List<String> choices(Input input, String preferred) {
        return ids().stream().filter(id -> toggle(BuiltInRegistries.ATTRIBUTE.get(id)) == (input == Input.TOGGLE))
                .map(ResourceLocation::toString)
                .sorted(Comparator.comparing((String id) -> !id.equals(preferred)).thenComparing(id -> id))
                .toList();
    }

    public static boolean toggle(Attribute attribute) {
        return attribute instanceof BooleanAttribute;
    }

    public static int sentiment(Attribute attribute) {
        if (attribute == null) return 0;
        if (attribute.getStyle(true) == ChatFormatting.BLUE) return 1;
        if (attribute.getStyle(false) == ChatFormatting.BLUE) return -1;
        return 0;
    }

    @Nullable
    public static AttributeInstance instance(LivingEntity target, ResourceLocation attribute) {
        return BuiltInRegistries.ATTRIBUTE.getHolder(attribute).map(target::getAttribute).orElse(null);
    }

    /** The attribute without us: a copy that keeps its base and every modifier no overwrite wrote. */
    public static AttributeInstance baseline(AttributeInstance instance) {
        var probe = new AttributeInstance(instance.getAttribute(), ignored -> {});
        probe.replaceFrom(instance);
        removeWritten(probe);
        return probe;
    }

    /** Takes what overwrites wrote off every attribute of this being. */
    static void removeWritten(LivingEntity target) {
        for (var id : ids()) {
            var instance = instance(target, id);
            if (instance != null) removeWritten(instance);
        }
    }

    private static void removeWritten(AttributeInstance instance) {
        for (var modifier : instance.getModifiers()) {
            if (modifier.id().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID)
                    && modifier.id().getPath().startsWith(MODIFIER_PREFIX)) {
                instance.removeModifier(modifier.id());
            }
        }
    }

    /** The id of a modifier that an overwrite record puts on an attribute. */
    public static ResourceLocation modifierId(String path) {
        return TheWorldOverHeavenAddon.id(MODIFIER_PREFIX + path);
    }

    public static boolean contextual(Attribute attribute) {
        return Double.isNaN(attribute.getDefaultValue())
                && BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute).is(CONTEXTUAL);
    }

    public static double baseValue(AttributeInstance instance) {
        return contextual(instance.getAttribute().value()) ? 0 : instance.getBaseValue();
    }

    /** Puffish's contextual values have no persistent base. Evaluate their native modifiers at a reference base of zero. */
    public static double currentValue(AttributeInstance instance) {
        if (!contextual(instance.getAttribute().value())) return instance.getValue();
        return instance.getAttribute().value().sanitizeValue(unbounded(instance));
    }

    /** What the modifiers make of the base before the attribute's own bounds. */
    public static double unbounded(AttributeInstance instance) {
        double base = baseValue(instance);
        for (var modifier : instance.getModifiers(Operation.ADD_VALUE).values()) base += modifier.amount();
        double value = base;
        for (var modifier : instance.getModifiers(Operation.ADD_MULTIPLIED_BASE).values()) value += base * modifier.amount();
        for (var modifier : instance.getModifiers(Operation.ADD_MULTIPLIED_TOTAL).values()) value *= 1 + modifier.amount();
        return value;
    }

    /** The unbounded value with this relative operation at {@code magnitude} in place of its earlier write. */
    static double unbounded(AttributeInstance instance, OverwriteOperationDefinition operation, double magnitude) {
        var probe = new AttributeInstance(instance.getAttribute(), ignored -> {});
        probe.replaceFrom(instance);
        probe.addOrUpdateTransientModifier(new AttributeModifier(CorpseAttributeLimits.relativeModifierId(operation.id()),
                CorpseAttributeLimits.modifierAmount(operation, magnitude),
                Operation.valueOf(operation.attributeOperation().toUpperCase(Locale.ROOT))));
        return unbounded(probe);
    }

    /** The magnitude with which this relative operation leaves {@code value}; NaN where it moves nothing. */
    public static double magnitudeFor(AttributeInstance instance, OverwriteOperationDefinition operation, double value) {
        double reference = operation.magnitude().reference();
        double without = unbounded(instance, operation, 0);
        double slope = unbounded(instance, operation, reference) - without;
        return slope == 0 ? Double.NaN : (value - without) / slope * reference;
    }

    /** Zero has no useful percentage denominator. Use the native default, or one attribute unit if that is also zero. */
    public static double unit(AttributeInstance baseline) {
        double value = Math.abs(referenceValue(baseline));
        if (value != 0) return value;
        double fallback = Math.abs(baseline.getAttribute().value().getDefaultValue());
        return Double.isFinite(fallback) && fallback != 0 ? fallback : 1;
    }

    public static double referenceValue(AttributeInstance baseline) {
        double value = currentValue(baseline);
        if (Double.isFinite(value)) return value;
        double fallback = baseline.getAttribute().value().getDefaultValue();
        return Double.isFinite(fallback) ? fallback : 1;
    }

    public static double atPercent(AttributeInstance baseline, double percent) {
        return Math.clamp(Math.fma(percent / 100, unit(baseline), referenceValue(baseline)),
                -Double.MAX_VALUE, Double.MAX_VALUE);
    }

    /** The value that {@code magnitude} asks for, counted from this natural state of the attribute. */
    static double desired(AttributeInstance baseline, Input input, double magnitude) {
        return baseline.getAttribute().value().sanitizeValue(
                input == Input.PERCENT ? atPercent(baseline, magnitude) : magnitude);
    }
}
