package rotp.addons.twoh.overwrite;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Beneficial;
import rotp.addons.twoh.overwrite.OverwriteStates.ModifierSpec;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;

import javax.annotation.Nullable;
import java.util.List;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** Absolute living values use the same native setters and event flows as ordinary gameplay. */
public final class ValueOverwrites {
    public static final ResourceKey<DamageType> HARM_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, id("harm"));

    private ValueOverwrites() {}

    static double clampHealthMagnitude(LivingEntity target, double magnitude, Limits limits) {
        double min = target.getMaxHealth() * limits.number("min_health_fraction", 0);
        double max = target.getMaxHealth() * limits.number("max_health_fraction", 1);
        return min >= 0 && min <= max && max <= target.getMaxHealth() ? Math.clamp(magnitude, min, max) : Double.NaN;
    }

    public static boolean valid(LivingEntity target, OverwriteOperationDefinition definition, String option,
                                double magnitude) {
        if (!definition.acceptsParameters(magnitude, option, null)) {
            return false;
        }
        return switch (definition.handler()) {
            case SET_HEALTH -> canWriteHealth(target, health(target, magnitude));
            case ATTR_SET -> {
                var instance = attribute(target, definition.resolvedOption(option));
                yield instance != null && Double.isFinite(RegistryAttributes.currentValue(instance))
                        && Double.isFinite(desired(instance, definition, definition.resolvedOption(option), magnitude));
            }
            case SET_FOOD -> target instanceof Player && magnitude == Math.rint(magnitude) && magnitude <= 20;
            case SET_SATURATION -> target instanceof Player && magnitude <= 20;
            case SET_XP -> target instanceof Player player
                    && magnitude == Math.rint(magnitude) && magnitude >= Integer.MIN_VALUE && magnitude <= Integer.MAX_VALUE
                    && (long) player.experienceLevel + (long) magnitude <= Integer.MAX_VALUE;
            case SET_AIR -> magnitude == Math.rint(magnitude);
            case SET_FIRE, SET_FREEZE -> {
                double requested = magnitude * 20;
                yield requested <= Integer.MAX_VALUE
                        && Math.abs(requested - Math.rint(requested)) <= Math.max(1e-9, Math.ulp(requested));
            }
            case SET_ABSORPTION -> true;
            default -> false;
        };
    }

    public static boolean beneficial(LivingEntity target, OverwriteOperationDefinition definition, String option,
                                     double magnitude) {
        String chosen = definition.resolvedOption(option);
        if (definition.beneficial() != Beneficial.BY_SIGN) {
            return definition.isBeneficial(magnitude, chosen);
        }
        return switch (definition.handler()) {
            case SET_HEALTH -> health(target, magnitude) >= target.getHealth();
            case ATTR_SET -> {
                var instance = attribute(target, chosen);
                var absolute = OverwriteDefinitions.current().operation(id("attr_set"));
                int direction = absolute == null || definition.attributeInput() == RegistryAttributes.Input.VALUE
                        ? definition.attributeGoodDirection(chosen)
                        : absolute.attributeGoodDirection(chosen);
                yield instance != null && direction != 0
                        && Math.signum(desired(instance, definition, chosen, magnitude) - RegistryAttributes.currentValue(instance)) == direction;
            }
            case SET_FOOD -> target instanceof Player player && magnitude >= player.getFoodData().getFoodLevel();
            case SET_SATURATION -> target instanceof Player player
                    && (float) magnitude >= player.getFoodData().getSaturationLevel();
            case SET_AIR -> air(target, magnitude) >= target.getAirSupply();
            default -> definition.isBeneficial(magnitude, chosen);
        };
    }

    public static Price price(LivingEntity target, OverwriteOperationDefinition definition, String option,
                              double magnitude, OverwriteCost cost, LivingKind kind, double realmFactor,
                              double multiplier) {
        String chosen = definition.resolvedOption(option);
        double delta = difference(target, definition, chosen, magnitude);
        if (delta == 0) {
            return Price.FREE;
        }
        double factor = cost.livingFactor(kind, target.getMaxHealth(), beneficial(target, definition, chosen, magnitude));
        double base = definition.baseCost();
        double units = Math.abs(delta);
        switch (definition.handler()) {
            case SET_HEALTH -> factor = delta > 0 ? 1 : factor;
            case ATTR_SET -> {
                var instance = attribute(target, chosen);
                units = switch (definition.attributeInput()) {
                    case PERCENT -> OverwriteCost.magnitudeFactor(magnitude, definition.magnitude().reference(),
                            definition.magnitude().exponent());
                    case TOGGLE -> 1;
                    case VALUE -> units / (definition.magnitude().reference()
                            * Math.max(Math.abs(RegistryAttributes.currentValue(instance)), 1));
                };
            }
            case SET_ABSORPTION -> factor = 1;
            case SET_FOOD, SET_SATURATION -> {
                factor = delta > 0 ? 1 : factor;
                if (delta < 0) {
                    base *= 2;
                }
            }
            case SET_AIR -> units = 1;
            case SET_XP -> {
                int from = ((Player) target).experienceLevel;
                int to = (int) (from + delta);
                units = experienceBetween(Math.min(from, to), Math.max(from, to));
                if (delta > 0) {
                    factor = 1;
                }
                else {
                    base *= 0.5;
                }
            }
            case SET_FIRE, SET_FREEZE -> {
                if (magnitude == 0) {
                    base = 10;
                    factor = 1;
                    units = 1;
                }
                else {
                    units = ticks(magnitude) / 20.0;
                }
            }
            default -> throw new IllegalArgumentException("Not a value operation: " + definition.handler());
        }
        return cost.price(base, units, factor, 1, false, realmFactor, multiplier);
    }

    public static boolean apply(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
                                String option, double magnitude) {
        if (!valid(target, definition, option, magnitude)
                || difference(target, definition, definition.resolvedOption(option), magnitude) == 0) {
            return false;
        }
        return switch (definition.handler()) {
            case SET_HEALTH -> writeHealth(author, target, health(target, magnitude));
            case SET_ABSORPTION -> {
                float value = absorption(target, magnitude);
                target.setAbsorptionAmount(value);
                yield target.getAbsorptionAmount() == value;
            }
            case SET_FOOD -> {
                var food = ((Player) target).getFoodData();
                food.setFoodLevel((int) magnitude);
                yield food.getFoodLevel() == (int) magnitude;
            }
            case SET_SATURATION -> {
                var food = ((Player) target).getFoodData();
                food.setSaturation((float) magnitude);
                yield food.getSaturationLevel() == (float) magnitude;
            }
            case SET_AIR -> {
                int value = air(target, magnitude);
                target.setAirSupply(value);
                yield target.getAirSupply() == value;
            }
            case SET_XP -> {
                Player player = (Player) target;
                int level = experienceLevel(player, magnitude);
                player.giveExperienceLevels((int) magnitude);
                yield player.experienceLevel == level;
            }
            case SET_FIRE -> {
                int value = ticks(magnitude);
                target.setRemainingFireTicks(value);
                yield target.getRemainingFireTicks() == value;
            }
            case SET_FREEZE -> {
                int value = ticks(magnitude);
                target.setTicksFrozen(value);
                yield target.getTicksFrozen() == value;
            }
            default -> false;
        };
    }

    public static List<ModifierSpec> modifiers(LivingEntity target, String option, double magnitude) {
        return modifiers(target, null, option, magnitude);
    }

    public static List<ModifierSpec> modifiers(LivingEntity target, @Nullable OverwriteOperationDefinition definition,
            String option, double magnitude) {
        var instance = attribute(target, option);
        if (instance == null) {
            return List.of();
        }
        double desired = definition == null ? attrValue(instance, magnitude) : desired(instance, definition, option, magnitude);
        if (desired == RegistryAttributes.currentValue(instance)) return List.of();
        ResourceLocation attribute = ResourceLocation.parse(option);
        ResourceLocation modifier = modifierId(attribute);
        double base = RegistryAttributes.baseValue(instance);
        for (var other : instance.getModifiers(AttributeModifier.Operation.ADD_VALUE).values()) {
            if (!modifier.equals(other.id())) {
                base += other.amount();
            }
        }
        double factor = 1;
        for (var other : instance.getModifiers(AttributeModifier.Operation.ADD_MULTIPLIED_BASE).values()) {
            factor += other.amount();
        }
        for (var other : instance.getModifiers(AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL).values()) {
            factor *= 1 + other.amount();
        }
        double amount = desired / factor - base;
        if (!Double.isFinite(amount) || !Double.isFinite(factor)) {
            return List.of();
        }

        // Calculate and check the one additive modifier without applying it to the entity.
        var probe = new AttributeInstance(instance.getAttribute(), ignored -> {});
        probe.replaceFrom(instance);
        probe.removeModifier(modifier);
        var operation = AttributeModifier.Operation.ADD_VALUE;
        probe.addOrUpdateTransientModifier(new AttributeModifier(modifier, amount, operation));
        double actual = RegistryAttributes.currentValue(probe);
        if (actual != desired) {
            amount += (desired - actual) / factor;
            if (!Double.isFinite(amount)) {
                return List.of();
            }
            probe.addOrUpdateTransientModifier(new AttributeModifier(modifier, amount, operation));
        }
        return Math.abs(RegistryAttributes.currentValue(probe) - desired) <= Math.max(Math.ulp(desired) * 4, 1.0E-12)
                ? List.of(new ModifierSpec(attribute, "add_value", amount)) : List.of();
    }

    public static ResourceLocation modifierId(ResourceLocation attribute) {
        return id("ow/attr/" + attribute.getNamespace() + "/" + attribute.getPath());
    }

    private static boolean canWriteHealth(LivingEntity target, float desired) {
        float current = target.getHealth();
        if (current + (desired - current) != desired) {
            return false;
        }
        if (desired >= current) {
            return true;
        }
        if (target instanceof Player player && player.getAbilities().invulnerable
                || target instanceof WitherBoss wither && wither.getInvulnerableTicks() > 0) {
            return false;
        }
        if (target instanceof ServerPlayer player
                && (player.isChangingDimension() || !player.serverLevel().getServer().isPvpAllowed())) {
            return false;
        }
        if (target instanceof EnderDragon dragon) {
            var phase = dragon.getPhaseManager().getCurrentPhase();
            return phase.getPhase() != EnderDragonPhase.DYING && current - desired >= 0.01F
                    && (desired != 0 || phase.isSitting());
        }
        return true;
    }

    private static boolean writeHealth(ServerPlayer author, LivingEntity target, float desired) {
        float before = target.getHealth();
        if (desired > before) {
            target.heal(desired - before);
            return target.getHealth() == desired;
        }
        var type = target.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(TwohSoulEnergy.OVERWRITE_DAMAGE);
        var source = new DamageSource(type, author);
        float amount = before - desired;
        float formerAbsorption = target.getAbsorptionAmount();
        target.setAbsorptionAmount(0);
        try {
            boolean hurt = target instanceof EnderDragon dragon
                    ? dragon.hurt(dragon.head, source, amount)
                    : target.hurt(source, amount);
            // For a lethal write the native damage path may save the victim with a totem or undying.
            return hurt && (desired == 0 || target.getHealth() == desired);
        }
        finally {
            if (target.isAlive() && target.getAbsorptionAmount() == 0 && formerAbsorption > 0) {
                target.setAbsorptionAmount(formerAbsorption);
            }
        }
    }

    private static double difference(LivingEntity target, OverwriteOperationDefinition definition, String option,
                                     double magnitude) {
        return switch (definition.handler()) {
            case SET_HEALTH -> (double) health(target, magnitude) - target.getHealth();
            case ATTR_SET -> {
                var instance = attribute(target, option);
                yield instance == null ? 0 : desired(instance, definition, option, magnitude)
                        - RegistryAttributes.currentValue(instance);
            }
            case SET_ABSORPTION -> (double) absorption(target, magnitude) - target.getAbsorptionAmount();
            case SET_FOOD -> target instanceof Player player ? magnitude - player.getFoodData().getFoodLevel() : 0;
            case SET_SATURATION -> target instanceof Player player
                    ? (double) (float) magnitude - player.getFoodData().getSaturationLevel() : 0;
            case SET_AIR -> (double) air(target, magnitude) - target.getAirSupply();
            case SET_XP -> target instanceof Player player ? (double) experienceLevel(player, magnitude)
                    - player.experienceLevel : 0;
            case SET_FIRE -> (double) ticks(magnitude) - target.getRemainingFireTicks();
            case SET_FREEZE -> (double) ticks(magnitude) - target.getTicksFrozen();
            default -> 0;
        };
    }

    private static float health(LivingEntity target, double magnitude) {
        return (float) Math.clamp(magnitude, 0, target.getMaxHealth());
    }

    private static float absorption(LivingEntity target, double magnitude) {
        return (float) Math.clamp(magnitude, 0, target.getMaxAbsorption());
    }

    private static int air(LivingEntity target, double magnitude) {
        return (int) Math.clamp(magnitude, 0, target.getMaxAirSupply());
    }

    private static int ticks(double seconds) {
        return (int) Math.round(seconds * 20);
    }

    @Nullable
    private static AttributeInstance attribute(LivingEntity target, String option) {
        ResourceLocation id = option == null ? null : ResourceLocation.tryParse(option);
        return id == null ? null : BuiltInRegistries.ATTRIBUTE.getHolder(id).map(target::getAttribute).orElse(null);
    }

    private static double attrValue(AttributeInstance instance, double magnitude) {
        return instance.getAttribute().value().sanitizeValue(magnitude);
    }

    private static double desired(AttributeInstance instance, OverwriteOperationDefinition definition, String option,
            double magnitude) {
        return RegistryAttributes.desired(instance, ResourceLocation.parse(option), definition.attributeInput(), magnitude);
    }

    private static int experienceLevel(Player player, double delta) {
        return (int) Math.clamp((long) player.experienceLevel + (long) delta, 0, Integer.MAX_VALUE);
    }

    private static double experienceBetween(int from, int to) {
        return experienceSegment(from, Math.min(to, 15), 7, 2)
                + experienceSegment(Math.max(from, 15), Math.min(to, 30), 37 - 15 * 5, 5)
                + experienceSegment(Math.max(from, 30), to, 112 - 30 * 9, 9);
    }

    // Sum Player#getXpNeededForNextLevel over the levels crossed, without iterating through them.
    private static double experienceSegment(int from, int to, int offset, int slope) {
        return from >= to ? 0 : (to - from) * (offset + slope * ((from + (double) to - 1) / 2));
    }
}
