package rotp.addons.tusk.entity;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.ability.TuskMountedAssaultAbility;
import rotp.addons.tusk.ability.TuskMountedBarrageAbility;
import rotp.addons.tusk.ability.TuskMountedBarrageAbility.MountedBarrageAction;
import rotp.addons.tusk.ability.TuskMountedHeavyAbility;
import rotp.addons.tusk.ability.TuskMountedHeavyAbility.MountedHeavyAction;
import rotp.addons.tusk.compat.HorseRearing;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.Act4AutoTargets;
import rotp.addons.tusk.util.MountedBarrageSector;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.core.api.entity.TargetContact;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.MathUtil;

final class TuskMountedAssaultController {
    private static final int INTRO = 6;
    private static final int FLIGHT = 7;
    private static final int APPEAR = 8;
    private static final int ADVANCE = 9;
    private static final int FIRST_HEAVY = 10;
    private static final int PRONE_BARRAGE = 11;
    private static final int FINAL_HEAVY = 12;
    private static final int INTRO_TICKS = 16;
    private static final int FLIGHT_TICKS = 3;
    private static final int APPEAR_TICKS = 6;
    private static final int FIRST_HEAVY_TICKS = 6;
    private static final int FINAL_HEAVY_TICKS = 9;
    private static final double PRONE_SWEEP_RANGE = 2.2;

    private final TuskEntity stand;
    private final Set<UUID> applied = new HashSet<>();
    private UUID mountId;
    private UUID targetId;
    private NailEntity nail;
    private Vec3 introOffset;
    private Vec3 anchor;
    private Vec3 direction;
    private Vec3 flightEnd;
    private HorseRearing rearing;
    private float yaw;
    private MobEffectInstance previousSlow;
    private int heldTicks;
    private int shotSlot;

    TuskMountedAssaultController(TuskEntity stand) {
        this.stand = stand;
    }

    boolean begin() {
        LivingEntity user = stand.getUser();
        TuskState state = TuskAddon.state(user);
        if (stand.level().isClientSide() || !TuskMountedAssaultAbility.canStart(stand, user, state)) {
            return false;
        }
        int slot = state.nextAct2Slot();
        if (slot < 0 || !state.useNail()) {
            return false;
        }

        clear();
        shotSlot = slot;
        Entity vehicle = user.getVehicle();
        if (vehicle != null && vehicle.isAlive()) {
            mountId = vehicle.getUUID();
        }
        yaw = user.getYRot();
        direction = Vec3.directionFromRotation(0, yaw);
        anchor = stand.position();
        introOffset = anchor.subtract(user.position());
        stand.stopRetraction();
        if (stand.getCurStandAction() != null) {
            stand.getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
        }
        stand.summonLockTicks = 0;
        stand.mountedSnapshot(TuskGoldenSpin.active(user), yaw);
        if (stand.isMountedGolden()) {
            TuskGoldenSpin.spend(user, 0.5F);
        }
        stand.mountedTracked(vehicle == null ? -1 : vehicle.getId());
        stand.setNailPhase(INTRO);
        face(yaw, 0);
        releaseRearing();
        rearing = HorseRearing.begin(vehicle);
        return true;
    }

