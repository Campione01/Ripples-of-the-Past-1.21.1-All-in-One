package rotp.addons.twoh.overwrite;

import java.util.Comparator;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.neoforged.neoforge.common.BooleanAttribute;
import org.jetbrains.annotations.Nullable;

/** Runtime attribute identity and arithmetic shared by the editor, the price and state installation. */
public final class RegistryAttributes {
    public enum Input { VALUE, PERCENT, TOGGLE }

    private static final TagKey<Attribute> CONTEXTUAL = TagKey.create(Registries.ATTRIBUTE,
            ResourceLocation.fromNamespaceAndPath("puffish_attributes", "dynamic"));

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

    public static AttributeInstance baseline(AttributeInstance instance, ResourceLocation attribute) {
        var probe = new AttributeInstance(instance.getAttribute(), ignored -> {});
        probe.replaceFrom(instance);
        probe.removeModifier(ValueOverwrites.modifierId(attribute));
        return probe;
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
        double base = 0;
        for (var modifier : instance.getModifiers(Operation.ADD_VALUE).values()) base += modifier.amount();
        double value = base;
        for (var modifier : instance.getModifiers(Operation.ADD_MULTIPLIED_BASE).values()) value += base * modifier.amount();
        for (var modifier : instance.getModifiers(Operation.ADD_MULTIPLIED_TOTAL).values()) value *= 1 + modifier.amount();
        return instance.getAttribute().value().sanitizeValue(value);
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

    static double desired(AttributeInstance instance, ResourceLocation attribute, Input input, double magnitude) {
        if (input == Input.PERCENT) {
            magnitude = atPercent(baseline(instance, attribute), magnitude);
        }
        return instance.getAttribute().value().sanitizeValue(magnitude);
    }
}
