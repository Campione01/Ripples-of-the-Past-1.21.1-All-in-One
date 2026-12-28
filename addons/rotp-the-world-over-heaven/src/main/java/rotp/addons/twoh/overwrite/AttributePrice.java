package rotp.addons.twoh.overwrite;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/**
 * A write on an attribute costs what the whole change from the natural value costs, through every entry the same: the
 * lowest price any of them asks for it. What a standing record that lasts as long already does of it comes off; what the
 * write undoes of somebody else's record is added. All results are in souls, before the realm's and the server's factors.
 */
final class AttributePrice {
    /** {@code bound}: the write ends with the author's Heaven. */
    record Terms(UUID author, boolean bound) {}

    /** To make a being stronger costs twice what the same change against it does. */
    private static final double HELPFUL = 2;

    private final LivingEntity target;
    private final OverwriteCost cost;
    private final LivingKind kind;
    private final double maxHealth;
    private final boolean own;

    private AttributePrice(LivingEntity target, OverwriteCost cost, LivingKind kind, boolean own) {
        this.target = target;
        this.cost = cost;
        this.kind = kind;
        this.own = own;
        // A body whose health was lowered first must not get cheaper for the next write.
        maxHealth = RegistryAttributes.baseline(target.getAttribute(Attributes.MAX_HEALTH)).getValue();
    }

    static double of(Terms terms, LivingEntity target, OverwriteOperationDefinition definition, String option,
            double magnitude, OverwriteCost cost, LivingKind kind) {
        double souls = new AttributePrice(target, cost, kind, target.getUUID().equals(terms.author()))
                .souls(terms, definition, option, magnitude);
        // The game keeps many bases as floats (a speed of 0.10000000149): that noise must not cost a whole soul.
        return souls < 0.001 ? souls : Math.round(souls * 1000) / 1000.0;
    }

