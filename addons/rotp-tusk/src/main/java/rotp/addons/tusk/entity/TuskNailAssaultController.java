package rotp.addons.tusk.entity;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.TuskNailBarrageAbility;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.subsystems.target.ActionTarget;

final class TuskNailAssaultController {
    private static final int SLOW_TICKS = 20;
    private static final int SLOW_AMPLIFIER = 9;

    private final TuskEntity stand;
    private UUID targetId;
    private Entity attachment;
    private Vec3 offset;
    private MobEffectInstance previousSlow;
    private int elapsed;
    private boolean spinAppliedEarly;
    private boolean carrierGolden;

    TuskNailAssaultController(TuskEntity stand) {
        this.stand = stand;
    }

    void snapshot(boolean golden) {
        carrierGolden = golden;
    }

    boolean carrierGolden() {
        return carrierGolden;
    }

    boolean begin(Entity carrier, LivingEntity target, Entity hit, boolean spinAppliedEarly) {
        attachment = hit;
        targetId = target.getUUID();
        elapsed = 0;
        this.spinAppliedEarly = spinAppliedEarly;
        MobEffectInstance slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        previousSlow = slow != null ? new MobEffectInstance(slow) : null;

        Vec3 away = carrier.position().subtract(hit.position()).multiply(1, 0, 1).normalize();
        if (away.lengthSqr() < 0.001 && stand.getUser() != null) {
            away = stand.getUser().getLookAngle().multiply(-1, 0, -1).normalize();
        }
        offset = away.scale(1.2).add(0, Math.clamp(hit.getBbHeight() * 0.5, 0.8, 1.4), 0);
        follow(target);
        stand.summonLockTicks = 0;
        if (!stand.startAssaultAction(TuskNailBarrageAbility.NAME, new ActionTarget(target),
                ActionPhase.PERFORM, TuskNailBarrageAbility.PERFORM_TICKS)) {
            targetId = null;
            clear();
            return false;
        }
        slow(target);
        return true;
    }

    void tick(int age) {
        elapsed = age;
        LivingEntity target = target();
        if (target == null || !target.isAlive() || target.isSpectator()
                || !stand.isAssaultAction(TuskNailBarrageAbility.NAME) || age > 55) {
            stand.finishNailAssault();
            return;
        }
        if (stand.getCurStandAction().getPhase() == ActionPhase.PERFORM) {
            slow(target);
        }
        follow(target);
    }

    void stoppedBarrageHit(LivingEntity target) {
        if (!spinAppliedEarly && target.getUUID().equals(targetId) && TuskTimeStop.slow(stand)) {
            spinAppliedEarly = true;
            InfiniteSpinEffect.applyNail(target, stand.getUser(), carrierGolden);
        }
    }

    boolean appliedEarly(LivingEntity target) {
        return spinAppliedEarly && target.getUUID().equals(targetId);
    }

    void updatePosition() {
        LivingEntity target = target();
        if (target != null) {
            follow(target);
        }
    }

    void clear() {
        LivingEntity target = target();
        if (target != null && !target.hasEffect(TuskAddon.INFINITE_SPIN)) {
            MobEffectInstance slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            if (slow != null && slow.getAmplifier() == SLOW_AMPLIFIER && !slow.isInfiniteDuration()
                    && slow.getDuration() <= SLOW_TICKS && !slow.isVisible() && !slow.isAmbient() && slow.showIcon()) {
                target.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
                if (previousSlow != null && (previousSlow.isInfiniteDuration() || previousSlow.getDuration() > elapsed)) {
                    int duration = previousSlow.isInfiniteDuration() ? -1 : previousSlow.getDuration() - elapsed;
                    target.addEffect(new MobEffectInstance(previousSlow.getEffect(), duration,
                            previousSlow.getAmplifier(), previousSlow.isAmbient(), previousSlow.isVisible(), previousSlow.showIcon()));
                    PassiveEffects.settle(target, MobEffects.MOVEMENT_SLOWDOWN);
                }
            }
        }
        targetId = null;
        attachment = null;
        offset = null;
        previousSlow = null;
        elapsed = 0;
        spinAppliedEarly = false;
        carrierGolden = false;
    }

    private LivingEntity target() {
        return targetId != null && stand.level() instanceof ServerLevel level
                && level.getEntity(targetId) instanceof LivingEntity entity && !entity.isRemoved() ? entity : null;
    }

    private void follow(LivingEntity target) {
        Entity anchor = attachment != null && !attachment.isRemoved() ? attachment : target;
        stand.setPos(anchor.position().add(offset));
        stand.setDeltaMovement(Vec3.ZERO);
        stand.lookAtPos(anchor.getBoundingBox().getCenter(), true);
        stand.yBodyRot = stand.yHeadRot = stand.getYRot();
    }

    private static void slow(LivingEntity target) {
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOW_TICKS, SLOW_AMPLIFIER, false, false, true));
        target.setDeltaMovement(0, target.getDeltaMovement().y, 0);
        target.hurtMarked = true;
    }
}