    void tick(int age) {
        LivingEntity user = stand.getUser();
        if (user == null || stand.distanceToSqr(user) > 16384.0) {
            stand.finishNailAssault();
            return;
        }

        int phase = stand.getNailPhase();
        LivingEntity target = target();
        if (targetId != null && !valid(user, target)) {
            if ((phase == FINAL_HEAVY && age >= TuskMountedHeavyAbility.FINAL_WINDUP_TICKS) || !retarget(user)) {
                stand.finishNailAssault();
                return;
            }
            target = target();
        }

        switch (phase) {
            case INTRO -> {
                anchor = user.position().add(introOffset);
                stand.setPos(anchor);
                Entity vehicle = mount();
                if (vehicle == null || vehicle != user.getVehicle() || !vehicle.isAlive()) {
                    releaseRearing();
                } else if (rearing != null) {
                    rearing.tick();
                }
                if (age >= INTRO_TICKS) {
                    releaseRearing();
                    launch(user);
                }
            }
            case FLIGHT -> {
                if (nail == null || nail.isRemoved()) {
                    stand.finishNailAssault();
                    return;
                }
                if (age >= FLIGHT_TICKS) {
                    nail.setPos(flightEnd);
                    anchor = flightEnd.add(0, -stand.getBbHeight() * 0.55, 0);
                    nail.discard();
                    nail = null;
                    stand.setPos(anchor);
                    stand.mountedTracked(-1);
                    stand.setNailPhase(APPEAR);
                }
            }
            case APPEAR -> {
                if (age >= APPEAR_TICKS) {
                    stand.setNailPhase(ADVANCE);
                    taskBarrage(TuskMountedBarrageAbility.ADVANCE_TICKS);
                }
            }
            case ADVANCE -> {
                if (age >= TuskMountedBarrageAbility.ADVANCE_TICKS) {
                    stand.setNailPhase(FIRST_HEAVY);
                    taskHeavy(TuskMountedHeavyAbility.FIRST_WINDUP_TICKS);
                } else {
                    advance(target);
                }
            }
            case FIRST_HEAVY -> {
                if (age == TuskMountedHeavyAbility.FIRST_WINDUP_TICKS && target != null) {
                    heavy(target, false);
                }
                if (age >= FIRST_HEAVY_TICKS) {
                    if (target == null) {
                        stand.finishNailAssault();
                        return;
                    }
                    saveSlow(target);
                    stand.setNailPhase(PRONE_BARRAGE);
                    if (taskBarrage(TuskMountedBarrageAbility.PRONE_TICKS)) {
                        hold(target);
                        follow(target);
                    }
                }
            }
            case PRONE_BARRAGE -> {
                hold(target);
                follow(target);
                if (age >= TuskMountedBarrageAbility.PRONE_TICKS) {
                    stand.setNailPhase(FINAL_HEAVY);
                    taskHeavy(TuskMountedHeavyAbility.FINAL_WINDUP_TICKS);
                }
            }
            case FINAL_HEAVY -> {
                if (age <= TuskMountedHeavyAbility.FINAL_WINDUP_TICKS) {
                    hold(target);
                }
                follow(target);
                if (age == TuskMountedHeavyAbility.FINAL_WINDUP_TICKS && target != null) {
                    heavy(target, true);
                }
                if (age >= FINAL_HEAVY_TICKS) {
                    stand.finishNailAssault();
                }
            }
            default -> { }
        }
    }

    private void launch(LivingEntity user) {
        yaw = user.getYRot();
        NailEntity conduit = new NailEntity(user, stand.level());
        conduit.setPointShot(true);
        conduit.setChargeTicks(Act2Nails.FULL_CHARGE);
        conduit.setInfiniteNail(stand.isMountedGolden(), stand.isMountedGolden());
        conduit.setMountedConduit(true);
        TuskState state = TuskAddon.state(user);
        if (state != null) {
            state.playSkillNailShot(shotSlot);
        }

        Vec3 start = TuskMountedAssaultAbility.muzzle(user);
        direction = Vec3.directionFromRotation(user.getXRot(), yaw).normalize();
        conduit.setPos(start);
        conduit.shoot(direction.x, direction.y, direction.z, 0.5F, 0);
        flightEnd = start.add(direction.scale(1.5));
        if (!stand.level().addFreshEntity(conduit)) {
            stand.finishNailAssault();
            return;
        }
        nail = conduit;
        stand.mountedTracked(nail.getId());
        stand.setNailPhase(FLIGHT);
        stand.setPos(nail.position());
        stand.level().playSound(null, user.blockPosition(), TuskAddon.ACT2_SHOOT.get(), user.getSoundSource(), 1, 1);
        stand.setYRot(yaw);
        stand.setXRot(0);
    }

    private boolean taskBarrage(int ticks) {
        if (stand.startAssaultAction(TuskMountedBarrageAbility.NAME, new ActionTarget(target()), ActionPhase.PERFORM, ticks)) {
            return true;
        }
        stand.finishNailAssault();
        return false;
    }

    private void taskHeavy(int ticks) {
        if (!stand.startAssaultAction(TuskMountedHeavyAbility.NAME, new ActionTarget(target()), ActionPhase.WINDUP, ticks)) {
            stand.finishNailAssault();
        }
    }

    private void advance(LivingEntity target) {
        Vec3 horizontal = target == null ? direction.multiply(1, 0, 1)
                : target.position().subtract(anchor).multiply(1, 0, 1).normalize();
        if (horizontal.lengthSqr() < 0.001) {
            horizontal = direction.multiply(1, 0, 1).normalize();
        }
        double stride = target == null ? 0.12
                : Math.min(0.12, Math.max(0, target.position().subtract(anchor).horizontalDistance() - 1.15));
        Vec3 from = anchor.add(0, stand.getEyeHeight(), 0);
        Vec3 step = horizontal.scale(stride);
        if (target != null) {
            step = step.add(0, Mth.clamp(target.getY() + 0.2 - anchor.y, -0.08, 0.08), 0);
        }
        if (stand.level().clip(new ClipContext(from, from.add(step), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, stand)).getType() == HitResult.Type.MISS) {
            anchor = anchor.add(step);
        }
        stand.setPos(anchor);
        if (target != null) {
            face(target);
        } else {
            face(yaw, 0);
        }
    }