    private double souls(Terms terms, OverwriteOperationDefinition definition, String option, double magnitude) {
        boolean changed = false;
        double together = 0;
        double paid = 0;
        var undone = new HashMap<UUID, Double>();
        for (var attribute : AttributeWrites.attributes(definition, option)) {
            double natural = AttributeWrites.natural(target, attribute);
            double result = AttributeWrites.resulting(target, attribute, definition, magnitude);
            if (!AttributeWrites.same(result, natural)) {
                changed = true;
                together += lowest(attribute, natural, result, false);
            }
            var standing = AttributeWrites.lasting(target, attribute, terms.bound());
            // One entry for two attributes costs once, so what stands on both counts once as well.
            if (standing != null) paid = Math.max(paid, paid(standing, attribute, natural, result, definition, magnitude));
            StateRecord costliest = null;
            double most = 0;
            for (var record : AttributeWrites.on(OverwriteStates.records(target), attribute)) {
                // A write for good also ends the one that waits under a record of his Heaven.
                var under = terms.bound() ? null : AttributeWrites.under(record, attribute);
                for (var ended : under == null ? List.of(record) : List.of(record, under)) {
                    double souls = ended.author().equals(terms.author()) ? 0
                            : undone(ended, attribute, natural, result, definition, magnitude);
                    if (souls > most) {
                        costliest = ended;
                        most = souls;
                    }
                }
            }
            // A record on two attributes cost its writer once, and is undone once.
            if (costliest != null) undone.merge(costliest.id(), most, Math::max);
        }
        double own = asked(definition, AttributeWrites.attributes(definition, option).getFirst(), magnitude, false);
        // Written for later, on a value that is zero now, a percentage keeps its own price.
        double whole = changed ? Math.min(own, together) : definition.handler() == Handler.ATTRIBUTE ? own : 0;
        return Math.max(0, whole - paid) + undone.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    private double paid(StateRecord standing, ResourceLocation attribute, double natural, double result,
            OverwriteOperationDefinition definition, double magnitude) {
        double value = AttributeWrites.with(target, attribute, standing);
        if (AttributeWrites.same(value, natural)) {
            return definition.handler() == Handler.ATTRIBUTE && standing.operation().equals(definition.id())
                    && Math.signum(standing.magnitude()) == Math.signum(magnitude)
                    ? asked(definition, attribute, standing.magnitude(), false) : 0;
        }
        return Math.signum(value - natural) == Math.signum(result - natural)
                ? finite(lowest(attribute, natural, value, false)) : 0;
    }

    private double undone(StateRecord record, ResourceLocation attribute, double natural, double result,
            OverwriteOperationDefinition definition, double magnitude) {
        double value = AttributeWrites.with(target, attribute, record);
        if (AttributeWrites.same(value, natural)) {
            // A percentage waiting on a value that is zero now is worth what it cost.
            var entry = OverwriteDefinitions.current().operation(record.operation());
            if (entry == null || entry.handler() != Handler.ATTRIBUTE) return 0;
            double all = asked(entry, attribute, record.magnitude(), true);
            return entry.id().equals(definition.id()) && Math.signum(record.magnitude()) == Math.signum(magnitude)
                    ? Math.max(0, all - asked(entry, attribute, magnitude, true)) : all;
        }
        double all = finite(lowest(attribute, natural, value, true));
        if (Math.signum(value - natural) != Math.signum(result - natural)) return all;
        return Math.abs(result - natural) >= Math.abs(value - natural) ? 0
                : Math.max(0, all - finite(lowest(attribute, natural, result, true)));
    }

    private static double finite(double souls) {
        return Double.isFinite(souls) ? souls : 0;
    }

    /** From the natural value to {@code value}, or back from it; infinite where no entry reaches that value. */
    private double lowest(ResourceLocation attribute, double natural, double value, boolean back) {
        var baseline = AttributeWrites.baseline(target, attribute);
        boolean toggle = RegistryAttributes.toggle(baseline.getAttribute().value());
        double lowest = Double.POSITIVE_INFINITY;
        for (var entry : OverwriteDefinitions.current().operations()) {
            if (!entry.enabled() || !AttributeWrites.handles(entry.handler())) continue;
            double magnitude = Double.NaN;
            if (entry.handler() == Handler.ATTR_SET) {
                magnitude = switch (entry.attributeInput()) {
                    case VALUE -> toggle ? Double.NaN : value;
                    case PERCENT -> toggle ? Double.NaN : (value - RegistryAttributes.referenceValue(baseline))
                            / RegistryAttributes.unit(baseline) * 100;
                    case TOGGLE -> toggle ? value : Double.NaN;
                };
            } else if (entry.attributes().contains(attribute)) {
                magnitude = BodyScaleOverwrite.is(entry) ? (value / natural - 1) * 100
                        : RegistryAttributes.magnitudeFor(baseline, entry, value);
            }
            if (magnitude >= entry.magnitude().min() && magnitude <= entry.magnitude().max()) {
                lowest = Math.min(lowest, asked(entry, attribute, magnitude, back));
            }
        }
        return lowest;
    }

    private double asked(OverwriteOperationDefinition entry, ResourceLocation attribute, double magnitude, boolean back) {
        double units;
        double change;
        if (entry.handler() == Handler.ATTR_SET) {
            double natural = AttributeWrites.natural(target, attribute);
            change = AttributeWrites.resulting(target, attribute, entry, magnitude) - natural;
            units = switch (entry.attributeInput()) {
                case PERCENT -> OverwriteCost.magnitudeFactor(magnitude, entry.magnitude().reference(),
                        entry.magnitude().exponent());
                case TOGGLE -> 1;
                case VALUE -> Math.abs(change) / (entry.magnitude().reference()
                        * RegistryAttributes.unit(AttributeWrites.baseline(target, attribute)));
            };
        } else {
            change = magnitude;
            units = OverwriteCost.magnitudeFactor(magnitude, entry.magnitude().reference(), entry.magnitude().exponent());
        }
        // The size of another is his own affair: to change it back is no help either.
        boolean helps = (own || !attribute.equals(BodyScaleOverwrite.NATIVE_SCALE))
                && AttributeWrites.helps(entry, attribute, change, own) != back;
        return entry.optionBaseCost(attribute.toString()) * units * cost.livingFactor(kind, maxHealth, helps)
                * (helps ? HELPFUL : 1);
    }
}
