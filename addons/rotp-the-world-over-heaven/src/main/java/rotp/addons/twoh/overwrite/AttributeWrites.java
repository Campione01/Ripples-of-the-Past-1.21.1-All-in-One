package rotp.addons.twoh.overwrite;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Beneficial;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.ModifierSpec;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.limits.CorpseAttributeLimits;

import java.util.List;
import java.util.Locale;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/**
 * An attribute of a being carries one of our records, whatever entry it was written through; a record holds every attribute
 * its entry writes. Values, caps and prices start from the natural value: the one the attribute has without us, and to
 * write it is to undo. All values are in the attribute's own unit; for the size they hold the inscribed size, which stands
 * beside the native scale attribute.
 */
public final class AttributeWrites {
    // Many natural values are floats: a speed of 0.1 is 0.10000000149.
    private static final double SAME = 1.0E-6;
    private static final ResourceLocation VALUE_ENTRY = id("attr_set");
    private static final ResourceLocation PERCENT_ENTRY = id("attr_percent");

    private AttributeWrites() {}

    public static boolean handles(Handler handler) {
        return handler == Handler.ATTRIBUTE || handler == Handler.ATTR_SET;
    }

    /** The attributes one write through this entry changes; empty for an entry of another kind. */
    static List<ResourceLocation> attributes(OverwriteOperationDefinition definition, String option) {
        return definition.handler() == Handler.ATTR_SET
                ? List.of(ResourceLocation.parse(definition.resolvedOption(option))) : definition.attributes();
    }

    /** The attributes this record stands on; empty for a record of another kind. */
    static List<ResourceLocation> attributes(StateRecord record) {
        return handles(record.handler()) ? record.modifiers().stream().map(ModifierSpec::attribute).toList() : List.of();
    }

    /** More than one only until the records of an older save are united. */
    static List<StateRecord> on(List<StateRecord> records, ResourceLocation attribute) {
        return records.stream().filter(record -> attributes(record).contains(attribute)).toList();
    }

    /** The lasting record that comes back on the attribute when a Heaven's record ends. */
    @Nullable
    static StateRecord under(StateRecord record, ResourceLocation attribute) {
        return record.realm() == null ? null
                : record.realm().covered().stream().filter(covered -> attributes(covered).contains(attribute)).findFirst().orElse(null);
    }

    static boolean addsNothing(StateRecord record, ResourceLocation attribute) {
        return record.modifiers().stream().allMatch(modifier -> !modifier.attribute().equals(attribute) || same(modifier.amount(), 0));
    }

    /** What stands on the attribute at least as long as a write that ends with his Heaven ({@code bound}) or never does. */
    @Nullable
    static StateRecord lasting(LivingEntity target, ResourceLocation attribute, boolean bound) {
        for (var record : on(OverwriteStates.records(target), attribute)) {
            var counted = record.realm() == null || bound ? record : under(record, attribute);
            if (counted != null && counted.expiresGameTime() == 0) return counted;
        }
        return null;
    }

    /** The value now, our records included. The being must have the attribute, here and in every method below. */
    public static double current(LivingEntity target, ResourceLocation attribute) {
        double value = RegistryAttributes.currentValue(RegistryAttributes.instance(target, attribute));
        return BodyScaleOverwrite.NATIVE_SCALE.equals(attribute) ? value * BodyScaleOverwrite.inscribed(target) : value;
    }

    static double natural(LivingEntity target, ResourceLocation attribute) {
        return RegistryAttributes.currentValue(baseline(target, attribute));
    }

    static AttributeInstance baseline(LivingEntity target, ResourceLocation attribute) {
        return RegistryAttributes.baseline(RegistryAttributes.instance(target, attribute));
    }

    /** The value with this record alone in place of whatever stands. */
    static double with(LivingEntity target, ResourceLocation attribute, StateRecord record) {
        var instance = baseline(target, attribute);
        if (BodyScaleOverwrite.is(record)) return instance.getValue() * BodyScaleOverwrite.factor(record.magnitude());
        for (var modifier : record.modifiers()) {
            if (modifier.attribute().equals(attribute)) {
                instance.addOrUpdateTransientModifier(new AttributeModifier(ValueOverwrites.modifierId(attribute),
                        modifier.amount(), AttributeModifier.Operation.valueOf(modifier.operation().toUpperCase(Locale.ROOT))));
            }
        }
        return RegistryAttributes.currentValue(instance);
    }

