package rotp.addons.twoh.overwrite;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import javax.annotation.Nullable;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Kind;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteStates.ModifierSpec;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.limits.CorpseAttributeLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.past.PastTies;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.core.api.control.AttackOriginScope;
import rotp.core.api.control.ControlledEntityCombatLeases;
import rotp.core.api.control.ControlledMobBehaviorLeases;
import rotp.core.api.control.MobBehaviorMode;
import rotp.core.api.control.PlayerOperationDecision;
import rotp.core.api.control.PlayerOperationPolicies;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;
import static rotp.core.api.entity.LivingRevivalKind.LETHAL_DAMAGE_RESCUE;

public final class LivingOverwriteHandlers {
    private static final ResourceLocation OWNER = id("living_overwrites");
    private static final ResourceLocation ALLY = id("will_ally");
    private static final ControlledEntityCombatLeases.Owner COMBAT = ControlledEntityCombatLeases.register(OWNER);
    private static final ControlledMobBehaviorLeases.Owner BEHAVIOR = ControlledMobBehaviorLeases.register(OWNER);
    private static final Map<LivingEntity, Map<UUID, AppliedLease>> LEASES = new WeakHashMap<>();
    private static final Set<String> MOB_FORBIDS = Set.of("attack", "jump", "move");
    private static final Set<String> PLAYER_FORBIDS = Set.of("attack", "break", "place");
    private static final EffectCure OVERWRITTEN = EffectCure.get("rotp_twoh:overwrite_state");
    private static final Set<MobEffectInstance> EFFECTS_BEING_RESTORED =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private LivingOverwriteHandlers() {}

    public static void register(IEventBus gameBus) {
        BodyScaleOverwrite.register();
        OverwriteStates.registerEvents(gameBus);
        gameBus.addListener(ServerStoppedEvent.class, event ->
                LEASES.keySet().removeIf(target -> target.getServer() == event.getServer()));
        // Before the journals, which note what a write is about to change.
        gameBus.addListener(EventPriority.HIGHEST, HostileWrites::beforeWrite);
        gameBus.addListener(LivingOverwriteHandlers::onTick);
        gameBus.addListener(LivingOverwriteHandlers::onLogin);
        gameBus.addListener(LivingOverwriteHandlers::onPlayerRespawn);
        gameBus.addListener(LivingOverwriteHandlers::onPlayerDimensionChange);
        gameBus.addListener(LivingOverwriteHandlers::onAttackEntity);
        gameBus.addListener(LivingOverwriteHandlers::onIncomingDamage);
        gameBus.addListener(LivingOverwriteHandlers::onChangeTarget);
        gameBus.addListener(LivingOverwriteHandlers::onBreak);
        gameBus.addListener(LivingOverwriteHandlers::onPlace);
        gameBus.addListener(LivingOverwriteHandlers::onUseItem);
        gameBus.addListener(LivingOverwriteHandlers::onUseItemStart);
        gameBus.addListener(LivingOverwriteHandlers::onUseOnBlock);
        gameBus.addListener(LivingOverwriteHandlers::onUseOnEntity);
        gameBus.addListener(LivingOverwriteHandlers::onUseOnEntitySpecific);
        gameBus.addListener(LivingOverwriteHandlers::onJump);
        gameBus.addListener(LivingOverwriteHandlers::onRemoveEffect);
        gameBus.addListener(LivingOverwriteHandlers::onHeal);
        gameBus.addListener(EventPriority.LOWEST, LivingOverwriteHandlers::onDeath);
        gameBus.addListener(EventPriority.LOWEST, LivingOverwriteHandlers::keepWrittenAmount);
        gameBus.addListener(EventPriority.LOWEST, LivingOverwriteHandlers::onDamagePre);
        gameBus.addListener(EventPriority.HIGHEST, LivingOverwriteHandlers::onDamagePost);
        MobOrders.register(gameBus);

        CreatureBonds.registerOverrideProvider(ALLY, LivingOverwriteHandlers::allyBond);
        OrderLimits noCost = OrderLimits.of(OrderLimits.UNLIMITED, 0, 0);
        CreatureOrders.registerProfile(CommanderProfile.builder(ALLY)
                .issuer((issuer, creature) -> {
                    Bond bond = allyBond(creature);
                    return bond != null && bond.owner().equals(issuer.getUUID());
                })
                .appliesTo(TheWorldOverHeavenAddon::isTwoh)
                .creaturePage(true)
                .stamina(CommanderProfile.StaminaPayer.FREE)
                .order(CoreOrders.FOLLOW.getId(), noCost)
                .order(CoreOrders.STAY.getId(), noCost)
                .order(CoreOrders.GO_TO.getId(), noCost)
                .order(CoreOrders.ATTACK.getId(), noCost)
                .order(CoreOrders.GUARD.getId(), noCost)
                .order(CoreOrders.CLEAR.getId(), noCost)
                .build());
        CreaturePanels.registerCommandingStand(TheWorldOverHeavenAddon.STAND_ID);
        CreaturePanels.registerOpener(ALLY, creature -> allyBond(creature) != null, true);
        StandSummonCommandBlockers.register(OWNER, (user, power, summoning) -> summoning
                && (forbids(user, "stand") || StandNegation.recallLocked(user)));
        AbilityRefusals.register(OWNER, StandNegation::refusal);
        AbilityRefusals.register(TheWorldOverHeavenAddon.id("whole_stand_seal"),
                StandNegation::wholeSealRefusal, true);
        PlayerOperationPolicies.register(OWNER, query -> {
            String action = switch (query.operation()) {
                case MENU_OPEN_STANDARD, MENU_OPEN_AS_NON_PLAYER, MENU_OPEN_EXTERNAL -> "containers";
                case CRAFT_RESULT_RECOMPUTE, CRAFT_RESULT_TAKE -> "craft";
            };
            return forbids(query.player(), action) ? PlayerOperationDecision.deny() : PlayerOperationDecision.pass();
        });
    }

    public static boolean inNegateTargetRange(ServerPlayer author, LivingEntity target) {
        return target.distanceToSqr(author) <= 32 * 32
                || (CorpsePower.partIds(author).contains(CorpsePower.LEFT_EYE) && OverwriteMarks.hasMark(author, target));
    }

    public static boolean valid(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
                                String option, double magnitude, @Nullable UUID restoreId) {
        Limits limits = TwohCorpseLimits.limitsFor(author, definition);
        return validNormalized(author, target, definition, definition.resolvedOption(option),
                normalizedMagnitude(author, target, definition, option, magnitude, limits), restoreId, limits);
    }