    void barrage(MountedBarrageAction action) {
        LivingEntity user = stand.getUser();
        if (user == null) {
            return;
        }

        boolean hit = false;
        if (stand.getNailPhase() == ADVANCE) {
            Vec3 eye = stand.getEyePosition();
            Vec3 origin = stand.position().add(0, 0.8, 0);
            Vec3 look = stand.getLookAngle();
            double size = StandUserSize.moveSizeScale(user);
            List<TargetContact> sector = TargetContacts.partContacts(stand.level(),
                    stand.getBoundingBox().inflate(MountedBarrageSector.RANGE * size), origin,
                    (contact, body) -> eligibleContact(user, contact, body)
                            && MountedBarrageSector.intersects(origin, look, contact.getBoundingBox(), size)
                            && SurfacePath.clear(stand.level(), eye, contact.getBoundingBox().getCenter()));
            for (TargetContact strike : sector.stream().sorted(nearestFirst()).toList()) {
                LivingEntity victim = (LivingEntity) strike.owner();
                if (!action.strikeContact(stand, strike)) {
                    continue;
                }
                hit = true;
                if (targetId == null) {
                    trackTarget(victim);
                }
                if (stand.isMountedGolden() && applied.add(victim.getUUID())) {
                    InfiniteSpinEffect.apply(victim, user, true);
                }
                Vec3 away = victim.position().subtract(stand.position()).multiply(1, 0, 1).normalize();
                victim.setDeltaMovement(away.scale(0.12).add(0, victim.getDeltaMovement().y, 0));
                victim.hurtMarked = true;
            }
        } else if (stand.getNailPhase() == PRONE_BARRAGE) {
            LivingEntity focused = target();
            if (valid(user, focused)) {
                Vec3 center = focused.getBoundingBox().getCenter();
                Vec3 eye = stand.getEyePosition();
                double sweep = PRONE_SWEEP_RANGE * StandUserSize.moveSizeScale(user);
                List<TargetContact> nearby = TargetContacts.partContacts(stand.level(),
                        focused.getBoundingBox().inflate(sweep), center,
                        (contact, body) -> body != focused && eligibleContact(user, contact, body)
                                && SurfacePath.distanceToBox(center, contact.getBoundingBox()) <= sweep
                                && SurfacePath.clear(stand.level(), eye, contact.getBoundingBox().getCenter()));
                hit = action.strike(stand, focused);
                for (TargetContact strike : nearby) {
                    hit = action.strikeContact(stand, strike) || hit;
                }
                if (focused.isAlive()) {
                    hold(focused);
                }
            }
        }
        if (!hit) {
            action.miss(stand);
        }
    }

    private boolean retarget(LivingEntity user) {
        Vec3 eye = stand.getEyePosition();
        double range = MountedBarrageSector.RANGE * StandUserSize.moveSizeScale(user);
        LivingEntity next = TargetContacts.partContacts(stand.level(),
                stand.getBoundingBox().inflate(range), eye,
                (contact, body) -> eligibleContact(user, contact, body)
                        && SurfacePath.distanceToBox(eye, contact.getBoundingBox()) <= range
                        && SurfacePath.clear(stand.level(), eye, contact.getBoundingBox().getCenter()))
                .stream().min(nearestFirst()).map(hit -> (LivingEntity) hit.owner()).orElse(null);
        if (next == null) {
            return false;
        }
        restoreSlow(target());
        trackTarget(next);
        previousSlow = null;
        heldTicks = 0;
        if (stand.getNailPhase() >= PRONE_BARRAGE) {
            saveSlow(next);
            hold(next);
            follow(next);
        } else {
            face(next);
        }
        return true;
    }

    private boolean eligibleContact(LivingEntity user, Entity contact, Entity body) {
        return body instanceof LivingEntity victim && (contact == body || contact.isPickable()) && valid(user, victim);
    }

    private Comparator<TargetContact> nearestFirst() {
        return Comparator.<TargetContact>comparingDouble(hit -> hit.contact().distanceToSqr(stand))
                .thenComparing(hit -> hit.owner().getUUID().toString());
    }

