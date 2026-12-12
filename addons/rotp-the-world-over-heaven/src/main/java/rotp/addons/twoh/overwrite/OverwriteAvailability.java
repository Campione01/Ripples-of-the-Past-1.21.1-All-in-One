package rotp.addons.twoh.overwrite;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Category;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Kind;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;

import java.util.Objects;
import java.util.Set;

/** Shared checks over the catalogue, synced server settings, and facts about one target row. */
public final class OverwriteAvailability {
    private OverwriteAvailability() {}

    public enum Code {
        OK, WRONG_TARGET, DISABLED, PVP_OFF, PROTECTED, IMMUNE, FORM_FORBIDDEN, TARGET_LOST,
        NO_PERMISSION, LIMIT_REACHED, OUT_OF_REACH, OFFLINE, ALREADY_EXISTS, SPECIAL, NOT_OWNED, TOO_RARE,
        CORPSE_PART_REQUIRED, CORPSE_SPINE_AND_THREE_REQUIRED, CORPSE_ALL_NINE_REQUIRED,
        POSITION_UNSAFE, POSITION_RETURN_LOCKED, POSITION_HISTORY_UNAVAILABLE, POSITION_RETURN_POINT_UNAVAILABLE,
        NOT_EDIBLE, TRACE;

        public String translationKey() {
            return "overwrite.rotp_twoh.state." + name();
        }
    }

    public record Facts(
            Target target,
            boolean standUser,
            boolean boss,
            boolean hostilePlayerAllowed,
            Code status,
            boolean targetStateLimitReached,
            boolean authorStateLimitReached,
            Set<ResourceLocation> targetStateOperations,
            Set<ResourceLocation> authoredStateOperations
    ) {
        public Facts {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(status, "status");
            targetStateOperations = Set.copyOf(targetStateOperations);
            authoredStateOperations = Set.copyOf(authoredStateOperations);
        }

        public Facts(Target target, boolean standUser, boolean boss, boolean hostilePlayerAllowed, Code status) {
            this(target, standUser, boss, hostilePlayerAllowed, status, false, false, Set.of(), Set.of());
        }

        public Facts(Target target) {
            this(target, target == Target.STAND_USER, false, true, Code.OK);
        }
    }

    public record Rules(
            boolean enabled,
            Set<String> disabledOperations,
            Set<String> disabledOperationsOnPlayers,
            boolean overwriteHostileOnPlayers,
            boolean allowPlayerErase,
            boolean allowBossErase,
            boolean allowBossWill,
            boolean allowBossRevive,
            boolean allowBlockOverwrite,
            boolean allowItemOverwrite,
            boolean allowProjectileOverwrite,
            boolean allowFormChange,
            boolean allowEnchantOverwrite,
            int enchantOverwriteMaxLevel
    ) {
        public static final Rules DEFAULT = new Rules(true, Set.of(), Set.of(),
                true, true, true, false, true, true, true, true, true, true, 0);

        public Rules {
            disabledOperations = Set.copyOf(disabledOperations);
            disabledOperationsOnPlayers = Set.copyOf(disabledOperationsOnPlayers);
        }
    }

    public static Code check(OverwriteOperationDefinition definition, Facts facts, Rules rules) {
        return check(definition, facts, rules, definition.defaultMagnitude(), definition.defaultOption(), "");
    }

    public static Code check(OverwriteOperationDefinition definition, Facts facts, Rules rules,
            double magnitude, String option) {
        return check(definition, facts, rules, magnitude, option, "");
    }

    public static Code check(OverwriteOperationDefinition definition, Facts facts, Rules rules,
            double magnitude, String option, String shape) {
        return check(definition, facts, rules, magnitude, option, shape, null);
    }

    public static Code check(OverwriteOperationDefinition definition, Facts facts, Rules rules,
            double magnitude, String option, String shape, boolean beneficial) {
        return check(definition, facts, rules, magnitude, option, shape, Boolean.valueOf(beneficial));
    }

    public static Code checkStand(OverwriteOperationDefinition definition, Facts owner, Rules rules,
            double magnitude, String option, String shape) {
        var stand = new Facts(Target.STAND, true, owner.boss(), owner.hostilePlayerAllowed(), owner.status());
        return check(definition, stand, rules, magnitude, option, shape, null, owner.target() == Target.PLAYER);
    }

    private static Code check(OverwriteOperationDefinition definition, Facts facts, Rules rules,
            double magnitude, String option, String shape, Boolean beneficial) {
        return check(definition, facts, rules, magnitude, option, shape, beneficial,
                facts.target() == Target.PLAYER || facts.target() == Target.SELF);
    }

