package rotp.addons.tusk.entity;

import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.TuskExecutionAttackAbility;
import rotp.addons.tusk.ability.TuskExecutionAttackAbility.ExecutionAttackAction;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.util.Act4AutoTargets;
import rotp.addons.tusk.util.ExecutionCombatMotion;
import rotp.addons.tusk.util.ExecutionCombatTiming;
import rotp.addons.tusk.util.ExecutionDeathLock;
import rotp.addons.tusk.util.ExecutionVoiceTimeline;
import rotp.core.api.entity.TargetContact;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.timestop.TimeStopState;

final class TuskExecutionCombat {
    private final TuskEntity stand;
    private LivingEntity victim;
    private Vec3 forward = Vec3.ZERO;
    private Vec3 barrageOrigin;
    private Vec3 riseAnchor;
    private Vec3 postHitOrigin;
    private Vec3 launchOrigin;
    private Vec3 breachEntryOffset;
    private double breachLift;
    private boolean released;
    private boolean gravityOwned;
    private boolean spinApplied;
    private boolean spinEligible;
    private int launchAge;
    private int riseAge;
    private int postHitAge;

    TuskExecutionCombat(TuskEntity stand) {
        this.stand = stand;
    }

    boolean begin(Entity carrier, LivingEntity victim, boolean breach) {
        if (!(stand.level() instanceof ServerLevel) || !valid(victim)) {
            return false;
        }

        this.victim = victim;
        spinEligible = carrier instanceof NailEntity nail && nail.executionSpinEligible()
                || carrier instanceof NailHoleEntity hole && hole.executionSpinEligible();
        ExecutionDeathLock.acquire(victim, stand);
        forward = victim.position().subtract(breach ? stand.position() : carrier.position())
                .multiply(1.0, 0.0, 1.0).normalize();
        if (forward.lengthSqr() < 0.001) {
            forward = Vec3.directionFromRotation(0.0F, stand.getUser().getYRot());
        }

        stand.setExecutionBreach(breach);
        if (breach) {
            Vec3 strikingEye = ExecutionCombatMotion.strikingEye(ExecutionCombatMotion.belly(victim), forward);
            breachEntryOffset = stand.getEyePosition().subtract(strikingEye);
            breachLift = Math.max(0.0, breachEntryOffset.y);
        }
        stand.lockExecutionHeading(forward);
        stand.setExecutionStage(ExecutionCombatTiming.WINDUP);
        follow();

        boolean started;
        if (breach) {
            stand.setExecutionStage(ExecutionCombatTiming.BARRAGE);
            suspendVictim();
            started = startBarrage();
        } else {
            started = stand.startAssaultAction(TuskExecutionAttackAbility.NAME, new ActionTarget(victim),
                    ActionPhase.WINDUP, ExecutionCombatTiming.length(ExecutionCombatTiming.WINDUP));
        }
        if (!started) {
            clear();
        }
        return started;
    }

    boolean holds(LivingEntity target) {
        return !released && victim != null && victim == target;
    }

    boolean upward() {
        return true;
    }

    private boolean startBarrage() {
        boolean breach = stand.isBreachExecution();
        if (!stand.startAssaultAction(TuskExecutionAttackAbility.NAME, new ActionTarget(victim),
                ActionPhase.PERFORM, TuskExecutionAttackAbility.performTicks(breach))) {
            return false;
        }
        ExecutionVoiceTimeline.play(stand, stand,
                (breach ? TuskAddon.JOHNNY_LESSON5_ORA2 : TuskAddon.JOHNNY_LESSON5_ORA).get());
        return true;
    }

    private boolean valid(LivingEntity target) {
        LivingEntity user = stand.getUser();
        return user != null && target != null && target.isAlive() && !target.isRemoved()
                && target.level() == stand.level() && !target.isSpectator() && !(target instanceof StandEntity)
                && !Act4AutoTargets.protectedTeam(user, target)
                && (!(target instanceof Player player) || !player.isCreative()) && stand.canAttack(target);
    }

    private Vec3 direction() {
        return ExecutionCombatMotion.strikeDirection(forward);
    }