    private void trackTarget(LivingEntity target) {
        targetId = target.getUUID();
        stand.mountedTracked(target.getId());
        stand.setTaskTarget(new ActionTarget(target));
    }

    private boolean valid(LivingEntity user, LivingEntity target) {
        return target != null && target.isAlive() && !target.isRemoved() && !target.isSpectator()
                && target.isAttackable() && target.level() == stand.level() && !(target instanceof StandEntity)
                && !Act4AutoTargets.protectedTeam(user, target)
                && (!(target instanceof Player player) || !player.isCreative()
                        && (!(user instanceof Player attacker) || attacker.canHarmPlayer(player)))
                && stand.canAttackEntity(target);
    }

    private LivingEntity target() {
        return targetId != null && stand.level() instanceof ServerLevel level
                && level.getEntity(targetId) instanceof LivingEntity target ? target : null;
    }

    boolean tracks(LivingEntity target) {
        return target.getUUID().equals(targetId);
    }

    private Entity mount() {
        return mountId != null && stand.level() instanceof ServerLevel level ? level.getEntity(mountId) : null;
    }

    private void releaseRearing() {
        if (rearing != null) {
            rearing.close();
            rearing = null;
        }
    }

    private void heavy(LivingEntity target, boolean finish) {
        if (stand.getCurStandAction() instanceof MountedHeavyAction action) {
            action.strike(stand, target, finish);
        }
        if (stand.level() instanceof ServerLevel level) {
            TuskParticleEmitter.sendImpact(level, TuskAddon.GOLD_IMPACT_A.get(), stand, target.getX(),
                    target.getY() + Math.min(1, target.getBbHeight() * 0.5), target.getZ());
        }
    }

    private void saveSlow(LivingEntity target) {
        MobEffectInstance slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        previousSlow = slow != null ? new MobEffectInstance(slow) : null;
        heldTicks = 0;
    }

    private void hold(LivingEntity target) {
        if (target != null) {
            heldTicks++;
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 9, false, false, true));
            target.setDeltaMovement(0, target.getDeltaMovement().y, 0);
            target.hurtMarked = true;
        }
    }

    private void follow(LivingEntity target) {
        if (target != null) {
            Vec3 behind = direction.multiply(-1, 0, -1).normalize().scale(1.8);
            anchor = target.position().add(behind).add(0, Math.clamp(target.getBbHeight() * 0.4, 0.8, 1.2), 0);
            stand.setPos(anchor);
            face(target);
        }
    }

    private void face(LivingEntity target) {
        Vec2 angles = MathUtil.lookAngles(target.getBoundingBox().getCenter().subtract(stand.getEyePosition()));
        face(angles.y, angles.x);
    }

    private void face(float yaw, float pitch) {
        stand.setYRot(yaw);
        stand.setXRot(pitch);
        stand.yBodyRot = stand.yHeadRot = yaw;
    }

    void updatePosition() {
        if (!stand.level().isClientSide()) {
            int phase = stand.getNailPhase();
            if (phase >= PRONE_BARRAGE) {
                follow(target());
            } else if (phase == FLIGHT && nail != null) {
                stand.setPos(nail.position());
            } else if (anchor != null) {
                stand.setPos(anchor);
            }
            stand.setDeltaMovement(Vec3.ZERO);
        }
    }

    private void restoreSlow(LivingEntity target) {
        if (target == null || (previousSlow == null && heldTicks == 0) || target.hasEffect(TuskAddon.INFINITE_SPIN)) {
            return;
        }
        MobEffectInstance slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (slow != null && slow.getAmplifier() == 9 && slow.getDuration() <= 5) {
            target.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            if (previousSlow != null && (previousSlow.isInfiniteDuration() || previousSlow.getDuration() > heldTicks)) {
                int duration = previousSlow.isInfiniteDuration() ? -1 : previousSlow.getDuration() - heldTicks;
                target.addEffect(new MobEffectInstance(previousSlow.getEffect(), duration, previousSlow.getAmplifier(),
                        previousSlow.isAmbient(), previousSlow.isVisible(), previousSlow.showIcon()));
            }
        }
    }

    void clear() {
        restoreSlow(target());
        releaseRearing();
        if (nail != null) {
            nail.discard();
        }
        nail = null;
        targetId = null;
        mountId = null;
        previousSlow = null;
        heldTicks = 0;
        applied.clear();
        introOffset = null;
        anchor = null;
        direction = null;
        flightEnd = null;
    }
}
