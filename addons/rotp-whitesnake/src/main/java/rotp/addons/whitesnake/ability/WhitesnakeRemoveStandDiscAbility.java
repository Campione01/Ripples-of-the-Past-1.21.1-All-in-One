package rotp.addons.whitesnake.ability;

import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUserSize;
import rotp.core.client.ClientProxy;
import rotp.core.client.input.ClientsideAim;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTarget.TargetType;
import rotp.core.subsystems.target.ActionTargetAim;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.AimingEntity;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.util.functions.ItemUtil;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.disc.DiscPayload;
import rotp.addons.whitesnake.standdisc.AnubisHold;
import rotp.addons.whitesnake.standdisc.CheapTrickDisc;
import rotp.addons.whitesnake.standdisc.StandDiscService;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.level.Level;

public final class WhitesnakeRemoveStandDiscAbility
        extends StandEntityAbility {
    public static final int HOLD_TO_FIRE_TICKS = 30;
    public static final int COOLDOWN_TICKS = 30;
    public static final float EXTRACTION_STAMINA_COST = 300.0F;
    public static final double TARGET_RANGE = 20.0D;
    public static final String MEMORY_REMOVAL_ABILITY =
            "removing_the_memory_disk";

    public WhitesnakeRemoveStandDiscAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, RemoveStandDiscAction::new);
        partsRequired(StandPart.ARMS);
        // 1.16 holdToFire(30) with no standRecoveryTicks: the task ended
        // with its perform
        setDefaultPhaseLength(
                ActionPhase.WINDUP, HOLD_TO_FIRE_TICKS);
        // 1.16 registered no cooldown for either disc removal (its technical part was 0): a success set both
        // 30-tick timers directly with setCooldownTimer, so neither Resolve nor Creative shortened them.
        // 1.16 cancelHeldOnGettingAttacked: a hit during the hold stops it.
        setCancelHeldOnGettingAttacked();
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    @Override
    protected float getWindupHoldToFireIndicatorLength() {
        return HOLD_TO_FIRE_TICKS;
    }

    // The hold charges in the windup, and a full charge stays held there
    // until the key is let go, as 1.16 held it before it fired.
    @Override
    public boolean isActionHeld(EntityActionInstance action) {
        return action.getPhase() == ActionPhase.WINDUP
                || super.isActionHeld(action);
    }

    // 1.16's client sent no press of a held action while the power held
    // another (ActionsOverlayGui.onActionClick): the press waits in the
    // input buffer until the held guard or barrage is let go.
    @Override
    public boolean isHoldAction() {
        return true;
    }

    // 1.16 stopHeldAction(false): the stopped hold never fires, even when
    // it is fully charged (a key release would fire it).
    @Override
    public void stopHeldActionOnGettingAttacked(
            EntityActionInstance action) {
        action.forceStop();
        action.syncPhaseChanges();
    }

    @Override
    public boolean noAdheringToUserOffset(
            StandPower standPower, StandEntity standEntity) {
        return true;
    }

    @Override
    public boolean noAdheringToUserOffsetClientFallback(
            StandEntity standEntity) {
        return true;
    }

    // 1.16 getTargetRequirement ENTITY: an entity target was always kept (standKeepsTarget only
    // decided for the other kinds); the core keeps only living ones the Stand may attack
    @Override
    protected boolean keepsTaskTargetType(
            StandEntity standEntity, ActionTarget target) {
        return target.getType() == TargetType.ENTITY;
    }

    @Override
    public boolean canTargetEntityForAiming(
            StandEntity standEntity, Entity target) {
        return canUseAsTarget(target, standEntity.getUser());
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive()) {
            return check;
        }
        return checkTargetAndDisc(context.getUser());
    }

    // 1.16 tickHeldAction and stopHeldAction(true) re-ran checkRequirements
    // with the current target, so losing it stops the hold; the disc the
    // press asks for is rechecked with it.
    @Override
    protected ConditionCheck checkHeldSpecificConditions(
            EntityActionInstance action, Power<?> context) {
        ConditionCheck base =
                super.checkHeldSpecificConditions(action, context);
        if (!base.isPositive()) {
            return base;
        }
        return checkTargetAndDisc(context.getUser());
    }

    // The aimed target and, for an insertion, the held disc; 1.16 had no
    // stamina condition here.
    private ConditionCheck checkTargetAndDisc(LivingEntity user) {
        if (user == null) {
            return ConditionCheck.NEGATIVE;
        }
        ActionTarget aimed = findCurrentTarget(user, user.level());
        LivingEntity target = normalizeTarget(aimed, user);
        if (target == null) {
            return ConditionCheck.createNegative(
                    "whitesnake_disc_target");
        }
        // 1.16 ENTITY requirement: checkRangeAndTarget answered a target
        // past the Stand's reach with its message
        if (!isInStandRange(user, aimed)) {
            return ConditionCheck.createNegative("target_too_far");
        }
        if (takesCheapTrick(user, target)) {
            return ConditionCheck.POSITIVE;
        }
        if (occupiedDiscTarget(user, target)) {
            return ConditionCheck.createNegative("whitesnake_stand_already_present");
        }
        if (!isInsertion(user, target) && !mayExtract(user, target, aimed.getEntity())) {
            return ConditionCheck.createNegative("whitesnake_protected_disc");
        }

        // 1.16 asked for no disc: a Stand-less target with none in hand
        // charged, moved nothing and set both timers (the perform says so)
        return ConditionCheck.POSITIVE;
    }

    private static boolean mayExtract(LivingEntity user, LivingEntity target, Entity aimed) {
        if (target instanceof Mob && target instanceof OwnableEntity pet && pet.getOwnerUUID() != null) {
            if ("touhou_little_maid:maid".equals(EntityType.getKey(target.getType()).toString())) {
                return user.getUUID().equals(pet.getOwnerUUID());
            }
            if (user.getUUID().equals(pet.getOwnerUUID())) {
                return false;
            }
        }
        // the owner, R775: nobody takes the Stand of whoever has the whole Saint's Corpse
        return !SaintCorpseHolders.isStandUserWithAll(target)
                && WhitesnakeRemoveMemoryDiscAbility.standMayTarget(user, aimed)
                && (target == aimed || WhitesnakeRemoveMemoryDiscAbility.standMayTarget(user, target));
    }

    @Override
    public Component getName(Power<?> context) {
        return isInsertionContext(context)
                ? Component.translatable(
                        "rotp_whitesnake.ability."
                                + "whitesnake_insert_stand_disc")
                : super.getName(context);
    }

    @Override
    public String getSpriteName(Power<?> context) {
        return isInsertionContext(context)
                ? "whitesnake_insert_stand_disc"
                : super.getSpriteName(context);
    }

    private boolean isInsertionContext(Power<?> context) {
        LivingEntity user = context != null ? context.getUser() : null;
        if (user == null) {
            return false;
        }
        LivingEntity target = normalizeTarget(
                findCurrentTarget(user, user.level()), user);
        return target != null && isInsertion(user, target);
    }

    private static boolean occupiedDiscTarget(LivingEntity user, LivingEntity target) {
        StandPower power = StandPower.get(target);
        return "touhou_little_maid:maid".equals(EntityType.getKey(target.getType()).toString())
                && power != null && power.hasPower() && DiscPayload.captureStandDisc(user).isPresent();
    }

    private static boolean isInsertion(LivingEntity user, LivingEntity target) {
        StandPower targetPower = StandPower.get(target);
        return (targetPower == null || !targetPower.hasPower())
                && !CheapTrickDisc.isBody(target)
                && DiscPayload.captureStandDisc(user).isPresent();
    }

    // The owner, R778: Cheap Trick comes off its host before the Stand of their own. Ridding somebody of it is help, so
    // whose friend, creature or maid they are is not asked.
    private static boolean takesCheapTrick(LivingEntity user, LivingEntity target) {
        return CheapTrickDisc.isAt(target) && !isInsertion(user, target);
    }

    @Override
    public void initActionFromConfig(
            EntityActionInstance action,
            Level level,
            LivingEntity powerUser,
            LivingEntity performer) {
        super.initActionFromConfig(action, level, powerUser, performer);
        if (action instanceof RemoveStandDiscAction removeAction) {
            ActionTarget target = findCurrentTarget(powerUser, level);
            if (!isInStandRange(powerUser, target)) {
                target = ActionTarget.EMPTY;
            }
            removeAction.setTarget(target);
            if (!target.isEmpty(level)) {
                action.standRotationTarget = target.copy();
                action.aimAs = AimingEntity.STAND;
            }
        }
    }

    private ActionTarget findCurrentTarget(
            LivingEntity user, Level level) {
        if (user == null) {
            return ActionTarget.EMPTY;
        }
        LivingEntity aiming = aimingEntity(user);
        // The aims only go from the user's client to the server, so that
        // client reads the aim it sends
        ActionTargetAim aim = level.isClientSide()
                        && user == ClientProxy.getClientPlayer()
                ? aiming == user
                        ? ClientsideAim.playerAim
                        : ClientsideAim.standAim
                : LivingComponentAction.getAim(aiming);
        ActionTarget target =
                aim != null ? aim.getTarget() : ActionTarget.EMPTY;
        target = target != null
                ? target.resolveEntityId(level)
                : ActionTarget.EMPTY;
        // 1.16 overrideVanillaMouseTarget: a pressed torch or grass gave way
        // to what the Stand's collision ray met, and a pressed block had no
        // other target
        boolean pressedBlock = target.getType() == TargetType.BLOCK;
        target = overridePressedTarget(user, target);
        if (isValidTarget(user, target, level)) {
            return target;
        }
        if (pressedBlock) {
            return ActionTarget.EMPTY;
        }

        target = HitResultUtil.clip(
                aiming.getEyePosition(),
                aiming.getLookAngle(),
                targetRange(user),
                targetRange(user),
                level,
                entity -> canUseAsTarget(entity, user),
                aiming,
                0);
        return isValidTarget(user, target, level)
                ? target
                : ActionTarget.EMPTY;
    }

    /** Whose eyes and aim count: the Stand's while its user steers it from afar, else the user's own. */
    private static LivingEntity aimingEntity(LivingEntity user) {
        return ActionTargetRange.standPerformer(user) instanceof StandEntity stand
                        && stand.isManuallyControlled()
                ? stand
                : user;
    }

    private static boolean canUseAsTarget(
            Entity entity, LivingEntity user) {
        return entity instanceof LivingEntity living
                && living.isAlive()
                && normalizeTarget(living, user) != null;
    }

    private static boolean isValidTarget(
            LivingEntity user, ActionTarget target, Level level) {
        if (target.getType() != TargetType.ENTITY
                || target.isEmpty(level)
                || !(target.getEntity() instanceof LivingEntity living)
                || normalizeTarget(living, user) == null) {
            return false;
        }
        return living.getBoundingBox().distanceToSqr(
                aimingEntity(user).getEyePosition()) <= Mth.square(targetRange(user));
    }

    private static double targetRange(LivingEntity user) {
        return TARGET_RANGE * StandUserSize.stand(user).rangeScale();
    }

    // 1.16 Action.checkRangeAndTarget: 8 blocks from the performer (the
    // Stand once it is out) to the entity targeted, 4 without a line of sight
    private static boolean isInStandRange(
            LivingEntity user, ActionTarget target) {
        return user != null
                && target.getType() == TargetType.ENTITY
                && target.getEntity() != null
                && ActionTargetRange.isEntityWithinRange(
                        ActionTargetRange.standPerformer(user),
                        target.getEntity(),
                        ActionTargetRange.DEFAULT_ENTITY_RANGE_SQ
                                * Mth.square(StandUserSize.stand(user).reachScale()));
    }

    private static LivingEntity normalizeTarget(
            ActionTarget target, LivingEntity user) {
        return target.getEntity() instanceof LivingEntity living
                ? normalizeTarget(living, user)
                : null;
    }

    private static LivingEntity normalizeTarget(
            LivingEntity target, LivingEntity user) {
        LivingEntity normalized = StandUtil.getStandUser(target);
        return normalized != null
                && normalized.isAlive()
                && normalized != user
                ? normalized
                : null;
    }

    public static final class RemoveStandDiscAction
            extends EntityActionInstance {
        private ActionTarget target = ActionTarget.EMPTY;

        public RemoveStandDiscAction(EntityActionType ability) {
            super(ability);
        }

        private void setTarget(ActionTarget target) {
            this.target = target != null
                    ? target.copy()
                    : ActionTarget.EMPTY;
        }

        private ActionTarget getTarget(Level level) {
            target = target.resolveEntityId(level);
            return target;
        }

        // 1.16 noAdheringToUserOffset gave the task no offset at all (its
        // builder's standOffsetFromUser(0.667, 0.2, 0.0) never applied), so a
        // retraction during it heads for the default offset
        @Override
        public void onActionSet(EntityActionInstance previousAction) {
            if (getPerformer() instanceof StandEntity stand) {
                WhitesnakeRemoveMemoryDiscAbility.standBeforeTarget(
                        stand, getPowerUser(), getTarget(level()));
            }
            LivingEntity user = getPowerUser();
            if (!level().isClientSide() && user != null) {
                sayShoutOf(
                        ability, user, WhitesnakeAddon.PUCCI_REMOVE_DISK);
            }
        }

        @Override
        public void actionTick() {
            if (getPhase() == ActionPhase.WINDUP) {
                keepStandAimedAtTarget(getTarget(level()));
            }
        }

        // 1.16 holdType() + holdToFire(30, false): a full charge waits for
        // the key to be let go and fires then; letting go earlier cancels.
        @Override
        protected boolean shouldHoldPhaseAtEnd() {
            return getPhase() == ActionPhase.WINDUP;
        }

        // 1.16 stopHeldAction(true) checked the requirements once more
        // before the released charge fired.
        @Override
        public void onButtonStopHold() {
            if (!level().isClientSide() && getPhase() == ActionPhase.WINDUP && getPhaseTick() < getCurPhaseLength()
                    && getPowerUser() != null && DiscPayload.captureStandDisc(getPowerUser()).isPresent()) {
                fail(getPowerUser(), "whitesnake_disc_charge");
            }
            if (getPhase() == ActionPhase.WINDUP) {
                if (getPhaseTick() >= getCurPhaseLength()
                        && ability instanceof WhitesnakeRemoveStandDiscAbility held
                        && held.canFireReleasedHold(this)) {
                    setPhaseStart(ActionPhase.PERFORM);
                }
                else {
                    forceStop();
                }
                syncPhaseChanges();
            }
        }

        @Override
        public void actionPerformStart() {
            if (level().isClientSide()) {
                return;
            }

            // 1.16 004 InitStands :76 standSound(PERFORM, WHITESNAKE_REMOVE_DISC):
            // the phase sound played at every perform, whatever standPerform did.
            if (getPerformer() instanceof StandEntity stand) {
                StandUtil.playStandEntitySound(
                        stand,
                        WhitesnakeAddon.WHITESNAKE_REMOVE_DISC.get(),
                        1.0F,
                        1.0F);
            }
            LivingEntity user = getPowerUser();
            StandPower userPower =
                    user != null ? StandPower.get(user) : null;
            ActionTarget currentTarget = getTarget(level());
            LivingEntity targetUser =
                    user != null
                            ? normalizeTarget(currentTarget, user)
                            : null;
            if (user == null
                    || userPower == null
                    || targetUser == null
                    || !isValidTarget(user, currentTarget, level())
                    || !isInStandRange(user, currentTarget)) {
                fail(user, "whitesnake_disc_target");
                return;
            }

            StandPower targetPower = StandPower.get(targetUser);
            if (takesCheapTrick(user, targetUser)) {
                takeCheapTrick(user, userPower, targetUser);
            }
            else if (targetPower != null && targetPower.hasPower()) {
                if (occupiedDiscTarget(user, targetUser)) {
                    fail(user, "whitesnake_stand_already_present");
                    return;
                }
                if (!mayExtract(user, targetUser, currentTarget.getEntity())) {
                    fail(user, "whitesnake_protected_disc");
                    return;
                }
                extract(user, userPower, targetPower);
            }
            else {
                insert(user, targetUser, userPower, targetPower);
            }
            // 1.16 standPerform (004 WhitesnakeRemovingStandDisc :65, :79-80)
            // set both timers for any living target user, whether or not a
            // disc moved.
            if (ability instanceof WhitesnakeRemoveStandDiscAbility remove) {
                userPower.setAbilityCooldown(remove.name(), COOLDOWN_TICKS);
            }
            userPower.setAbilityCooldown(
                    MEMORY_REMOVAL_ABILITY, COOLDOWN_TICKS);
        }

        private boolean extract(
                LivingEntity user,
                StandPower userPower,
                StandPower targetPower) {
            LivingEntity host = targetPower.getUser();
            boolean possessed = AnubisHold.isOn(host);
            StandDiscService.Result result =
                    StandDiscService.extractTo(
                            host, user);
            if (!result.applied()) {
                fail(user, standDiscReason(result.status()));
                return false;
            }
            if (possessed) {
                AnubisHold.knockOutOf(host);
            }

            StandAbilityStamina.consume(
                    ability,
                    userPower,
                    EXTRACTION_STAMINA_COST,
                    false);
            return true;
        }

        private void takeCheapTrick(
                LivingEntity user,
                StandPower userPower,
                LivingEntity hostOrBody) {
            if (!CheapTrickDisc.takeTo(hostOrBody, user)) {
                fail(user, "whitesnake_no_stand");
                return;
            }
            StandAbilityStamina.consume(
                    ability,
                    userPower,
                    EXTRACTION_STAMINA_COST,
                    false);
        }

        private boolean insert(
                LivingEntity user,
                LivingEntity targetUser,
                StandPower userPower,
                StandPower targetPower) {
            DiscPayload held =
                    DiscPayload.captureStandDisc(user).orElse(null);
            if (held == null || !held.isStillHeldBy(user)) {
                fail(user, "whitesnake_stand_disc");
                return false;
            }
            StandInstance replacement =
                    StandDiscItem.getStandInstance(held.carrier());
            if (replacement == null || !replacement.standExists()) {
                fail(user, "whitesnake_stand_disc");
                return false;
            }

            // The disc leaves the hand first and comes back when the Stand is refused.
            boolean usedUp = held.isUsedUpBy(user);
            if (!held.consumeFrom(user)) {
                fail(user, "whitesnake_stand_disc");
                return false;
            }
            if (targetPower == null) {
                targetPower =
                        PowerClass.STAND.attachGet(targetUser);
            }
            StandDiscService.releaseOldReserve(
                    targetUser.getServer(), held.carrier());
            StandPowerTransitions.Result result =
                    StandPowerTransitions.insert(
                            targetPower, replacement);
            if (!result.applied()) {
                if (usedUp) {
                    ItemUtil.giveItemTo(
                            user, held.carrier(), true);
                }
                fail(user, StandDiscService.heldByAnotherPlayer(
                                result.status(), targetUser,
                                replacement.getStandId())
                        ? "whitesnake_stand_held"
                        : transitionReason(result.status()));
                return false;
            }
            // 1.16 giveStandFromInstance(standExistedInWorld): not counted twice
            StandDiscItem.takePutOut(targetUser, held.carrier());

            if (targetPower.getPowerType()
                    instanceof EntityStandType entityStandType
                    && targetPower.getSummonedStandEntity() == null) {
                entityStandType.summon(targetUser, targetPower);
            }
            return true;
        }

        private static String standDiscReason(
                StandDiscService.Status status) {
            return switch (status) {
                case NO_STAND -> "whitesnake_no_stand";
                case STAND_MISMATCH ->
                    "whitesnake_stand_changed";
                default -> "whitesnake_transition_failed";
            };
        }

        private static String transitionReason(
                StandPowerTransitions.Status status) {
            return switch (status) {
                case NO_STAND -> "whitesnake_no_stand";
                case STAND_ALREADY_PRESENT ->
                    "whitesnake_stand_already_present";
                case SOURCE_MISMATCH ->
                    "whitesnake_stand_changed";
                default -> "whitesnake_transition_failed";
            };
        }

        private void fail(LivingEntity user, String reason) {
            if (user == null) {
                return;
            }
            ConditionCheck.sendActionFailedMessage(
                    ability instanceof Ability abilityObject
                            ? abilityObject
                            : null,
                    ConditionCheck.createNegative(reason),
                    user);
        }
    }
}