    void follow() {
        if (victim == null || victim.isRemoved() || victim.level() != stand.level()) {
            return;
        }
        int stage = stand.getExecutionCombatStage();
        Vec3 belly = ExecutionCombatMotion.belly(victim);
        Vec3 eye = ExecutionCombatMotion.strikingEye(belly, forward);
        if (breachEntryOffset != null && stage <= ExecutionCombatTiming.BARRAGE) {
            float entry = stage == ExecutionCombatTiming.BARRAGE ? ExecutionCombatMotion.breachEntry(stand.getNailTicks()) : 0.0F;
            eye = eye.add(breachEntryOffset.scale(1.0F - entry));
        }
        if (stage == ExecutionCombatTiming.DRILL) {
            float cue = ExecutionCombatTiming.visualCue(stage, stand.getNailTicks(), stand.isBreachExecution());
            eye = eye.lerp(belly, ExecutionCombatTiming.drillProgress(cue - ExecutionCombatTiming.DRILL_CUE));
        }
        if (stage >= ExecutionCombatTiming.HEAD) {
            eye = belly;
        }

        stand.setPos(eye.add(0.0, -stand.getEyeHeight(), 0.0));
        stand.setDeltaMovement(Vec3.ZERO);
        face(stand, direction());
        if (!released && !TimeStopState.shouldFreezeOnServer(victim)) {
            Vec3 aim = stand.getExecutionTargetLookAt(victim).subtract(victim.getEyePosition());
            if (aim.horizontalDistanceSqr() < 0.001) {
                aim = forward.reverse();
            }
            face(victim, aim);
            if (victim instanceof ServerPlayer player) {
                player.connection.teleport(victim.getX(), victim.getY(), victim.getZ(), victim.getYRot(), victim.getXRot());
            }
        }
    }

    private static void face(LivingEntity entity, Vec3 direction) {
        float yaw = (float) Math.toDegrees(Mth.atan2(-direction.x, direction.z));
        float pitch = (float) Math.toDegrees(Mth.atan2(-direction.y, direction.horizontalDistance()));
        entity.setYRot(yaw);
        entity.setXRot(pitch);
        entity.yBodyRot = yaw;
        entity.yHeadRot = yaw;
    }

    void tick(int age) {
        LivingEntity target = victim;
        int stage = stand.getExecutionCombatStage();
        if (!(stand.getCurStandAction() instanceof ExecutionAttackAction action) || target == null
                || target.isRemoved() || target.level() != stand.level() || stand.getUser() == null
                || (stage < ExecutionCombatTiming.HEAD && !valid(target))) {
            stand.cancelNailAssault();
            return;
        }
        boolean breach = stand.isBreachExecution();

        boolean frozen = TimeStopState.shouldFreezeOnServer(target);
        if (stage == ExecutionCombatTiming.WINDUP && !frozen) {
            target.setDeltaMovement(0.0, target.getDeltaMovement().y, 0.0);
            target.hurtMarked = true;
        } else if (stage == ExecutionCombatTiming.BARRAGE) {
            double lift = breachLift * ExecutionCombatMotion.breachEntry(age);
            place(target, ExecutionCombatMotion.barrage(barrageOrigin, forward, age).add(0.0, lift, 0.0));
        } else if (riseAnchor != null && !released) {
            moveVictim(target);
        }

        if (stage == ExecutionCombatTiming.HEAVY_HIT && age == 1) {
            Vec3 velocity = target.getDeltaMovement();
            action.strikeHeavy(stand, target);
            if (!frozen) {
                target.setDeltaMovement(velocity);
                target.hurtMarked = true;
            }
            postHitOrigin = target.position();
        }
        if (breach && ExecutionCombatTiming.cueTicks(stage, age, true) >= ExecutionCombatTiming.bubbleBurst(true)) {
            applySpinOnce(target);
        }
        if (stage == ExecutionCombatTiming.HEAD && age == ExecutionCombatTiming.headLaunchTick(breach)) {
            launchOrigin = target.position();
            applySpinOnce(target);
        }

        // the drill's exit rings are the client's own (ExecutionExitRings), so each is known to be this Stand's
        follow();

        if (age >= ExecutionCombatTiming.length(stage, breach)) {
            advanceStage(stage, breach, action);
        }
    }

    private void moveVictim(LivingEntity target) {
        if (launchOrigin != null) {
            place(target, ExecutionCombatMotion.burst(launchOrigin, forward, ++launchAge));
            if (launchAge >= ExecutionCombatMotion.BURST_MOVE_TICKS) {
                releaseVictim();
            }
        } else if (postHitOrigin != null) {
            place(target, ExecutionCombatMotion.afterHeavyRise(postHitOrigin, forward, ++postHitAge));
        } else {
            place(target, ExecutionCombatMotion.continuedRise(riseAnchor, forward, ++riseAge));
        }
    }

    private void advanceStage(int stage, boolean breach, ExecutionAttackAction action) {
        if (stage == ExecutionCombatTiming.RETURN) {
            stand.finishNailAssault();
            return;
        }
        if (stage == ExecutionCombatTiming.WINDUP) {
            suspendVictim();
        } else if (stage == ExecutionCombatTiming.BARRAGE) {
            riseAnchor = victim.position();
            action.stopBarrageSound(stand);
        }
        int next = stage == ExecutionCombatTiming.HEAVY_HIT && !breach ? ExecutionCombatTiming.DRILL : stage + 1;
        stand.setExecutionStage(next);
        if (stage == ExecutionCombatTiming.WINDUP && !startBarrage()) {
            stand.cancelNailAssault();
            return;
        }
        follow();
    }