    /**
     * Why this write is refused although the catalogue, the thresholds and the target's facts allow it; OK for one that
     * is not. {@code realm}: the session of his Heaven that ends the write with it, null for one that stays;
     * {@code chosenSeconds}: how long he wants it to last, 0 for as long as he may.
     */
    public static OverwriteAvailability.Code refusal(ServerPlayer author, LivingEntity target,
            OverwriteOperationDefinition definition, String option, double magnitude, @Nullable UUID restoreId,
            @Nullable UUID realm, int chosenSeconds) {
        String chosen = definition.resolvedOption(option);
        if (!changes(author, target, definition, chosen, magnitude, realm, chosenSeconds)) {
            return OverwriteAvailability.Code.ALREADY_EXISTS;
        }
        if (valid(author, target, definition, option, magnitude, restoreId)) {
            return OverwriteAvailability.Code.OK;
        }
        Handler handler = definition.handler();
        if (keepsOff(author, target, handler)) {
            return OverwriteAvailability.Code.PROTECTED;
        }
        if (!hasRoom(author, target, definition, chosen, magnitude)) {
            return OverwriteAvailability.Code.LIMIT_REACHED;
        }
        if (handler == Handler.INFUSION) {
            // it takes what the erase of such a being takes
            var erase = TwohCorpseLimits.check(author, id("erase"), new TwohCorpseLimits.Params(0,
                    target instanceof ServerPlayer ? "player" : BossLikeEntities.is(target) ? "boss" : "", 1));
            if (erase.requirement() != null) {
                return OverwriteAvailability.Code.valueOf(erase.requirement().rejection().name());
            }
        }
        Limits whole = TwohCorpseLimits.forParts(definition.id(), CorpsePower.allPartIds());
        if (validNormalized(author, target, definition, chosen,
                normalizedMagnitude(author, target, definition, option, magnitude, whole), restoreId, whole)) {
            return OverwriteAvailability.Code.CORPSE_PART_REQUIRED;
        }
        boolean full = switch (handler) {
            case EFFECT -> effect(chosen) != null;
            case WILL_ALLY -> target instanceof Mob;
            case SEAL_ABILITY -> sealableAbilities(target).stream().anyMatch(move -> move.toString().equals(chosen));
            default -> false;
        };
        return full ? OverwriteAvailability.Code.LIMIT_REACHED : switch (handler) {
            case SET_HEALTH -> OverwriteAvailability.Code.PROTECTED;
            case SET_FIRE, SET_FREEZE -> ValueOverwrites.immune(target, definition, magnitude)
                    ? OverwriteAvailability.Code.IMMUNE : OverwriteAvailability.Code.WRONG_TARGET;
            // nothing of his is on it
            case RESTORE_TRUTH -> OverwriteAvailability.Code.ALREADY_EXISTS;
            default -> OverwriteAvailability.Code.WRONG_TARGET;
        };
    }

    /** Whether the parts of the Corpse that the target has keep this write off it. */
    private static boolean keepsOff(ServerPlayer author, LivingEntity target, Handler handler) {
        return handler.will() && CorpseMiracles.protectsWill(target)
                || handler != Handler.RESTORE_TRUTH && HostileWrites.hasWholeCorpse(author, target);
    }

    /** Whether the write would leave the target other than it is. */
    private static boolean changes(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
            String chosen, double magnitude, @Nullable UUID realm, int chosenSeconds) {
        Handler handler = definition.handler();
        boolean alight = target.isOnFire() || target.getTicksFrozen() > 0;
        return switch (handler) {
            case HEAL -> target.getHealth() < target.getMaxHealth()
                    || definition.fullRestore() && (alight || afflicted(target, false) || spent(target));
            case CLEANSE -> alight || afflicted(target, false);
            case PURGE -> afflicted(target, true);
            case RECALL_STAND -> StandNegation.hasSummonedStand(target);
            case NEGATE_SELF -> afflicted(target, false) || StandNegation.othersPossible(author, target);
            case NEGATE_FIELD -> StandNegation.clearsEffects(author, TwohCorpseLimits.limitsFor(author, definition).clamp(magnitude))
                    || StandNegation.othersPossible(author, target);
            case NEGATE_TARGET -> StandNegation.othersPossible(author, target);
            // a being without the attribute is refused for that
            case ATTRIBUTE, ATTR_SET -> AttributeWrites.attributes(definition, chosen).stream()
                    .anyMatch(attribute -> RegistryAttributes.instance(target, attribute) == null)
                    || AttributeWrites.changes(target, definition, chosen, magnitude, realm != null);
            default -> {
                if (handler.value()) {
                    yield ValueOverwrites.changes(target, definition, chosen, magnitude);
                }
                // a time of his own choosing ends what would stand until it is restored
                var own = definition.kind() != Kind.STATE || chosenSeconds > 0 ? null
                        : OverwriteStates.standing(author, target, definition, chosen, magnitude, realm);
                // an undying written before he had the heart gives back less
                yield own == null || handler == Handler.UNDYING && own.effectValue()
                        != TwohCorpseLimits.limitsFor(author, definition).number("recovery_fraction", 0.5);
            }
        };
    }

    /** Whether the target and the author can keep the record of this write; an undo leaves none. */
    private static boolean hasRoom(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
            String chosen, double magnitude) {
        if (definition.kind() != Kind.STATE || AttributeWrites.undoes(target, definition, chosen, magnitude)) {
            return true;
        }
        return AttributeWrites.handles(definition.handler())
                ? OverwriteStates.canWriteAttributes(author, target, definition.id(), AttributeWrites.attributes(definition, chosen))
                : OverwriteStates.canWrite(author, target, definition.id(), definition.handler(), chosen);
    }

    private static boolean afflicted(LivingEntity target, boolean beneficial) {
        var written = effects(OverwriteStates.records(target));
        return target.getActiveEffects().stream().map(MobEffectInstance::getEffect).anyMatch(effect ->
                !written.containsKey(effect) && effect.value().getCategory()
                        == (beneficial ? MobEffectCategory.BENEFICIAL : MobEffectCategory.HARMFUL));
    }

    private static boolean spent(LivingEntity target) {
        StandPower power = StandPower.get(target);
        return target.getAirSupply() < target.getMaxAirSupply()
                || target instanceof Player player && (player.getFoodData().getFoodLevel() < 20
                        || player.getFoodData().getSaturationLevel() < 20)
                || power != null && power.hasPower() && power.getStamina() < power.getMaxStamina();
    }

    public static double normalizedMagnitude(ServerPlayer author, LivingEntity target,
            OverwriteOperationDefinition definition, String option, double magnitude) {
        return normalizedMagnitude(author, target, definition, option, magnitude,
                TwohCorpseLimits.limitsFor(author, definition));
    }

    private static double normalizedMagnitude(ServerPlayer author, LivingEntity target,
            OverwriteOperationDefinition definition, String option, double magnitude, Limits limits) {
        if (!definition.acceptsParameters(magnitude, option, null)) {
            return Double.NaN;
        }
        double clamped = limits.clamp(magnitude);
        return switch (definition.handler()) {
            case SET_HEALTH -> ValueOverwrites.clampHealthMagnitude(target, clamped, limits);
            case ATTRIBUTE, ATTR_SET -> CorpseAttributeLimits.clamp(author, target, definition, option, magnitude);
            default -> clamped;
        };
    }

