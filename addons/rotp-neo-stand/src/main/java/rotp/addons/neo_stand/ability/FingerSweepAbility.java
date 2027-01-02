package rotp.addons.neo_stand.ability;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.entity.TargetContact;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModParticles;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class FingerSweepAbility extends StandEntityAbility {
    public static final int PERFORM_TICKS = 10;
    public static final double RANGE = 10.0D;

    public static double range(StandEntity stand) {
        return RANGE * StandUserSize.of(stand).moveSizeScale();
    }
    // 1.16 registered it as a plain StandEntityHeavyAttack: the builder's
    // DEFAULT_STAMINA_COST.
    public static final float STAMINA_COST = 50.0F;
    // 1.16 StandEntityHeavyAttack.Builder: StandPose.HEAVY_ATTACK. A Stand's
    // skin has no clip under the moveset name of an ability this module adds,
    // so the core's lookup lands on the idle
    static final ActionAnimIdentifier HEAVY_PUNCH_ANIM =
            ActionAnimIdentifier.getOrCreate("heavy_punch", false);
    private static final float FINGER_OUT_TICKS = 2.0F;
    private static final float FINGER_BACK_TICKS = 3.0F;

    public FingerSweepAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, FingerSweepAction::new);
        setDefaultPhaseLength(ActionPhase.WINDUP,
                windupTicks(StandStatFormulas.getHeavyAttackWindup(12, 0)));
        setDefaultPhaseLength(ActionPhase.PERFORM, PERFORM_TICKS);
        setDefaultPhaseLength(ActionPhase.RECOVERY,
                StandStatFormulas.getHeavyAttackRecovery(12, 0));
        noFinisherBarDecay = true;
        standAutoSummonMode(AutoSummonMode.FULL);
        partsRequired(StandPart.ARMS);
    }

    // 1.16 021 aa/aa/ad.java :67-69: two ticks shorter than the heavy
    // attack's windup, at least one
    static int windupTicks(int heavyWindup) {
        return Math.max(heavyWindup - 2, 1);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return HEAVY_PUNCH_ANIM;
    }

    /**
     * Degrees from the Stand's look, negative to its left, of the part of the
     * fan this many ticks into the perform: 1.16 ad.java :83-85 went from
     * left to right. The hits and the drawn finger both take it.
     */
    public static float sweepAngle(float performTicks) {
        return -90.0F + 180.0F
                * Mth.clamp(performTicks / PERFORM_TICKS, 0.0F, 1.0F);
    }

    /**
     * How much of its reach the drawn finger has, 0 to 1. It goes out at the
     * start of the perform, stays out for the whole fan and comes back at the
     * start of the recovery.
     */
    public static float fingerReach(ActionPhase phase, float phaseTicks) {
        if (phase == ActionPhase.PERFORM) {
            return Mth.clamp(phaseTicks / FINGER_OUT_TICKS, 0.0F, 1.0F);
        }
        if (phase == ActionPhase.RECOVERY) {
            return Mth.clamp(
                    1.0F - phaseTicks / FINGER_BACK_TICKS, 0.0F, 1.0F);
        }
        return 0.0F;
    }

    // 1.16 StandEntityHeavyAttack.getStandWindupTicks (:186-189) by the
    // finisher meter before the press spent it, and getStandRecoveryTicks
    // (:191-194), set again from the press's finisher value in onActionSet
    @Override
    public void initActionFromConfig(
            EntityActionInstance action,
            Level level,
            LivingEntity powerUser,
            LivingEntity performer) {
        super.initActionFromConfig(
                action, level, powerUser, performer);
        if (!level.isClientSide()
                && performer instanceof StandEntity stand) {
            action.phasesLength.put(ActionPhase.WINDUP,
                    windupTicks(StandStatFormulas.getHeavyAttackWindup(
                            stand.getAttackSpeed(),
                            stand.getFinisherMeter())));
            action.phasesLength.put(ActionPhase.RECOVERY,
                    StandStatFormulas.getHeavyAttackRecovery(
                            stand.getAttackSpeed(),
                            stand.getFinisherMeter()));
        }
    }

    // 1.16 ad.java :60-65 asked StandEntityHeavyAttack.checkStandConditions
    // (:125-127): no press, and no message, while the Stand cannot attack in
    // melee
    @Override
    protected ConditionCheck checkStandEntityConditions(
            StandPower standPower, StandEntity standEntity) {
        ConditionCheck check = super.checkStandEntityConditions(
                standPower, standEntity);
        return check.isPositive()
                ? ConditionCheck.noMessage(standEntity.canAttackMelee())
                : check;
    }

    // 1.16 StandEntityHeavyAttack.canFollowUpBarrage (:222-225): a barrage in
    // its recovery gave way to it (StandEntityMeleeBarrage.isCancelable
    // :181-191), as the core barrage does to its heavy punch
    @Override
    public boolean shouldBufferInput(LivingComponentAction performerAction) {
        return !followsUpBarrage(performerAction.getAction())
                && super.shouldBufferInput(performerAction);
    }

    static boolean followsUpBarrage(@Nullable EntityActionInstance current) {
        return current != null
                && current.ability instanceof StandEntityBarrageAbility
                && current.getPhase() == ActionPhase.RECOVERY;
    }

    // 1.16 StandEntityHeavyAttack.standKeepsTarget: the task keeps an entity
    // it was pressed at, checked on every tick
    @Override
    protected boolean keepsTaskTargetType(
            StandEntity standEntity, ActionTarget target) {
        return target.getType() == ActionTarget.TargetType.ENTITY;
    }

    // 1.16 StandEntityHeavyAttack.lockOnTargetPosition: the Stand turns to
    // its target, never its offset
    @Override
    public boolean lockOnTargetPosition(
            @Nullable StandPower standPower,
            StandEntity standEntity,
            EntityActionInstance action) {
        return false;
    }

    public static final class FingerSweepAction
            extends EntityActionInstance {
        private final Set<UUID> hitTargets = new HashSet<>();

        public FingerSweepAction(EntityActionType ability) {
            super(ability);
        }

        /*
         * Server: 1.16 StandEntityHeavyAttack took the press's target (a
         * pressed block without a collision shape giving way, the Stand's
         * canAttack asked) as its task's, kept only an entity, turned the
         * Stand to it, so the fan follows it, and stood at front3dOffset of
         * it.
         */
        @Override
        public void onActionSet(EntityActionInstance previousAction) {
            // 1.16 StandEntityHeavyAttack.onTaskSet (:139), on either side; a
            // failed input that puts the sweep back keeps the hand it took
            if (getPerformer() instanceof StandEntity swinging
                    && !isRestoringInputLifecycle()) {
                swinging.alternateHands();
            }
            if (level().isClientSide()
                    || !(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            // 1.16 StandEntityHeavyAttack.onClick and onTaskSet, once: a failed
            // input that puts the sweep back keeps the finisher it took and
            // spent when it was first set, as the core heavy punch does
            if (!isRestoringInputLifecycle()) {
                stand.setHeavyPunchFinisher();
                phasesLength.put(ActionPhase.RECOVERY,
                        StandStatFormulas.getHeavyAttackRecovery(
                                stand.getAttackSpeed(),
                                stand.getLastHeavyFinisherValue()));
                stand.addFinisherMeter(-0.51F, 0);
            }
            ActionTarget pressed = captureActionTargetFromAim(stand);
            ActionTarget kept = ActionTarget.EMPTY;
            if (pressed.getType() == ActionTarget.TargetType.ENTITY) {
                kept = pressed;
                keepStandAimedAtTarget(kept);
            }
            setStandFrontOffsetFromTarget(stand, kept,
                    Math.min(0.5D, stand.getEffectiveRange()),
                    Math.min(2.0D, stand.getMaxRange()));
        }

        // 1.16 StandEntityHeavyAttack.getOffsetFromUser, asked on every
        // tick: front3dOffset of the task's target, else of the user's look
        @Override
        public void updateStandOffset(StandEntity stand) {
            StandEntityBarrageAbility.refreshFrontOffset(this, stand,
                    getTaskTarget(stand.level()),
                    Math.min(0.5D, stand.getEffectiveRange()),
                    Math.min(2.0D, stand.getMaxRange()));
        }

        // 1.16 StandEntityTask: the cost is paid at perform start with the
        // result ignored; a short bar just drops to 0.
        @Override
        public void actionPerformStart() {
            if (level().isClientSide()) {
                return;
            }
            LivingEntity user = getPowerUser();
            StandAbilityStamina.consume(
                    ability,
                    user != null ? StandPower.get(user) : null,
                    STAMINA_COST,
                    false);
            // 1.16 drew no finger and made no sound here; the finger is the
            // player's request, and it sounds like the Stand's Star Finger
            if (getPerformer() instanceof StandEntity stand) {
                StandUtil.playStandEntitySound(
                        stand,
                        ModSoundEvents.STAR_PLATINUM_STAR_FINGER,
                        1.0F,
                        1.0F);
            }
        }

        @Override
        public void actionTick() {
            if (level().isClientSide()
                    || getPhase() != ActionPhase.PERFORM
                    || !(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            LivingEntity user = getPowerUser();
            double segment = 180.0D / PERFORM_TICKS;
            double center = sweepAngle(getPhaseTick() + 0.5F);
            Vec3 forward = stand.getLookAngle()
                    .multiply(1.0D, 0.0D, 1.0D);
            if (forward.lengthSqr() < 1.0E-6D && user != null) {
                // one steered from afar that looks straight up or down keeps to its own yaw
                forward = stand.isManuallyControlled() ? Vec3.directionFromRotation(0.0F, stand.getYRot())
                        : user.getLookAngle()
                                .multiply(1.0D, 0.0D, 1.0D);
            }
            if (forward.lengthSqr() < 1.0E-6D) {
                forward = new Vec3(0.0D, 0.0D, 1.0D);
            }
            Vec3 direction = forward.normalize();
            Vec3 right = new Vec3(-direction.z, 0.0D, direction.x);
            Vec3 origin = stand.getBoundingBox().getCenter();
            double range = range(stand);
            AABB area = stand.getBoundingBox().inflate(range);
            for (TargetContact hit : TargetContacts.partContacts(level(), area, origin,
                    (contact, owner) -> owner instanceof LivingEntity living
                            && living != stand && living != user && living.isAlive()
                            && (contact == owner || contact.isPickable()) && stand.canAttack(living)
                            && !hitTargets.contains(living.getUUID())
                            && inSweep(contact.getBoundingBox().getCenter().subtract(origin),
                                    direction, right, center, segment, range))) {
                LivingEntity target = (LivingEntity) hit.owner();
                DamageSource source = makePunchDamageSource();
                if (source instanceof DamageSourceModified modified) {
                    modified.jojo_ripples$modifyKnockback(0.75F, 1);
                    modified.jojo_ripples$setStandInvulTicks(10);
                }
                float damage = StandStatFormulas.getHeavyAttackDamage(
                        stand.getAttackDamage());
                boolean hurt = standEntityAttack(stand, hit.contact(), source, damage);
                // A refused part still consumes the owner's one attempt for this sweep.
                if (hurt || target.isMultipartEntity()) {
                    hitTargets.add(target.getUUID());
                }
                if (hurt) {
                    bleed(target);
                }
            }
        }

        private static boolean inSweep(Vec3 delta, Vec3 forward, Vec3 right, double center, double segment,
                double range) {
            if (delta.lengthSqr() > range * range || delta.lengthSqr() < 1.0E-6D) {
                return false;
            }
            Vec3 horizontal = delta.multiply(1.0D, 0.0D, 1.0D);
            if (horizontal.lengthSqr() < 1.0E-6D) {
                return false;
            }
            horizontal = horizontal.normalize();
            double angle = Math.toDegrees(Math.atan2(horizontal.dot(right), horizontal.dot(forward)));
            return Math.abs(angle - center) <= segment * 0.5D && Math.abs(angle) <= 90.0D;
        }

        // 1.16 ad.java :116-125
        private void bleed(LivingEntity target) {
            if (!(level() instanceof ServerLevel serverLevel)) {
                return;
            }
            Vec3 center = target.getBoundingBox().getCenter();
            for (int i = 0; i < 8; i++) {
                serverLevel.sendParticles(
                        ModParticles.BLOOD.get(),
                        center.x,
                        center.y,
                        center.z,
                        1,
                        (serverLevel.random.nextDouble() - 0.5D) * 0.4D,
                        serverLevel.random.nextDouble() * 0.3D + 0.1D,
                        (serverLevel.random.nextDouble() - 0.5D) * 0.4D,
                        0.1D);
            }
        }
    }
}