    void barrage(ExecutionAttackAction action) {
        LivingEntity primary = victim;
        if (!valid(primary)) {
            return;
        }
        Vec3 origin = stand.getEyePosition();
        Vec3 direction = direction();
        Vec3 side = forward.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
        Vec3 localUp = side.cross(direction).normalize();
        double size = StandUserSize.of(stand).moveSizeScale();
        List<TargetContact> bystanders = TargetContacts.partContacts(stand.level(),
                stand.getBoundingBox().inflate(6.0 * size), origin, (contact, body) -> {
                    if (body == primary || !(body instanceof LivingEntity target) || !valid(target)
                            || contact != body && !contact.isPickable()) {
                        return false;
                    }
                    Vec3 center = contact.getBoundingBox().getCenter();
                    Vec3 delta = center.subtract(origin);
                    double along = delta.dot(direction);
                    double across = delta.dot(side);
                    double height = delta.dot(localUp);
                    return along >= -0.3 && along * along + across * across <= 25.0 * size * size
                            && Math.abs(across) <= Math.max(0.3, along * Math.tan(Math.PI / 3))
                            && Math.abs(height) <= 2.0 * size && SurfacePath.clear(stand.level(), origin, center);
                });

        boolean hurt = action.strike(stand, primary);
        for (TargetContact strike : bystanders) {
            if (action.strikeContact(stand, strike)) {
                hurt = true;
                LivingEntity target = (LivingEntity) strike.owner();
                if (!TimeStopState.shouldFreezeOnServer(target)) {
                    pushBystander(target);
                }
            }
        }
        if (!hurt) {
            action.stopBarrageSound(stand);
        }
    }

    private void pushBystander(LivingEntity target) {
        double resistance = Math.min(1.0, target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        if (resistance < 1.0) {
            Vec3 before = target.getDeltaMovement();
            Vec3 push = forward.scale(0.03 * (1.0 - resistance));
            target.setDeltaMovement(before.x + push.x, Math.min(0.08, before.y + 0.025 * (1.0 - resistance)),
                    before.z + push.z);
            target.hurtMarked = true;
        }
    }

    private void applySpinOnce(LivingEntity target) {
        if (!spinApplied) {
            spinApplied = true;
            if (spinEligible && target.isAlive() && !ExecutionDeathLock.pendingDeath(target)) {
                InfiniteSpinEffect.applyAtMaximum(target, stand.getUser());
            }
        }
    }

    // A transient modifier is never written to a save, so a victim that logs out, a server that stops or a crash while
    // the victim hangs cannot leave it floating; the NoGravity flag would be saved.
    private ResourceLocation gravityModifierId() {
        return TuskAddon.id("execution_hold_" + stand.getUUID());
    }

    private void suspendVictim() {
        barrageOrigin = victim.position();
        AttributeInstance gravity = victim.getAttribute(Attributes.GRAVITY);
        ResourceLocation id = gravityModifierId();
        if (gravity != null && !gravity.hasModifier(id)) {
            gravity.addTransientModifier(
                    new AttributeModifier(id, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            gravityOwned = true;
        }
    }

    private static void place(LivingEntity target, Vec3 position) {
        // Frozen bodies keep the velocity stacked by the core until time resumes.
        if (TimeStopState.shouldFreezeOnServer(target)) {
            return;
        }
        if (target instanceof ServerPlayer player) {
            player.connection.teleport(position.x, position.y, position.z, player.getYRot(), player.getXRot());
        } else {
            target.setPos(position);
        }
        target.setDeltaMovement(Vec3.ZERO);
        target.fallDistance = 0.0F;
        target.hurtMarked = true;
    }

    private void releaseVictim() {
        released = true;
        if (victim != null) {
            if (gravityOwned) {
                AttributeInstance gravity = victim.getAttribute(Attributes.GRAVITY);
                if (gravity != null) {
                    gravity.removeModifier(gravityModifierId());
                }
                if (!TimeStopState.shouldFreezeOnServer(victim)) {
                    victim.setDeltaMovement(Vec3.ZERO);
                    victim.hurtMarked = true;
                }
                gravityOwned = false;
            }
            ExecutionDeathLock.release(victim, stand);
        }
    }

    void clear() {
        releaseVictim();
        victim = null;
        forward = Vec3.ZERO;
        barrageOrigin = null;
        riseAnchor = null;
        postHitOrigin = null;
        launchOrigin = null;
        breachEntryOffset = null;
        breachLift = 0.0;
        released = false;
        spinApplied = false;
        spinEligible = false;
        launchAge = 0;
        riseAge = 0;
        postHitAge = 0;
    }
}