    private static boolean validNormalized(ServerPlayer author, LivingEntity target,
            OverwriteOperationDefinition definition, String selected, double magnitude, @Nullable UUID restoreId,
            Limits limits) {
        Handler handler = definition.handler();
        if (!TwohConfig.enabled() || !author.isAlive() || !target.isAlive() || author.level() != target.level()
                || target instanceof StandEntity || !definition.enabled()
                || (definition.wave() != 1 && handler != Handler.ERASE && handler != Handler.SEAL_ABILITY
                        && handler != Handler.POSITION && handler != Handler.INDIVIDUAL_TIME)
                || keepsOff(author, target, handler)
                || !definition.acceptsParameters(magnitude, selected, null)
                || !acceptsTarget(author, target, definition)) {
            return false;
        }
        boolean erasurePolicy = handler == Handler.ERASE || handler == Handler.FORM || handler == Handler.INFUSION;
        if (target instanceof ServerPlayer player) {
            Set<String> disabled = TwohConfig.disabledOperationsOnPlayers();
            if (disabled.contains(definition.id().toString()) || disabled.contains("#" + definition.group())
                    || erasurePolicy && !TwohConfig.allowPlayerErase()) {
                return false;
            }
            if (!HostileWrites.allowed(author, player) && !beneficial(author, target, definition, selected, magnitude)) {
                return false;
            }
        }
        boolean boss = BossLikeEntities.is(target);
        if (boss && (handler.will() && !(handler == Handler.WILL_ALLY ? TwohConfig.allowBossAllies()
                        : TwohConfig.allowBossCommands()) || erasurePolicy && !TwohConfig.allowBossErase())
                || !MobOrders.canObey(target, handler, selected) || formDecides(target, definition, selected)) {
            return false;
        }
        if (!hasRoom(author, target, definition, selected, magnitude)) {
            return false;
        }
        return switch (handler) {
            case ERASE -> DisplacedPlayers.canErase(author, target);
            case INFUSION -> TwohCorpseLimits.check(author, definition,
                    new TwohCorpseLimits.Params(magnitude, selected, 1)).status() == TwohCorpseLimits.Status.ALLOW
                    && ((!boss && !(target instanceof ServerPlayer)) || TwohCorpseLimits.check(author, id("erase"),
                            new TwohCorpseLimits.Params(0, boss ? "boss" : "player", 1)).status()
                            != TwohCorpseLimits.Status.DENY);
            case EFFECT -> canAddEffect(target, selected, limits);
            case ATTRIBUTE -> definition.attributes().stream().allMatch(attributeId -> {
                Holder<Attribute> attribute = attribute(attributeId);
                return attribute != null && target.getAttribute(attribute) != null;
            });
            case CURIOS_SLOTS -> rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.canWrite(
                    author, target, selected, (int) magnitude);
            case INDIVIDUAL_TIME -> IndividualTimeOverwrite.check(author, target, magnitude)
                    == OverwriteAvailability.Code.OK;
            case GROWTH -> rotp.addons.twoh.overwrite.growth.GrowthOverwrite.canApply(target, selected);
            case WILL_ALLY -> canMakeAlly(author, target, definition.id(), limits);
            case WILL_PACIFY -> target instanceof Mob || target instanceof ServerPlayer && target != author;
            case WILL_ENRAGE -> target instanceof Mob && !(target instanceof AmbientCreature);
            case WILL_FORBID -> canForbid(target, selected, limits);
            case WILL_STOP -> target instanceof Mob mob && MobAiPause.canPause(mob);
            case POSITION -> OverwritePosition.plan(author, definition, List.of(target),
                    PositionInput.Default.INSTANCE).status() == OverwritePosition.Status.OK;
            case RECALL_STAND -> StandNegation.hasSummonedStand(target);
            case SEAL_ABILITY -> StandNegation.canSeal(target, selected, limits);
            case NEGATE_TARGET -> OverwriteMarks.canContact(author, target) && inNegateTargetRange(author, target);
            case RESTORE_TRUTH -> {
                var record = restoreId == null ? null : OverwriteStates.visibleFind(target, restoreId);
                yield record != null && record.author().equals(author.getUUID());
            }
            case HEAL -> !definition.fullRestore() || limits.number("touched_targets", 1) != 0
                    || target == author || ReviveService.ownsFollower(author, target);
            case UNDYING -> target == author || limits.number("touched_targets", 1) != 0;
            case HARM, CLEANSE, PURGE, NEGATE_SELF, NEGATE_FIELD -> true;
            default -> handler.value() && ValueOverwrites.valid(target, definition, selected, magnitude);
        };
    }

    /** Whether his form sets what this would write, and would write over it on his next tick. */
    public static boolean formDecides(LivingEntity target, OverwriteOperationDefinition definition, String option) {
        return switch (definition.handler()) {
            case ATTR_SET -> ConversionMorphs.decides(target, ResourceLocation.parse(definition.resolvedOption(option)), true);
            case ATTRIBUTE -> !BodyScaleOverwrite.is(definition) && definition.attributes().stream().anyMatch(attribute ->
                    ConversionMorphs.decides(target, attribute, definition.attributeOperation().equals("add_value")));
            default -> false;
        };
    }

    private static boolean canAddEffect(LivingEntity target, String selected, Limits limits) {
        Holder<MobEffect> effect = effect(selected);
        if (effect == null) {
            return false;
        }
        var current = effects(OverwriteStates.records(target));
        return current.containsKey(effect) || current.size() < limits.number("max_effects", 6);
    }

    private static boolean canMakeAlly(ServerPlayer author, LivingEntity target, ResourceLocation operation,
                                       Limits limits) {
        if (!(target instanceof Mob mob)) {
            return false;
        }
        if (limits.number("humanoid_and_stand_targets", 1) == 0 && isPersonOrHasStand(target)) {
            return false;
        }
        return OverwriteStates.records(target).stream().anyMatch(record -> record.operation().equals(operation)
                    && record.author().equals(author.getUUID()))
                || PastTies.given(author, mob) < limits.number("max_allies", 32);
    }

    /** Whether it is no common animal or monster: one like a person, one that a player built, or one with a Stand. */
    public static boolean isPersonOrHasStand(LivingEntity target) {
        return (ReviveSnapshot.kindBitsOf(target) & (ReviveSnapshot.HUMANOID | ReviveSnapshot.STAND_USER)) != 0
                || !(target instanceof Animal || target instanceof WaterAnimal || target instanceof AmbientCreature
                        || target instanceof Enemy);
    }

    private static boolean canForbid(LivingEntity target, String option, Limits limits) {
        if (!(target instanceof Mob || target instanceof ServerPlayer)
                || option.equals("stand") && !StandSlots.holdsAnyStand(target)) {
            return false;
        }
        return option.equals("stand") || limits.number("all_actions", 1) != 0
                || (target instanceof ServerPlayer ? PLAYER_FORBIDS : MOB_FORBIDS).contains(option);
    }

    public static List<LivingEntity> areaTargets(ServerPlayer author, OverwriteOperationDefinition definition) {
        if (definition.handler() != Handler.WILL_ENRAGE && definition.handler() != Handler.WILL_STOP) {
            return List.of();
        }
        double radius = TwohCorpseLimits.limitsFor(author, definition).number("radius", 0);
        if (radius <= 0) {
            return List.of();
        }
        return author.serverLevel().getEntitiesOfClass(LivingEntity.class, author.getBoundingBox().inflate(radius),
                        target -> target.distanceToSqr(author) <= radius * radius
                                && valid(author, target, definition, "", definition.defaultMagnitude(), null))
                .stream().sorted(Comparator.comparingDouble(author::distanceToSqr)).toList();
    }

    public static List<ResourceLocation> sealableAbilities(LivingEntity target) {
        return StandNegation.sealableAbilities(target);
    }

