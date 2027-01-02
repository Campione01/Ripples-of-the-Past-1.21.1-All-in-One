package rotp.addons.tusk.entity;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.TuskAdvanceAbility;
import rotp.addons.tusk.ability.TuskAdvanceBarrageAbility;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.Act4AutoTargets;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.MathUtil;

final class TuskAdvanceController {
    private static final int APPROACH = 4;
    private static final int GRAB = 5;
    private static final int GRAB_SLOW_TICKS = 20;
    private static final int GRAB_SLOW_AMPLIFIER = 9;

    private final TuskEntity stand;
    private Vec3 anchor;
    private Vec3 grabOffset;
    private UUID targetId;
    private MobEffectInstance previousSlow;
    private int grabTicks;

    TuskAdvanceController(TuskEntity stand) {
        this.stand = stand;
    }

    boolean begin() {
        LivingEntity user = stand.getUser();
        TuskState state = TuskAddon.state(user);
        if (stand.level().isClientSide() || user == null || !user.isAlive() || user.isRemoved()
                || stand.getAct() != TuskAddon.ACT_4 || stand.isManuallyControlled()
                || stand.isNailAssaultBusy() || state == null || state.isChangingAct() || state.isCharging()) {
            return false;
        }

        if (stand.getCurStandAction() != null) {
            stand.getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
        }
        stand.stopRetraction();
        stand.summonLockTicks = 0;
        stand.setAdvanceGolden(TuskGoldenSpin.active(user));
        if (stand.isAdvanceGolden()) {
            TuskGoldenSpin.spend(user, 0.5F);
        }
        stand.setNailPhase(APPROACH);
        anchor = user.position().add(user.getLookAngle().scale(1.1)).add(0.0, 0.25, 0.0);
        stand.setPos(anchor);
        setRotation(user.getYRot(), user.getXRot());
        LivingEntity target = findTarget(user);
        if (target != null) {
            grab(user, target);
        }
        return true;
    }

    void tick(int elapsed) {
        LivingEntity user = stand.getUser();
        if (user == null) {
            stand.cancelNailAssault();
            return;
        }

        if (stand.getNailPhase() == APPROACH) {
            advance(user, elapsed);
            return;
        }

        LivingEntity target = target();
        double range = stand.getMaxRange() + 1.0;
        if (target == null || !valid(user, target) || !stand.isAssaultAction(TuskAdvanceBarrageAbility.NAME)
                || elapsed > 197 || target.distanceToSqr(user) > range * range) {
            stand.cancelNailAssault();
            return;
        }

        grabTicks++;
        if (stand.getCurStandAction().getPhase() != ActionPhase.RECOVERY) {
            target.setDeltaMovement(Vec3.ZERO);
            target.hurtMarked = true;
        }

        if (!target.hasEffect(TuskAddon.INFINITE_SPIN)) {
            applyGrabSlowness(target);
        }
        anchor = target.position().add(grabOffset);
        stand.setPos(anchor);
    }

    void updatePosition() {
        if (!stand.level().isClientSide() && anchor != null) {
            stand.setPos(anchor);
        }
        stand.setDeltaMovement(Vec3.ZERO);
    }

    boolean tracks(LivingEntity target) {
        return target.getUUID().equals(targetId);
    }

    void clear() {
        if (anchor != null && !stand.level().isClientSide()) {
            StandPower power = stand.getUserPower();
            if (power != null) {
                int cooldown = TuskAdvanceAbility.cooldownTicks(power);
                if (cooldown > 0) {
                    power.setAbilityCooldown(TuskAdvanceAbility.NAME, cooldown);
                }
            }
        }

        LivingEntity target = target();
        if (target != null && !target.hasEffect(TuskAddon.INFINITE_SPIN)) {
            restoreSlowness(target);
        }
        targetId = null;
        anchor = null;
        grabOffset = null;
        previousSlow = null;
        grabTicks = 0;
    }