    /** The value this write leaves. */
    static double resulting(LivingEntity target, ResourceLocation attribute, OverwriteOperationDefinition definition,
            double magnitude) {
        var instance = baseline(target, attribute);
        if (definition.handler() == Handler.ATTR_SET) {
            return RegistryAttributes.desired(instance, definition.attributeInput(), magnitude);
        }
        return BodyScaleOverwrite.is(definition) ? instance.getValue() * BodyScaleOverwrite.factor(magnitude)
                : instance.getAttribute().value().sanitizeValue(RegistryAttributes.unbounded(instance, definition, magnitude));
    }

    /** One modifier for each attribute of the write; empty where the attribute cannot be brought to that value. */
    static List<ModifierSpec> modifiers(LivingEntity target, OverwriteOperationDefinition definition, String option,
            double magnitude) {
        return definition.handler() == Handler.ATTR_SET ? ValueOverwrites.modifiers(target, definition, option, magnitude)
                : definition.attributes().stream().map(attribute -> new ModifierSpec(attribute,
                        definition.attributeOperation(), CorpseAttributeLimits.modifierAmount(definition, magnitude))).toList();
    }

    /**
     * The modifiers of this record on another body, for those of its attributes which that one has. A written value is the same
     * value there, whatever is natural for it.
     */
    static List<ModifierSpec> modifiers(LivingEntity body, StateRecord record) {
        var present = record.modifiers().stream()
                .filter(modifier -> RegistryAttributes.instance(body, modifier.attribute()) != null).toList();
        var definition = OverwriteDefinitions.current().operation(record.operation());
        if (record.handler() != Handler.ATTR_SET || present.isEmpty() || definition == null) return present;
        var attribute = present.getFirst().attribute();
        return ValueOverwrites.modifiers(baseline(body, attribute), attribute,
                resulting(body, attribute, definition, record.magnitude()));
    }

    /** Whether the write asks for the natural value. It leaves no record and ends for good what stands on its attributes. */
    static boolean undoes(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude) {
        if (definition.handler() == Handler.ATTRIBUTE) return magnitude == 0;
        if (definition.handler() != Handler.ATTR_SET) return false;
        var attribute = attributes(definition, option).getFirst();
        return RegistryAttributes.instance(target, attribute) != null
                && same(resulting(target, attribute, definition, magnitude), natural(target, attribute));
    }

    /** Whether the write only undoes what its own author wrote. He may do that wherever he could write it. */
    static boolean undoesOwn(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition, String option,
            double magnitude) {
        if (!undoes(target, definition, option, magnitude)) return false;
        var records = attributes(definition, option).stream()
                .flatMap(attribute -> on(OverwriteStates.records(target), attribute).stream()).toList();
        return !records.isEmpty() && records.stream().allMatch(record -> record.author().equals(author.getUUID())
                && (record.realm() == null || record.realm().covered().stream().allMatch(covered ->
                        covered.author().equals(author.getUUID()))));
    }

    /** Whether the write changes a value, what becomes of it when its base changes, or how long it stands. */
    static boolean changes(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude,
            boolean bound) {
        if (undoes(target, definition, option, magnitude)) {
            var records = OverwriteStates.records(target);
            return attributes(definition, option).stream().anyMatch(attribute -> !on(records, attribute).isEmpty());
        }
        for (var modifier : modifiers(target, definition, option, magnitude)) {
            var attribute = modifier.attribute();
            if (RegistryAttributes.instance(target, attribute) == null) continue;
            double next = resulting(target, attribute, definition, magnitude);
            if (!same(next, current(target, attribute))) return true;
            var standing = lasting(target, attribute, bound);
            if (standing != null) {
                // Under a Heaven's record it may hold another value than the one that is there now.
                double held = with(target, attribute, standing);
                if (!same(next, held)) return true;
                // On a base of zero, where every percentage makes the same value, the record decides.
                if (same(held, natural(target, attribute)) && !same(standing, modifier)) return true;
            } else if (!on(OverwriteStates.records(target), attribute).isEmpty() || definition.handler() == Handler.ATTRIBUTE) {
                return true;
            }
        }
        return false;
    }