    private static boolean acceptsTarget(ServerPlayer author, LivingEntity target,
                                         OverwriteOperationDefinition definition) {
        for (Target kind : definition.targets()) {
            boolean matches = switch (kind) {
                case SELF, AREA -> target == author;
                case LIVING -> true;
                case MOB -> target instanceof Mob;
                case PLAYER -> target instanceof ServerPlayer;
                case STAND_USER -> StandSlots.holdsAnyStand(target);
                default -> false;
            };
            if (matches) {
                return true;
            }
        }
        return false;
    }

    public static boolean apply(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
                                 String option, double magnitude, @Nullable UUID restoreId, long soulsPaid) {
        return apply(author, target, definition, option, magnitude, restoreId, soulsPaid,
                TwohCorpseLimits.limitsFor(author, definition));
    }

    static boolean apply(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
                         String option, double magnitude, @Nullable UUID restoreId, long soulsPaid, Limits limits) {
        return apply(author, target, definition, option, magnitude, restoreId, soulsPaid, limits, null, 0);
    }

    /** {@code chosenSeconds}: how long a timed state is to last, 0 for as long as he may. */
    public static boolean applyRealmPriced(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
            String option, double magnitude, @Nullable UUID restoreId, long soulsPaid, @Nullable UUID realm, int chosenSeconds) {
        return apply(author, target, definition, option, magnitude, restoreId, soulsPaid,
                TwohCorpseLimits.limitsFor(author, definition), realm, chosenSeconds);
    }

    /** The server ticks this state would last on the target, by his parts, his choice and its resistance; 0 until restored. */
    public static long durationTicks(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
            String option, double magnitude, int chosenSeconds) {
        return durationTicks(author, target, definition, definition.resolvedOption(option), magnitude, chosenSeconds,
                TwohCorpseLimits.limitsFor(author, definition));
    }

    private static long durationTicks(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
            String chosen, double magnitude, int chosenSeconds, Limits limits) {
        long most = Math.round(20 * switch (definition.handler()) {
            case WILL_PACIFY -> target instanceof ServerPlayer ? limits.number("player_duration_seconds", 0) : 0;
            case WILL_FORBID -> chosen.equals("stand") ? limits.number("stand_duration_seconds", 0)
                    : target instanceof ServerPlayer ? limits.number("player_duration_seconds", 0) : 0;
            case SEAL_ABILITY -> limits.number("duration_seconds", 0);
            default -> 0;
        });
        long ticks = definition.timed() ? chosenTicks(most, chosenSeconds) : most;
        return !beneficial(author, target, definition, chosen, magnitude) && CorpseMiracles.resists(author, target)
                ? CorpseMiracles.resistedDuration(ticks) : ticks;
    }

    /** {@code mostTicks} is the longest his parts allow, 0 until restored; {@code chosenSeconds} 0 asks for just that. */
    public static long chosenTicks(long mostTicks, int chosenSeconds) {
        long chosen = 20L * chosenSeconds;
        return chosen == 0 ? mostTicks : mostTicks == 0 ? chosen : Math.min(mostTicks, chosen);
    }

    /** Whether what this does costs the target its life, for which no Heaven asks less. */
    public static boolean takesLife(LivingEntity target, OverwriteOperationDefinition definition, String option,
            double magnitude) {
        return switch (definition.handler()) {
            case SET_HEALTH -> ValueOverwrites.takesHealth(target, magnitude);
            case EFFECT -> definition.isDeadly(option);
            default -> false;
        };
    }

    public static OverwriteOperationDefinition.RealmPrice realmPrice(LivingEntity target,
            OverwriteOperationDefinition definition, String option, double magnitude) {
        return takesLife(target, definition, option, magnitude)
                ? OverwriteOperationDefinition.RealmPrice.NONE : definition.realmPrice();
    }

    private static boolean apply(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
            String option, double magnitude, @Nullable UUID restoreId, long soulsPaid, Limits limits, @Nullable UUID realm,
            int chosenSeconds) {
        String chosen = definition.resolvedOption(option);
        magnitude = normalizedMagnitude(author, target, definition, chosen, magnitude, limits);
        if (!validNormalized(author, target, definition, chosen, magnitude, restoreId, limits)) {
            return false;
        }
        Handler handler = definition.handler();
        if (handler == Handler.POSITION) {
            var position = OverwritePosition.plan(author, definition, List.of(target), PositionInput.Default.INSTANCE);
            return position.plan() != null && OverwritePosition.apply(position.plan(), soulsPaid, realm).changed();
        }
        if (handler == Handler.INDIVIDUAL_TIME) {
            return IndividualTimeOverwrite.write(author, target, magnitude, soulsPaid, realm);
        }
        boolean hostile = !beneficial(author, target, definition, chosen, magnitude);
        if (definition.kind() == Kind.STATE) {
            double effectValue = switch (handler) {
                case UNDYING -> limits.number("recovery_fraction", 0.5);
                case INFUSION -> limits.number("dissolve_seconds", LivingInfusion.DEFAULT_SECONDS);
                default -> 0;
            };
            boolean attribute = AttributeWrites.handles(handler);
            if (attribute && !AttributeWrites.changes(target, definition, chosen, magnitude, realm != null)) return false;
            if (attribute && AttributeWrites.undoes(target, definition, chosen, magnitude)) {
                return OverwriteStates.endAttributes(target, AttributeWrites.attributes(definition, chosen));
            }
            List<ModifierSpec> writtenModifiers = attribute
                    ? AttributeWrites.modifiers(target, definition, chosen, magnitude) : List.of();
            boolean resisted = hostile && CorpseMiracles.resists(author, target);
            boolean written = OverwriteStates.write(author, target, definition.id(), handler, chosen, magnitude, soulsPaid,
                    attribute ? AttributeWrites.harms(target, definition, chosen, magnitude, author == target) : hostile,
                    writtenModifiers,
                    durationTicks(author, target, definition, chosen, magnitude, chosenSeconds, limits), effectValue, realm);
            if (written && resisted) CorpseMiracles.showResistance(author, target);
            return written;
        }
        if (handler == Handler.SET_FIRE || handler == Handler.SET_FREEZE) {
            boolean fire = handler == Handler.SET_FIRE;
            int before = fire ? target.getRemainingFireTicks() : target.getTicksFrozen();
            boolean resisted = hostile && CorpseMiracles.resists(author, target);
            if (!ValueOverwrites.apply(author, target, definition, chosen, resisted ? magnitude / 2 : magnitude)) return false;
            CorpseMiracles.recordTimer(author, target, definition.id(), before,
                    fire ? target.getRemainingFireTicks() : target.getTicksFrozen());
            if (resisted) CorpseMiracles.showResistance(author, target);
            return true;
        }
        return switch (handler) {
            case GROWTH -> {
                // Tadpoles do not report LivingEntity.isBaby(), but have the immature frog stage.
                int before = chosen.equals("adult") ? 1 : 0;
                var result = rotp.addons.twoh.overwrite.growth.GrowthOverwrite.apply(author, target, chosen);
                if (result == null) yield false;
                rotp.addons.twoh.net.AttributeEditorPayloads.publish(result,
                        rotp.addons.twoh.net.AttributeEditorPayloads.ChangeKind.GROWTH, chosen, before,
                        chosen.equals("baby") ? 1 : 0);
                yield true;
            }
            case HARM -> damage(target, new ValueOverwrites.WrittenHit(target, ValueOverwrites.HARM_DAMAGE, author, author),
                    harmCap(target, magnitude));
            case ERASE -> DisplacedPlayers.erase(author, target, soulsPaid);
            case HEAL -> heal(target, magnitude, chosen.equals("full"), definition.fullRestore());
            case CLEANSE -> cleanse(target, false, effectRemovalLimit(limits)) | extinguishAndThaw(target);
            case PURGE -> cleanse(target, true, effectRemovalLimit(limits));
            case RECALL_STAND -> StandNegation.recall(target, limits);
            case NEGATE_SELF -> StandNegation.endAround(author, 1.5, id("negate_self")) | cleanse(author, false, Integer.MAX_VALUE);
            case NEGATE_FIELD -> StandNegation.endAround(author, magnitude, id("negate_field"));
            case NEGATE_TARGET -> StandNegation.endOn(author, target, definition.id());
            case RESTORE_TRUTH -> OverwriteStates.restore(author, target, restoreId);
            default -> handler.value() && ValueOverwrites.apply(author, target, definition, chosen, magnitude);
        };
    }

