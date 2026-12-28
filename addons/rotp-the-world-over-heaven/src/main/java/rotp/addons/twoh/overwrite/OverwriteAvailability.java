package rotp.addons.twoh.overwrite;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Category;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Kind;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.Refusal;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Shared checks over the catalogue, synced server settings, and facts about one target row. */
public final class OverwriteAvailability {
    private OverwriteAvailability() {}

    public enum Code {
        OK, WRONG_TARGET, DISABLED, PVP_OFF, PROTECTED, IMMUNE, FORM_FORBIDDEN, TARGET_LOST,
        NO_PERMISSION, LIMIT_REACHED, OUT_OF_REACH, OFFLINE, ALREADY_EXISTS, SPECIAL, NOT_OWNED, TOO_RARE,
        CORPSE_PART_REQUIRED, CORPSE_SPINE_AND_THREE_REQUIRED, CORPSE_ALL_NINE_REQUIRED,
        POSITION_UNSAFE, POSITION_RETURN_LOCKED, POSITION_HISTORY_UNAVAILABLE, POSITION_RETURN_POINT_UNAVAILABLE,
        NOT_EDIBLE, TRACE, ASCENSION_REQUIRED, PART_OF_WHOLE, AREA_EMPTY, FORM_DECIDES, BEING_INSIDE,
        /** What he would get does not fit into his bag. */
        NO_ROOM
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

        /** The same target, on which {@code why} keeps every write off now. */
        public Facts refusing(Code why) {
            return new Facts(target, standUser, boss, hostilePlayerAllowed, why, targetStateLimitReached,
                    authorStateLimitReached, targetStateOperations, authoredStateOperations);
        }
    }