    private static boolean same(StateRecord standing, ModifierSpec modifier) {
        return standing.modifiers().stream().filter(other -> other.attribute().equals(modifier.attribute()))
                .allMatch(other -> same(other.amount(), modifier.amount())
                        && (modifier.amount() == 0 || other.operation().equals(modifier.operation())));
    }

    static boolean same(double first, double second) {
        return Math.abs(first - second) <= SAME * Math.max(1, Math.max(Math.abs(first), Math.abs(second)));
    }

    /** How far the write moves the first attribute it moves; negative for down. */
    public static double change(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude) {
        for (var attribute : attributes(definition, option)) {
            if (RegistryAttributes.instance(target, attribute) == null) continue;
            double now = current(target, attribute);
            double next = resulting(target, attribute, definition, magnitude);
            if (!same(next, now)) return next - now;
        }
        return definition.handler() == Handler.ATTRIBUTE ? magnitude : 0;
    }

    /**
     * Whether the write is good for the being as it is now; {@code own}: it writes on itself. To take back a part of what
     * helps it is not.
     */
    static boolean beneficial(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude,
            boolean own) {
        boolean moved = false;
        for (var attribute : attributes(definition, option)) {
            if (RegistryAttributes.instance(target, attribute) == null) continue;
            double now = current(target, attribute);
            double next = resulting(target, attribute, definition, magnitude);
            if (same(next, now)) continue;
            if (!helps(definition, attribute, next - now, own)) return false;
            moved = true;
        }
        return moved || definition.handler() == Handler.ATTRIBUTE && helpsUnmoved(definition, option, magnitude, own);
    }

    /** Whether the record of this write leaves the being worse off than it is by nature; {@code own}: it wrote it itself. */
    public static boolean harms(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude,
            boolean own) {
        boolean moved = false;
        for (var attribute : attributes(definition, option)) {
            if (RegistryAttributes.instance(target, attribute) == null) continue;
            double natural = natural(target, attribute);
            double next = resulting(target, attribute, definition, magnitude);
            if (same(next, natural)) continue;
            if (!helps(definition, attribute, next - natural, own)) return true;
            moved = true;
        }
        return !moved && definition.handler() == Handler.ATTRIBUTE && !helpsUnmoved(definition, option, magnitude, own);
    }

    private static boolean helpsUnmoved(OverwriteOperationDefinition definition, String option, double magnitude, boolean own) {
        return definition.isBeneficial(magnitude, option) && (own || !resizes(definition, option));
    }

    /** A body made smaller or larger keeps its strength only by its own hand: from anybody else it is an attack. */
    static boolean resizes(OverwriteOperationDefinition definition, String option) {
        return attributes(definition, option).contains(BodyScaleOverwrite.NATIVE_SCALE);
    }

    /** Whether a change of this sign is good for a being, by the entry's own word; {@code own}: it writes on itself. */
    static boolean helps(OverwriteOperationDefinition definition, ResourceLocation attribute, double change, boolean own) {
        if (!own && attribute.equals(BodyScaleOverwrite.NATIVE_SCALE)) return false;
        if (definition.handler() == Handler.ATTRIBUTE || definition.beneficial() != Beneficial.BY_SIGN) {
            return definition.isBeneficial(change, attribute.toString());
        }
        var absolute = OverwriteDefinitions.current().operation(VALUE_ENTRY);
        int good = (absolute == null || definition.attributeInput() == RegistryAttributes.Input.VALUE ? definition : absolute)
                .attributeGoodDirection(attribute.toString());
        return good != 0 && Math.signum(change) == good;
    }

    /** What a list calls the record. One that lost an attribute to another write is named by the one it kept. */
    public record Label(ResourceLocation operation, String option) {}

    public static Label label(StateRecord record) {
        var attributes = attributes(record);
        var definition = attributes.size() == 1 ? OverwriteDefinitions.current().operation(record.operation()) : null;
        return definition != null && definition.attributes().size() > 1 && definition.magnitude().unit().equals("percent")
                && OverwriteDefinitions.current().operation(PERCENT_ENTRY) != null
                ? new Label(PERCENT_ENTRY, attributes.getFirst().toString()) : new Label(record.operation(), record.option());
    }
}