    /** Whether the write helps the target as it is now. What the author undoes of his own harms nobody. */
    public static boolean beneficial(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
            String option, double magnitude) {
        if (AttributeWrites.undoesOwn(author, target, definition, option, magnitude)) return true;
        if (definition.handler() == Handler.INDIVIDUAL_TIME) return magnitude >= IndividualTimeOverwrite.currentRate(target);
        return definition.handler().value() || definition.handler() == Handler.ATTRIBUTE
                ? ValueOverwrites.beneficial(target, definition, option, magnitude, author == target)
                : definition.isBeneficial(magnitude, option);
    }

    public static boolean bondRevived(ServerPlayer author, Mob target) {
        if (BossLikeEntities.is(target) && !TwohConfig.allowBossAllies()
                || !MobOrders.canObey(target, Handler.WILL_ALLY, "")) {
            return false;
        }
        return OverwriteStates.write(author, target, ALLY, Handler.WILL_ALLY, "", 0, 0, false, List.of());
    }

    /** The points this harm can take of the target at most. */
    public static float harmCap(LivingEntity target, double magnitude) {
        return target instanceof ServerPlayer player
                ? (float) Math.min(magnitude, player.getMaxHealth() * TwohConfig.playerHarmCapFraction())
                : (float) magnitude;
    }

    /** Health and golden hearts together, in health points. */
    public static float hearts(LivingEntity target) {
        return target.getHealth() + target.getAbsorptionAmount();
    }

    /**
     * How much of a harm that changed something has really come, from 0 to 1. One that was deadly is whole, also when a
     * totem, undying or the like then kept the target alive.
     *
     * @param before the target's {@link #hearts} before the harm
     */
    public static double harmWritten(LivingEntity target, float before, double magnitude) {
        double asked = Math.min(before, harmCap(target, magnitude));
        double taken = before - hearts(target);
        return ValueOverwrites.wasDeadly(target.getLastDamageSource()) || taken > asked - ValueOverwrites.HEALTH_TOLERANCE ? 1
                : Math.clamp(taken / asked, 0, 1);
    }

    /** Whether the hit took something: hearts, or a life that something then saved. */
    static boolean damage(LivingEntity target, DamageSource source, float amount) {
        if (amount <= 0.0F) {
            return false;
        }
        float before = hearts(target);
        if (target instanceof EnderDragon dragon) dragon.hurt(dragon.head, source, amount);
        else target.hurt(source, amount);
        return ValueOverwrites.wasDeadly(source) || hearts(target) < before;
    }

    private static boolean heal(LivingEntity target, double magnitude, boolean full, boolean restore) {
        float before = target.getHealth();
        target.heal(full ? target.getMaxHealth() : (float) magnitude);
        boolean changed = target.getHealth() > before;
        if (restore) {
            changed |= cleanse(target, false, Integer.MAX_VALUE) | extinguishAndThaw(target)
                    | target.getAirSupply() < target.getMaxAirSupply();
            target.setAirSupply(target.getMaxAirSupply());
            if (target instanceof Player player) {
                var food = player.getFoodData();
                changed |= food.getFoodLevel() < 20 || food.getSaturationLevel() < 20;
                food.setFoodLevel(20);
                food.setSaturation(20);
            }
            StandPower power = StandPower.get(target);
            if (power != null && power.hasPower() && power.getStamina() < power.getMaxStamina()) {
                power.setStamina(power.getMaxStamina());
                changed = true;
            }
        }
        return changed;
    }

    private static boolean extinguishAndThaw(LivingEntity target) {
        boolean changed = target.isOnFire() || target.getTicksFrozen() > 0;
        target.clearFire();
        target.setTicksFrozen(0);
        return changed;
    }

    private static int effectRemovalLimit(Limits limits) {
        return limits.enabled("all_effects") ? Integer.MAX_VALUE
                : (int) limits.number("max_effects", Integer.MAX_VALUE);
    }

    private static boolean cleanse(LivingEntity target, boolean beneficial, int limit) {
        int removed = 0;
        Map<Holder<MobEffect>, StateRecord> written = effects(OverwriteStates.records(target));
        for (MobEffectInstance instance : List.copyOf(target.getActiveEffects())) {
            if (removed >= limit) {
                break;
            }
            Holder<MobEffect> effect = instance.getEffect();
            boolean positive = effect.value().getCategory() == MobEffectCategory.BENEFICIAL;
            boolean negative = effect.value().getCategory() == MobEffectCategory.HARMFUL;
            if ((beneficial ? positive : negative) && !written.containsKey(effect) && target.removeEffect(effect)) {
                removed++;
            }
        }
        return removed > 0;
    }

    static boolean enforcing() {
        return TwohConfig.enabled() || TwohConfig.disabledKeepsEnforcing();
    }