    /** @param formMaxSeconds the longest time that can be chosen for a change of form; one without a time lasts until it is undone */
    public record Rules(
            boolean enabled,
            Set<String> disabledOperations,
            Set<String> disabledOperationsOnPlayers,
            boolean overwriteHostileOnPlayers,
            boolean allowPlayerErase,
            boolean allowBossErase,
            boolean allowBossCommands,
            boolean allowBossAllies,
            boolean allowBossRevive,
            boolean allowBlockOverwrite,
            boolean allowItemOverwrite,
            boolean allowProjectileOverwrite,
            boolean allowFormChange,
            boolean allowEnchantOverwrite,
            int enchantOverwriteMaxLevel,
            int formMaxSeconds
    ) {
        public static final Rules DEFAULT = new Rules(true, Set.of(), Set.of(),
                true, true, true, true, true, true, true, true, true, true, true, 0, 600);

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

    /**
     * For a cell of a chest, a thing or a body.
     *
     * @param holder whose cell it is, as facts of the holder itself
     * @param harms  whether the holder is worse off for it
     */
    public static Code checkCell(OverwriteOperationDefinition definition, Facts holder, Rules rules,
            double magnitude, String option, boolean harms) {
        var cell = new Facts(Target.CELL, false, false, holder.hostilePlayerAllowed(), holder.status());
        return check(definition, cell, rules, magnitude, option, "", !harms, holder.target() == Target.PLAYER);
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
        boolean erasesLiving = target != Target.CELL
                && (handler == Handler.ERASE || handler == Handler.FORM || handler == Handler.INFUSION);

        if ((playerRow && (disabled(rules.disabledOperationsOnPlayers(), definition)
                        || (erasesLiving && !rules.allowPlayerErase())))
                || (facts.boss() && ((erasesLiving && !rules.allowBossErase())
                        || (handler == Handler.WILL_ALLY ? !rules.allowBossAllies()
                                : handler.will() && !rules.allowBossCommands())
                        || (handler == Handler.REVIVE && !rules.allowBossRevive())))
                || (target == Target.PROJECTILE && !rules.allowProjectileOverwrite())
                || ((target == Target.BLOCK || target == Target.EMPTY) && !rules.allowBlockOverwrite())
                || ((target == Target.HELD_ITEM || target == Target.ITEM_ENTITY || target == Target.CELL)
                        && !rules.allowItemOverwrite())) {
            return Code.DISABLED;
        }
        if (playerRow && target != Target.SELF && !(beneficial != null ? beneficial
                : definition.isBeneficial(magnitude, option) && !AttributeWrites.resizes(definition, option))) {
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
        // Who is kept from being written on can still be freed of what was written before.
        if (facts.status() != Code.OK && !(facts.status() == Code.PROTECTED && handler == Handler.RESTORE_TRUTH)) {
            return facts.status();
        }
        if (definition.kind() == Kind.STATE) {
            var keys = handler == Handler.ATTRIBUTE ? attributeKeys(definition.attributes())
                    : Set.of(stateKey(definition.id(), handler, definition.resolvedOption(option)));
            if ((facts.targetStateLimitReached() && Collections.disjoint(facts.targetStateOperations(), keys))
                    || (facts.authorStateLimitReached() && Collections.disjoint(facts.authoredStateOperations(), keys))) {
                return Code.LIMIT_REACHED;
            }
        }
        return Code.OK;
    }

    /** A saved preset can also erase objects. Only the actual living target needs this check. */
    public static boolean needsAscension(OverwriteOperationDefinition definition, Facts facts, boolean ascended) {
        return !ascended && definition.handler() == Handler.ERASE && isLivingTarget(facts.target())
                && facts.status() != Code.TRACE;
    }

    public static boolean tracePull(OverwriteOperationDefinition definition) {
        return definition.handler() == Handler.POSITION && definition.id().getNamespace().equals("rotp_twoh")
                && definition.id().getPath().equals("pos_pull");
    }

    /** Keep provider codes out of the wire enum and its stable ordinals. */
    public static Code refusal(Refusal.Code code) {
        return switch (code) {
            case WRONG_TARGET -> Code.WRONG_TARGET;
            case DISABLED -> Code.DISABLED;
            case PVP_OFF -> Code.PVP_OFF;
            case PROTECTED -> Code.PROTECTED;
            case IMMUNE -> Code.IMMUNE;
            case TARGET_LOST -> Code.TARGET_LOST;
            case NO_PERMISSION, INSUFFICIENT_RESOURCE -> Code.NO_PERMISSION;
            case LIMIT_REACHED -> Code.LIMIT_REACHED;
            case OUT_OF_REACH -> Code.OUT_OF_REACH;
            case OFFLINE -> Code.OFFLINE;
            case ALREADY_EXISTS, CONFLICT -> Code.ALREADY_EXISTS;
            case SPECIAL -> Code.SPECIAL;
            case NOT_OWNED -> Code.NOT_OWNED;
            case TOO_RARE -> Code.TOO_RARE;
            case PART_REQUIRED -> Code.CORPSE_PART_REQUIRED;
            case TIER_REQUIRED -> Code.CORPSE_SPINE_AND_THREE_REQUIRED;
            case COMPLETE_REQUIRED -> Code.CORPSE_ALL_NINE_REQUIRED;
            case POSITION_UNSAFE -> Code.POSITION_UNSAFE;
        };
    }

    /** A synced item tag can narrow a provider's held-item modes to one matching item before any input. */
    public static boolean acceptsHeldItem(ResourceLocation operation, ResourceLocation item, int count) {
        var allowed = TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id(
                "overwrite_single/" + operation.getNamespace() + "/" + operation.getPath()));
        return BuiltInRegistries.ITEM.getTag(allowed).isEmpty() || count == 1
                && BuiltInRegistries.ITEM.getHolder(item).filter(holder -> holder.is(allowed)).isPresent();
    }

    /** Linked subjects need the same permissions even when they are not selectable as the primary target. */
    public static Code externalSubject(OverwriteOperationDefinition definition, Rules rules, Target target,
            boolean player, boolean self, boolean pvp, OperationSchema.Intent intent) {
        if (target == Target.PROJECTILE && !rules.allowProjectileOverwrite()
                || (target == Target.ITEM_ENTITY || target == Target.HELD_ITEM) && !rules.allowItemOverwrite()
                || player && disabled(rules.disabledOperationsOnPlayers(), definition)) {
            return Code.DISABLED;
        }
        if (player && !self && intent == OperationSchema.Intent.HOSTILE) {
            if (!rules.overwriteHostileOnPlayers()) return Code.DISABLED;
            if (!pvp) return Code.PVP_OFF;
        }
        return Code.OK;
    }

    /** Every entry that writes an attribute shares the one record on it. */
    public static ResourceLocation attributeKey(ResourceLocation attribute) {
        return ResourceLocation.fromNamespaceAndPath("rotp_twoh", "attr_set")
                .withSuffix("/" + attribute.getNamespace() + "/" + attribute.getPath());
    }

    /** For a record on several attributes; a write on only some of them leaves it standing. */
    public static ResourceLocation attributesKey(Collection<ResourceLocation> attributes) {
        return attributes.stream().sorted().map(OverwriteAvailability::attributeKey)
                .reduce((first, second) -> first.withSuffix("/" + second.getPath())).orElseThrow();
    }

    /** What a write on all of these attributes replaces: a record on one of them or on all. */
    private static Set<ResourceLocation> attributeKeys(List<ResourceLocation> attributes) {
        return Stream.concat(attributes.stream().map(OverwriteAvailability::attributeKey), Stream.of(attributesKey(attributes)))
                .collect(Collectors.toSet());
    }

    public static ResourceLocation stateKey(ResourceLocation operation, Handler handler, String option) {
        if (handler != Handler.ATTR_SET && handler != Handler.EFFECT && handler != Handler.SEAL_ABILITY
                && handler != Handler.CURIOS_SLOTS && handler != Handler.CORPSE_INTERVENTION && handler != Handler.WILL_FORBID) {
            return operation;
        }
        var chosen = option == null ? null : ResourceLocation.tryParse(option);
        return chosen == null ? operation : handler == Handler.ATTR_SET ? attributeKey(chosen)
                : operation.withSuffix("/" + chosen.getNamespace() + "/" + chosen.getPath());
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
            case CORPSE_INTERVENTION -> target == Target.SELF || target == Target.MOB && !facts.boss();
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