    private void advance(LivingEntity user, int elapsed) {
        double range = Math.max(1.0, stand.getMaxRange());
        double rangeSquared = range * range;
        if (stand.distanceToSqr(user) >= rangeSquared) {
            stand.cancelNailAssault();
            return;
        }

        Vec3 aim = user.getEyePosition().add(user.getLookAngle().scale(range + 1.0));
        Vec3 delta = aim.subtract(stand.getEyePosition());
        anchor = stand.position().add(delta.normalize().scale(Math.min(0.2, delta.length())));
        stand.setPos(anchor);
        Vec3 direction = aim.subtract(stand.getEyePosition());
        setRotation(MathUtil.yRotDegFromVec(direction), MathUtil.xRotDegFromVec(direction));

        if (stand.distanceToSqr(user) >= rangeSquared) {
            stand.cancelNailAssault();
            return;
        }
        if (elapsed > 11) {
            LivingEntity target = findTarget(user);
            if (target != null) {
                grab(user, target);
            }
        }
    }

    private void setRotation(float yaw, float pitch) {
        stand.setYRot(yaw);
        stand.setXRot(pitch);
        stand.yBodyRot = yaw;
        stand.setYHeadRot(yaw);
    }

    private LivingEntity target() {
        return targetId != null && stand.level() instanceof ServerLevel level
                && level.getEntity(targetId) instanceof LivingEntity target ? target : null;
    }

    private boolean valid(LivingEntity user, LivingEntity target) {
        return target != user && target.isAlive() && !target.isRemoved() && target.level() == stand.level()
                && !target.isSpectator() && target.isAttackable() && !(target instanceof StandEntity)
                && !Act4AutoTargets.protectedTeam(user, target) && !target.isPassengerOfSameVehicle(user)
                && (!(target instanceof TamableAnimal pet) || pet.getOwner() != user)
                && (!(target instanceof Player player)
                        || !player.isCreative() && (!(user instanceof Player attacker) || attacker.canHarmPlayer(player)))
                && stand.canAttackEntity(target);
    }

    private LivingEntity findTarget(LivingEntity user) {
        Vec3 eye = stand.getEyePosition();
        Vec3 look = stand.getLookAngle();
        double reach = 3.0 * StandUserSize.stand(user).reachScale();
        return TuskMultipartTargets.livingIn(stand.level(), stand.getBoundingBox().inflate(reach),
                target -> valid(user, target)
                        && SurfacePath.distanceToBox(eye, target.getBoundingBox()) <= reach
                        && target.getEyePosition().subtract(eye).normalize().dot(look) > 0.766
                        && SurfacePath.clear(stand.level(), eye, target.getEyePosition()))
                .stream().min(Comparator.comparingDouble(target -> target.distanceToSqr(eye))).orElse(null);
    }

    private void grab(LivingEntity user, LivingEntity target) {
        targetId = target.getUUID();
        MobEffectInstance old = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        previousSlow = old == null ? null : new MobEffectInstance(old);
        grabTicks = 0;
        grabOffset = stand.position().subtract(target.position()).multiply(1.0, 0.0, 1.0).normalize().scale(1.2);
        if (grabOffset.lengthSqr() < 0.1) {
            grabOffset = user.getLookAngle().multiply(-1.0, 0.0, -1.0).normalize().scale(1.2);
        }

        anchor = target.position().add(grabOffset);
        stand.setPos(anchor);
        stand.setNailPhase(GRAB);
        if (!stand.startAssaultAction(TuskAdvanceBarrageAbility.NAME, new ActionTarget(target),
                ActionPhase.WINDUP, TuskAdvanceBarrageAbility.GRAB_WINDUP)) {
            stand.cancelNailAssault();
            return;
        }
        applyGrabSlowness(target);
        target.setDeltaMovement(Vec3.ZERO);
    }

    private static void applyGrabSlowness(LivingEntity target) {
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                GRAB_SLOW_TICKS, GRAB_SLOW_AMPLIFIER, false, false, true));
    }

    private void restoreSlowness(LivingEntity target) {
        MobEffectInstance slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (slow == null || slow.getAmplifier() != GRAB_SLOW_AMPLIFIER || slow.getDuration() > GRAB_SLOW_TICKS) {
            return;
        }

        target.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (previousSlow != null && (previousSlow.isInfiniteDuration() || previousSlow.getDuration() > grabTicks)) {
            int duration = previousSlow.isInfiniteDuration() ? -1 : previousSlow.getDuration() - grabTicks;
            target.addEffect(new MobEffectInstance(previousSlow.getEffect(), duration, previousSlow.getAmplifier(),
                    previousSlow.isAmbient(), previousSlow.isVisible(), previousSlow.showIcon()));
            PassiveEffects.settle(target, MobEffects.MOVEMENT_SLOWDOWN);
        }
    }
}