    public static void refreshEnforcement(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof LivingEntity target) || OverwriteStates.records(target).isEmpty()) {
                    continue;
                }
                OverwriteStates.expireTimedStates(target);
                if (!enforcing()) {
                    releaseLeases(target);
                }
                CreatureBonds.invalidate(target);
                for (StateRecord record : OverwriteStates.records(target)) {
                    if (record.handler() == Handler.WILL_FORBID) {
                        if (enforcing()) {
                            installForbid(target, record);
                        }
                        else {
                            removeForbid(target, record);
                        }
                    }
                    else if (record.handler().will() && enforcing()) {
                        attach(target, record);
                    }
                }
                reapplyEffects(target);
            }
        }
    }

    /** Whether a write of this kind, other than one on an attribute, can stand on this creature at all, whoever wrote it. */
    static boolean standsOn(LivingEntity body, StateRecord record) {
        return switch (record.handler()) {
            case WILL_ALLY, WILL_PACIFY, WILL_ENRAGE -> body instanceof Mob && MobOrders.canObey(body, record.handler(), record.option());
            case WILL_STOP -> body instanceof Mob mob && MobAiPause.canPause(mob);
            case WILL_FORBID -> MobOrders.canObey(body, record.handler(), record.option())
                    && (!record.option().equals("stand") || StandSlots.holdsAnyStand(body));
            case SEAL_ABILITY -> StandSlots.holdsAnyStand(body);
            case CURIOS_SLOTS -> rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.supports(body, record.option());
            // It is about what one body carries.
            case CORPSE_INTERVENTION -> false;
            default -> true;
        };
    }

    static void attach(LivingEntity target, StateRecord record) {
        if (record.handler() == Handler.CURIOS_SLOTS) {
            rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.attach(target, record.option(), (int) record.magnitude());
        }
        else if (BodyScaleOverwrite.is(record)) {
            BodyScaleOverwrite.attach(target, record);
        }
        else if (AttributeWrites.handles(record.handler())) {
            ResourceLocation modifierId = modifierId(record);
            for (ModifierSpec spec : record.modifiers()) {
                Holder<Attribute> attribute = attribute(spec.attribute());
                if (attribute != null && target.getAttribute(attribute) != null) {
                    target.getAttribute(attribute).addOrUpdateTransientModifier(new AttributeModifier(
                            modifierId, spec.amount(), AttributeModifier.Operation.valueOf(
                                    spec.operation().toUpperCase(java.util.Locale.ROOT))));
                }
            }
        }
        else if (enforcing()) {
            switch (record.handler()) {
                case WILL_ALLY -> {
                    CreatureBonds.invalidate(target);
                    if (target instanceof Mob mob && mob.getTarget() != null
                            && mob.getTarget().getUUID().equals(record.author())) {
                        mob.setTarget(null);
                    }
                }
                case WILL_PACIFY, WILL_ENRAGE -> renewLease(target, record);
                case WILL_STOP -> {
                    if (target instanceof Mob mob) {
                        MobAiPause.pause(mob, 2);
                    }
                }
                case WILL_FORBID -> installForbid(target, record);
                default -> {}
            }
        }
    }

    static void detach(LivingEntity target, StateRecord record) {
        if (record.handler() == Handler.CURIOS_SLOTS) {
            if (OverwriteStates.records(target).stream().noneMatch(next -> next.handler() == Handler.CURIOS_SLOTS
                    && next.option().equals(record.option()))) {
                rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.detach(target, record.option());
            }
            return;
        }
        if (BodyScaleOverwrite.is(record)) {
            BodyScaleOverwrite.detach(target);
            return;
        }
        switch (record.handler()) {
            case ATTRIBUTE, ATTR_SET -> {
                ResourceLocation modifierId = modifierId(record);
                for (ModifierSpec spec : record.modifiers()) {
                    Holder<Attribute> attribute = attribute(spec.attribute());
                    if (attribute != null && target.getAttribute(attribute) != null) {
                        target.getAttribute(attribute).removeModifier(modifierId);
                    }
                }
            }
            case WILL_ALLY -> CreatureBonds.invalidate(target);
            case WILL_PACIFY, WILL_ENRAGE -> releaseLease(target, record.id());
            case WILL_FORBID -> removeForbid(target, record);
            // The core timer is shared with other writers. Our two-tick pulse lapses without clearing theirs.
            default -> {}
        }
    }

    /** Takes the hold of every write off this body, whether its record is still there or not. Those that are attach again. */
    static void letGo(LivingEntity target) {
        RegistryAttributes.removeWritten(target);
        BodyScaleOverwrite.detach(target);
        releaseLeases(target);
        CreatureBonds.invalidate(target);
    }

    static void clampHealth(LivingEntity target) {
        if (target.isAlive() && target.getHealth() > target.getMaxHealth()) {
            target.setHealth(Math.max(1.0F, target.getMaxHealth()));
        }
    }

    /** Whether the write takes our records off its attributes and leaves none; it needs no room in any list. */
    public static boolean undoes(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude) {
        return AttributeWrites.undoes(target, definition, option, magnitude);
    }

    private static ResourceLocation modifierId(StateRecord record) {
        if (record.handler() == Handler.ATTR_SET && !record.modifiers().isEmpty()) {
            return ValueOverwrites.modifierId(record.modifiers().getFirst().attribute());
        }
        var id = CorpseAttributeLimits.relativeModifierId(record.operation());
        return record.handler() == Handler.WILL_FORBID ? id.withSuffix("/" + record.option()) : id;
    }

    @Nullable
    private static Holder<Attribute> attribute(ResourceLocation id) {
        return BuiltInRegistries.ATTRIBUTE.getHolder(id).orElse(null);
    }

    @Nullable
    private static Holder<MobEffect> effect(String option) {
        ResourceLocation id = ResourceLocation.tryParse(option);
        return id == null ? null : BuiltInRegistries.MOB_EFFECT.getHolder(id).orElse(null);
    }

    static boolean prepareLease(LivingEntity target, StateRecord record, ServerPlayer author) {
        return record.handler() != Handler.WILL_PACIFY && record.handler() != Handler.WILL_ENRAGE
                || acquireLease(target, record, author);
    }

    private static void renewLease(LivingEntity target, StateRecord record) {
        if (target.level() instanceof ServerLevel level && OverwriteStates.active(target, record)) {
            ServerPlayer author = level.getServer().getPlayerList().getPlayer(record.author());
            if (target instanceof Mob || author != null) {
                acquireLease(target, record, author);
            }
        }
    }

    private static boolean acquireLease(LivingEntity target, StateRecord record, @Nullable ServerPlayer author) {
        Map<UUID, AppliedLease> applied = LEASES.get(target);
        AppliedLease current = applied == null ? null : applied.get(record.id());
        if (current != null && current.active().getAsBoolean()) {
            return true;
        }
        AppliedLease acquired;
        if (target instanceof Mob mob) {
            MobBehaviorMode mode = record.handler() == Handler.WILL_PACIFY
                    ? MobBehaviorMode.PEACEFUL : MobBehaviorMode.AGGRESSIVE_NEAREST_8;
            var result = BEHAVIOR.acquire(mob, mode, record.id());
            if (!result.succeeded() || result.lease() == null) {
                return false;
            }
            var lease = result.lease();
            acquired = new AppliedLease(lease::isActive, () -> BEHAVIOR.release(lease));
        }
        else {
            if (author == null) {
                return false;
            }
            var result = COMBAT.acquireNoAttack(target, author, author, record.id(),
                    AttackOriginScope.SELF_AND_SUMMONED_STAND);
            if (!result.succeeded() || result.lease() == null) {
                return false;
            }
            var lease = result.lease();
            acquired = new AppliedLease(lease::isActive, () -> COMBAT.release(lease));
        }
        LEASES.computeIfAbsent(target, ignored -> new HashMap<>()).put(record.id(), acquired);
        return true;
    }

    static void releaseLease(LivingEntity target, UUID id) {
        Map<UUID, AppliedLease> applied = LEASES.get(target);
        if (applied != null) {
            AppliedLease lease = applied.remove(id);
            if (lease != null) {
                lease.release().run();
            }
            if (applied.isEmpty()) {
                LEASES.remove(target);
            }
        }
    }

    static void releaseLeases(LivingEntity target) {
        Map<UUID, AppliedLease> applied = LEASES.remove(target);
        if (applied != null) {
            applied.values().forEach(lease -> lease.release().run());
        }
    }

    private record AppliedLease(BooleanSupplier active, Runnable release) {}

    @Nullable
    private static Bond allyBond(Mob creature) {
        if (!enforcing()) {
            return null;
        }
        StateRecord record = null;
        for (StateRecord state : OverwriteStates.records(creature)) {
            if (state.handler() == Handler.WILL_ALLY) {
                record = state;
            }
        }
        return record == null ? null : new Bond(record.author(), ALLY, Bond.OPEN);
    }

    /** Checks the living-row restrictions that prevent this exact zeroing ability from executing. */
    public static boolean blocksZeroing(LivingEntity user, String abilityName) {
        if (forbids(user, "stand")) {
            return true;
        }
        return enforcing() && OverwriteStates.records(user).stream().anyMatch(record ->
                OverwriteStates.active(user, record) && (record.handler() == Handler.SEAL_ABILITY && record.option().equals(abilityName)
                        || record.operation().equals(TheWorldOverHeavenAddon.id("seal_all"))));
    }

    static boolean forbids(@Nullable LivingEntity subject, String option) {
        return forbids(subject, option, option.equals("stand"));
    }

    /** @param byStand whether it is something of their Stand's: the whole Corpse frees that, while a ban on the body stays */
    private static boolean forbids(@Nullable LivingEntity subject, String option, boolean byStand) {
        return subject != null && subject.level() instanceof ServerLevel && enforcing()
                && OverwriteStates.records(subject).stream().anyMatch(record ->
                        OverwriteStates.active(subject, record)
                                && record.handler() == Handler.WILL_FORBID && record.option().equals(option)
                                && !(byStand && HostileWrites.liftsSeal(record.author(), subject)));
    }

    private static void installForbid(LivingEntity target, StateRecord record) {
        for (var attribute : forbiddenAttributes(target, record.option())) zeroAttribute(target, attribute, modifierId(record));
        switch (record.option()) {
            case "attack" -> {
                if (target instanceof Mob mob) {
                    mob.setTarget(null);
                }
            }
            case "use_item" -> target.stopUsingItem();
            case "stand" -> {
                if (!HostileWrites.liftsSeal(record.author(), target)) {
                    StandSlots.unsummonAll(target);
                }
            }
            default -> {}
        }
    }

    /** A player's own client moves him by these, and by the swimming speed in water. A mob is held in its tick and stays afloat. */
    private static List<Holder<Attribute>> forbiddenAttributes(LivingEntity target, String option) {
        return switch (option) {
            case "move" -> target instanceof Player
                    ? List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH, NeoForgeMod.SWIM_SPEED)
                    : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH);
            case "jump" -> List.of(Attributes.JUMP_STRENGTH);
            default -> List.of();
        };
    }

    /** Gliding and flying ask for none of them. */
    private static void ground(ServerPlayer player) {
        if (player.isFallFlying()) player.stopFallFlying();
        if (player.getAbilities().flying && !player.isSpectator()) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }

    private static void zeroAttribute(LivingEntity target, Holder<Attribute> attribute, ResourceLocation id) {
        var instance = target.getAttribute(attribute);
        if (instance != null) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, -1,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void removeForbid(LivingEntity target, StateRecord record) {
        for (var attribute : forbiddenAttributes(target, record.option())) {
            var instance = target.getAttribute(attribute);
            if (instance != null) {
                instance.removeModifier(modifierId(record));
            }
        }
    }

    public static List<MobEffectInstance> permanentSnapshotEffects(LivingEntity target) {
        var current = OverwriteStates.records(target);
        if (current.stream().noneMatch(record -> record.realm() != null)) {
            return List.copyOf(target.getActiveEffects());
        }
        var active = effects(current);
        var projected = effects(current.stream()
                .map(record -> record.realm() == null ? record : record.realm().previous())
                .filter(record -> record != null && OverwriteStates.active(target, record))
                .toList());
        List<MobEffectInstance> result = new ArrayList<>();
        for (var instance : target.getActiveEffects()) {
            var type = instance.getEffect();
            var record = active.get(type);
            if (!isWritten(instance) || record == null || record.realm() == null) {
                result.add(instance);
            } else {
                var permanent = projected.get(type);
                if (permanent != null) result.add(writtenEffect(type, (int) permanent.magnitude() - 1));
            }
        }
        return List.copyOf(result);
    }

    private static Map<Holder<MobEffect>, StateRecord> effects(List<StateRecord> records) {
        Map<Holder<MobEffect>, StateRecord> selected = new LinkedHashMap<>();
        for (StateRecord record : records) {
            if (record.handler() == Handler.EFFECT) {
                Holder<MobEffect> key = effect(record.option());
                if (key != null) {
                    selected.merge(key, record, (left, right) -> left.magnitude() > right.magnitude() ? left : right);
                }
            }
        }
        return selected;
    }

    static boolean changeEffects(LivingEntity target, List<StateRecord> before, List<StateRecord> after,
                                 @Nullable LivingEntity author) {
        Map<Holder<MobEffect>, StateRecord> previous = effects(before);
        Map<Holder<MobEffect>, StateRecord> desired = effects(after);
        Set<Holder<MobEffect>> changed = new LinkedHashSet<>(previous.keySet());
        changed.addAll(desired.keySet());
        List<EffectChange> applied = new ArrayList<>();
        for (Holder<MobEffect> effect : changed) {
            StateRecord old = previous.get(effect);
            StateRecord next = desired.get(effect);
            if (java.util.Objects.equals(old, next)) {
                continue;
            }
            MobEffectInstance current = target.getEffect(effect);
            // A disabled writer does not add new instances when an administrator clears a dormant record.
            boolean succeeds = next != null && enforcing()
                    ? applyEffect(target, effect, next, author)
                    : current == null || !isWritten(current) || removeWrittenEffect(target, current);
            if (!succeeds) {
                for (EffectChange change : applied.reversed()) {
                    MobEffectInstance replacement = target.getEffect(change.effect());
                    if (change.original() != null) {
                        target.forceAddEffect(change.original(), null);
                    }
                    else if (replacement != null) {
                        removeWrittenEffect(target, replacement);
                    }
                }
                return false;
            }
            applied.add(new EffectChange(effect, current));
        }
        return true;
    }

    private record EffectChange(Holder<MobEffect> effect, @Nullable MobEffectInstance original) {}

    private static boolean isWritten(MobEffectInstance effect) {
        return effect.getCures().contains(OVERWRITTEN);
    }

    private static boolean removeWrittenEffect(LivingEntity target, MobEffectInstance current) {
        EFFECTS_BEING_RESTORED.add(current);
        try {
            return target.removeEffect(current.getEffect());
        }
        finally {
            EFFECTS_BEING_RESTORED.remove(current);
        }
    }

    private static boolean applyEffect(LivingEntity target, Holder<MobEffect> effect, StateRecord record,
                                       @Nullable LivingEntity author) {
        int amplifier = (int) record.magnitude() - 1;
        MobEffectInstance current = target.getEffect(effect);
        if (current != null && isWritten(current) && current.isInfiniteDuration() && current.showIcon()
                && current.getAmplifier() == amplifier) {
            return true;
        }
        MobEffectInstance written = writtenEffect(effect, amplifier);
        target.forceAddEffect(written, author);
        return target.getEffect(effect) == written;
    }

    private static MobEffectInstance writtenEffect(Holder<MobEffect> effect, int amplifier) {
        var written = new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, amplifier, false, true, true);
        written.getCures().add(OVERWRITTEN);
        return written;
    }

    static void reapplyEffects(LivingEntity target) {
        if (enforcing()) {
            effects(OverwriteStates.records(target)).forEach((effect, record) -> applyEffect(target, effect, record, null));
        }
    }

    private static void onTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LivingEntity) && !OverwriteStates.records(event.getEntity()).isEmpty()) {
            OverwriteStates.followPutBack(event.getEntity());
        }
        if (!(event.getEntity() instanceof LivingEntity target) || !(target.level() instanceof ServerLevel)
                || !target.isAlive()) {
            return;
        }
        OverwriteStates.followPutBack(target);
        // Key commands and auto-summoning abilities already refuse. Keep direct slot summons from leaving a Stand out.
        boolean written = !OverwriteStates.records(target).isEmpty();
        if (StandNegation.recallLocked(target) || written && forbids(target, "stand")) {
            StandSlots.unsummonAll(target);
        }
        if (target instanceof Mob mob) MobOrders.tick(mob);
        if (!written) {
            return;
        }
        if (target.tickCount % 20 == 0) {
            OverwriteStates.expireRealmStates(target);
            OverwriteStates.uniteAttributes(target);
        }
        OverwriteStates.expireTimedStates(target);
        if (target instanceof ServerPlayer player) {
            OverwriteStates.autoEndPlayerStates(player);
        }
        if (!enforcing()) {
            return;
        }
        if (target instanceof ServerPlayer player && forbids(player, "move")) {
            ground(player);
        }
        for (StateRecord record : OverwriteStates.records(target)) {
            switch (record.handler()) {
                case WILL_PACIFY, WILL_ENRAGE -> renewLease(target, record);
                case WILL_STOP -> {
                    if (target instanceof Mob mob) {
                        MobAiPause.pause(mob, 2);
                    }
                }
                case INFUSION -> LivingInfusion.tick(target, record);
                // It is seen again once a later change of what the being is has been undone.
                case FORM -> Looks.sync(target, List.of(record));
                default -> {}
            }
        }
        reapplyEffects(target);
    }

    private static void onHeal(LivingHealEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level() instanceof ServerLevel && enforcing()
                && OverwriteStates.records(target).stream().anyMatch(record -> record.handler() == Handler.INFUSION)) {
            event.setCanceled(true);
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level() instanceof ServerLevel) {
            for (StateRecord record : OverwriteStates.records(target)) {
                if (record.handler() == Handler.INFUSION) {
                    OverwriteStates.restore(target, record.id());
                }
            }
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        reacquirePlayerLeases(event.getEntity());
    }

    private static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        reacquirePlayerLeases(event.getEntity());
    }

    private static void onPlayerDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        reacquirePlayerLeases(event.getEntity());
    }

    private static void reacquirePlayerLeases(Player entity) {
        if (!(entity instanceof ServerPlayer player) || !enforcing()) {
            return;
        }
        for (StateRecord record : OverwriteStates.records(player)) {
            if (record.handler() == Handler.WILL_PACIFY) {
                renewLease(player, record);
            }
        }
        for (OverwriteStates.AuthoredRecord row : OverwriteStates.authored(player)) {
            LivingEntity subject = OverwriteStates.loadedTarget(player.serverLevel().getServer(), row);
            if (subject instanceof ServerPlayer) {
                StateRecord record = OverwriteStates.find(subject, row.id());
                if (record != null && record.handler() == Handler.WILL_PACIFY) {
                    renewLease(subject, record);
                }
            }
        }
    }

    private static void onAttackEntity(AttackEntityEvent event) {
        if (forbids(event.getEntity(), "attack")) {
            event.setCanceled(true);
        }
    }

    private static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level() instanceof ServerLevel && enforcing()
                && forbids(CreatureBonds.attackOrigin(event.getSource()), "attack",
                        StandDamageContext.attackerOf(event.getSource()) != null)) {
            event.setCanceled(true);
        }
    }

    private static void onChangeTarget(LivingChangeTargetEvent event) {
        if (forbids(event.getEntity(), "attack")) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (forbids(event.getPlayer(), "break")) {
            event.setCanceled(true);
        }
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof LivingEntity placer && forbids(placer, "place")) {
            event.setCanceled(true);
        }
    }

    private static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (forbids(event.getEntity(), "use_item")) {
            event.setCanceled(true);
        }
    }

    private static void onUseItemStart(LivingEntityUseItemEvent.Start event) {
        if (forbids(event.getEntity(), "use_item")) {
            event.setCanceled(true);
        }
    }

    private static void onUseOnBlock(PlayerInteractEvent.RightClickBlock event) {
        if (forbids(event.getEntity(), "use_item")) {
            event.setUseItem(TriState.FALSE);
        }
    }

    private static void onUseOnEntity(PlayerInteractEvent.EntityInteract event) {
        if (!event.getItemStack().isEmpty() && forbids(event.getEntity(), "use_item")) {
            event.setCanceled(true);
        }
    }

    private static void onUseOnEntitySpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!event.getItemStack().isEmpty() && forbids(event.getEntity(), "use_item")) {
            event.setCanceled(true);
        }
    }

    private static void onJump(LivingEvent.LivingJumpEvent event) {
        LivingEntity target = event.getEntity();
        if (forbids(target, "jump") || forbids(target, "move")) {
            Vec3 movement = target.getDeltaMovement();
            target.setDeltaMovement(movement.x, Math.min(0, movement.y), movement.z);
            target.hurtMarked = true;
        }
    }

    private static void onRemoveEffect(MobEffectEvent.Remove event) {
        MobEffectInstance instance = event.getEffectInstance();
        LivingEntity target = event.getEntity();
        if (instance != null && isWritten(instance) && !EFFECTS_BEING_RESTORED.contains(instance)
                && target.level() instanceof ServerLevel && enforcing()
                && effects(OverwriteStates.records(target)).containsKey(event.getEffect())) {
            event.setCanceled(true);
        }
    }

    /** The amount was written and paid for as it is; the target's size and the powers around it do not scale it. */
    private static void keepWrittenAmount(LivingIncomingDamageEvent event) {
        if (event.getSource().is(TwohSoulEnergy.OVERWRITE_DAMAGE) || event.getSource().is(ValueOverwrites.HARM_DAMAGE)) {
            event.setAmount(event.getOriginalAmount());
        }
    }

    private static void onDamagePre(LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        DamageSource source = event.getSource();
        if (source.is(TwohSoulEnergy.OVERWRITE_DAMAGE) || source.is(ValueOverwrites.HARM_DAMAGE)) {
            // Nothing adds to what was written, but a power or an enchantment that took something off was spent for it.
            event.setNewDamage(Math.min(event.getNewDamage(), event.getOriginalDamage()));
        }
        if (!(target.level() instanceof ServerLevel) || !enforcing()
                || source.is(DamageTypes.GENERIC_KILL) || source.is(DamageTypes.FELL_OUT_OF_WORLD)
                || event.getNewDamage() < target.getHealth() + target.getAbsorptionAmount()) {
            return;
        }
        if (LivingRevivalBlockers.isBlocked(target, LETHAL_DAMAGE_RESCUE)) {
            return;
        }
        for (StateRecord record : OverwriteStates.records(target)) {
            if (record.handler() == Handler.UNDYING && OverwriteStates.restore(target, record.id())) {
                event.setNewDamage(0);
                ValueOverwrites.deadly(source);
                double recovery = record.effectValue() > 0 ? record.effectValue() : 0.5;
                target.setHealth((float) (target.getMaxHealth() * recovery));
                return;
            }
        }
    }

    private static void onDamagePost(LivingDamageEvent.Post event) {
        if (event.getEntity().isDeadOrDying()) ValueOverwrites.deadly(event.getSource());
    }

}