    private static Code check(OverwriteOperationDefinition definition, Facts facts, Rules rules,
            double magnitude, String option, String shape, Boolean beneficial, boolean playerRow) {
        if (!matchesTarget(definition, facts) || !definition.acceptsParameters(magnitude, option, shape)
                || !optionFitsTarget(definition, facts, definition.resolvedOption(option))) {
            return Code.WRONG_TARGET;
        }
        Code enabled = checkEnabled(definition, rules, magnitude);
        if (enabled != Code.OK) {
            return enabled;
        }

        Target target = facts.target();
        Handler handler = definition.handler();
        boolean erasesLiving = handler == Handler.ERASE || handler == Handler.FORM || handler == Handler.INFUSION;

        if ((playerRow && (disabled(rules.disabledOperationsOnPlayers(), definition)
                        || (erasesLiving && !rules.allowPlayerErase())))
                || (facts.boss() && ((erasesLiving && !rules.allowBossErase())
                        || (handler.will() && !rules.allowBossWill())
                        || (handler == Handler.REVIVE && !rules.allowBossRevive())))
                || (target == Target.PROJECTILE && !rules.allowProjectileOverwrite())
                || ((target == Target.BLOCK || target == Target.EMPTY) && !rules.allowBlockOverwrite())
                || ((target == Target.HELD_ITEM || target == Target.ITEM_ENTITY) && !rules.allowItemOverwrite())) {
            return Code.DISABLED;
        }
        if (playerRow && target != Target.SELF && !(beneficial == null ? definition.isBeneficial(magnitude, option) : beneficial)) {
            if (!rules.overwriteHostileOnPlayers()) {
                return Code.DISABLED;
            }
            if (!facts.hostilePlayerAllowed()) {
                return Code.PVP_OFF;
            }
        }
        if (facts.status() == Code.TRACE) {
            return tracePull(definition) ? Code.OK : Code.WRONG_TARGET;
        }
        if (facts.status() != Code.OK) {
            return facts.status();
        }
        if (definition.kind() == Kind.STATE) {
            var key = stateKey(definition.id(), handler, definition.resolvedOption(option));
            if ((facts.targetStateLimitReached() && !facts.targetStateOperations().contains(key))
                    || (facts.authorStateLimitReached() && !facts.authoredStateOperations().contains(key))) {
                return Code.LIMIT_REACHED;
            }
        }
        return Code.OK;
    }

    public static boolean tracePull(OverwriteOperationDefinition definition) {
        return definition.handler() == Handler.POSITION && definition.id().getNamespace().equals("rotp_twoh")
                && definition.id().getPath().equals("pos_pull");
    }

    public static ResourceLocation stateKey(ResourceLocation operation, Handler handler, String option) {
        if (handler == Handler.ATTR_SET) {
            operation = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "attr_set");
        }
        if (handler != Handler.ATTR_SET && handler != Handler.EFFECT && handler != Handler.SEAL_ABILITY
                && handler != Handler.CURIOS_SLOTS && handler != Handler.CORPSE_INTERVENTION) {
            return operation;
        }
        var attribute = option == null ? null : ResourceLocation.tryParse(option);
        return attribute == null ? operation : operation.withSuffix("/" + attribute.getNamespace() + "/" + attribute.getPath());
    }

    /** Gates that also apply to an armed preset without a particular target. */
    public static Code checkEnabled(OverwriteOperationDefinition definition, Rules rules, double magnitude) {
        Handler handler = definition.handler();
        Category category = definition.category();
        if (!rules.enabled() || !definition.enabled() || disabled(rules.disabledOperations(), definition)
                || (category == Category.BLOCK && !rules.allowBlockOverwrite())
                || (category == Category.ITEM && !rules.allowItemOverwrite())
                || (category == Category.FORM && !rules.allowFormChange())
                || (handler == Handler.FORM && !rules.allowFormChange())
                || ((handler == Handler.PROJECTILE || handler == Handler.NEGATE_ATTACKS) && !rules.allowProjectileOverwrite())
                || (handler == Handler.ITEM_ENCHANT && (!rules.allowEnchantOverwrite()
                        || (rules.enchantOverwriteMaxLevel() > 0 && magnitude > rules.enchantOverwriteMaxLevel())))) {
            return Code.DISABLED;
        }
        return Code.OK;
    }

    public static boolean matchesTarget(OverwriteOperationDefinition definition, Facts facts) {
        Target target = facts.target();
        boolean living = isLivingTarget(target);
        return definition.targets().contains(target)
                || (living && definition.targets().contains(Target.LIVING))
                || (living && facts.standUser() && definition.targets().contains(Target.STAND_USER));
    }

    private static boolean isLivingTarget(Target target) {
        return target == Target.LIVING || target == Target.MOB || target == Target.PLAYER || target == Target.STAND_USER;
    }

    private static boolean optionFitsTarget(OverwriteOperationDefinition definition, Facts facts, String option) {
        Target target = facts.target();
        return switch (definition.handler()) {
            case CORPSE_INTERVENTION -> target != Target.PLAYER;
            case WILL_ALLY, WILL_ENRAGE, WILL_STOP -> target == Target.MOB;
            case WILL_PACIFY -> target == Target.MOB || target == Target.PLAYER;
            case WILL_FORBID -> (target == Target.PLAYER || target == Target.SELF
                    || target == Target.MOB)
                    && (!option.equals("stand") || facts.standUser());
            case RECALL_STAND, SEAL_ABILITY -> facts.standUser();
            case SET_FOOD, SET_SATURATION, SET_XP -> target == Target.PLAYER || target == Target.SELF;
            default -> true;
        };
    }

    private static boolean disabled(Set<String> entries, OverwriteOperationDefinition definition) {
        return entries.contains(definition.id().toString()) || entries.contains("#" + definition.group());
    }
}
