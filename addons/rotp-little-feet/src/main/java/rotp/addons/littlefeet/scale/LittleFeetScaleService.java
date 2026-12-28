package rotp.addons.littlefeet.scale;

import static rotp.addons.littlefeet.scale.LittleFeetScaleContributor.SELF_SHRINK;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;

import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.scale.BodyScaleMath;

import rotp.addons.littlefeet.LittleFeetAddon;
import rotp.addons.littlefeet.scale.LittleFeetScaleContributor.SelfShrink;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import virtuoel.pehkui.api.ScaleData;

public final class LittleFeetScaleService {
    public static final float MIN_SCALE =
            LittleFeetScaleMath.MIN_SCALE;
    public static final float TARGET_SHRINK_STEP =
            LittleFeetScaleMath.TARGET_SHRINK_STEP;
    public static final int TARGET_SHRINK_INTERVAL =
            LittleFeetScaleMath.TARGET_SHRINK_INTERVAL;
    public static final float SELF_SLOW_STEP =
            LittleFeetScaleMath.SELF_SLOW_STEP;

    private static final LittleFeetScaleOwnership OWNERSHIP =
            new LittleFeetScaleOwnership();
    private static final Set<LivingEntity> PENDING_JOIN_REFRESH =
            Collections.synchronizedSet(
                    Collections.newSetFromMap(new WeakHashMap<>()));

    private LittleFeetScaleService() {}

    private static boolean serverBody(LivingEntity entity) {
        return !entity.level().isClientSide() && !(entity instanceof StandEntity);
    }

    public static void shrinkAfterHit(
            LivingEntity owner, LivingEntity hitTarget) {
        if (owner.level().isClientSide()
                || hitTarget == null
                || !owner.isAlive()) {
            return;
        }
        LivingEntity target = canonicalTarget(hitTarget);
        if (target == owner || !serverBody(target) || !target.isAlive()) {
            return;
        }

        UUID ownerId = owner.getUUID();
        UUID targetId = target.getUUID();
        Object stand = standOf(owner);
        // A hit before the owner's tick after a Stand change.
        if (OWNERSHIP.isStandReplaced(ownerId, stand)) {
            clearOwner(owner);
        }
        long now = target.level().getGameTime();
        long deadline = now + TARGET_SHRINK_INTERVAL;
        if (!OWNERSHIP.track(ownerId, targetId, deadline)
                && OWNERSHIP.isAdapting(targetId, now)) {
            OWNERSHIP.advance(ownerId, targetId, deadline);
        }
        OWNERSHIP.bindStand(ownerId, stand);
    }

    public static void setSelfSmall(LivingEntity user) {
        if (serverBody(user)) {
            setSelfScale(user, MIN_SCALE);
            playShrinkSound(user);
        }
    }

    public static void setSelfNormal(LivingEntity user) {
        if (serverBody(user)) {
            setSelfScale(user, 1.0F);
        }
    }

    public static void changeSelfSlowly(
            LivingEntity user, boolean shrinking) {
        if (!serverBody(user)) {
            return;
        }
        SelfShrink active = user.getExistingDataOrNull(SELF_SHRINK);
        float current = active != null ? active.self() : 1.0F;
        setSelfScale(user, LittleFeetScaleMath.nextSelfScale(current, shrinking));
    }

    public static void growNearest(LivingEntity owner) {
        Set<UUID> targetIds =
                OWNERSHIP.targets(owner.getUUID());
        if (targetIds.isEmpty()) {
            return;
        }
        MinecraftServer server = owner.getServer();
        LivingEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (UUID targetId : new ArrayList<>(targetIds)) {
            LivingEntity target = findLiving(server, targetId);
            if (target == null) {
                removeTargetId(targetId);
                continue;
            }
            if (target.level() == owner.level()) {
                double distance = owner.distanceToSqr(target);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = target;
                }
            }
        }
        if (nearest != null) {
            clearLease(owner.getUUID(), nearest);
        }
    }

    public static void growAll(LivingEntity owner) {
        clearOwner(owner);
    }

    public static void tickLiving(LivingEntity living) {
        if (!serverBody(living)) {
            return;
        }
        if (PENDING_JOIN_REFRESH.remove(living)) {
            LittleFeetScaleTypes.scale().getScaleData(living).onUpdate();
        }

        Set<LittleFeetScaleOwnership.TargetLease> leases =
                OWNERSHIP.leases(living.getUUID());
        if (!leases.isEmpty()) {
            tickTarget(living, leases);
        }

        if (OWNERSHIP.hasOwner(living.getUUID())
                && (!LittleFeetAddon.isLittleFeetUser(living)
                        || OWNERSHIP.isStandReplaced(
                                living.getUUID(), standOf(living)))) {
            clearOwner(living);
        }
        if (!LittleFeetAddon.isLittleFeetUser(living)) {
            if (living.hasData(SELF_SHRINK)) {
                setSelfNormal(living);
            }
            if (!OWNERSHIP.hasTarget(living.getUUID()) && currentTargetScale(living) < 1.0F) {
                resetScale(living);
            }
        }
    }

    public static void onEntityJoin(LivingEntity living) {
        if (!serverBody(living)) {
            return;
        }
        // Clear old saved flags before tracking, but defer collision-sensitive
        // dimension callbacks until the entity can tick after chunk insertion.
        ScaleData data = LittleFeetScaleTypes.scale().getScaleData(living);
        if (living.hasData(SELF_SHRINK)) {
            living.removeData(SELF_SHRINK);
        }
        if (!data.isReset()) {
            data.resetScale(false);
            PENDING_JOIN_REFRESH.add(living);
        }
    }

    public static void clearEntity(LivingEntity living) {
        if (!serverBody(living)) {
            return;
        }
        PENDING_JOIN_REFRESH.remove(living);
        clearTarget(living);
        clearOwner(living);
    }

    /**
     * Ends the sizes another owner made, for a Stand nullification: every lease of an owner that casters does not name,
     * and the shrink of a user who made himself small, unless casters names him. The leases of the casters, and those a
     * user holds on others, stay; a creature a caster's lease still cuts keeps the size it has (the cuts share one size).
     *
     * @return whether the creature was smaller than its own size, or than the shrink it keeps, and is back at it
     */
    public static boolean releaseResizedByOthers(
            LivingEntity living, Predicate<UUID> casters) {
        if (!serverBody(living)) {
            return false;
        }
        UUID id = living.getUUID();
        float before = effectiveScale(living);
        boolean released = false;
        for (LittleFeetScaleOwnership.TargetLease lease
                : OWNERSHIP.leases(id)) {
            if (!casters.test(lease.ownerId())) {
                OWNERSHIP.remove(lease.ownerId(), id);
                released = true;
            }
        }
        boolean selfSmall = living.hasData(SELF_SHRINK);
        boolean endsSelf = selfSmall && !casters.test(id);
        if (!released && !endsSelf) {
            return false;
        }
        PENDING_JOIN_REFRESH.remove(living);
        if (OWNERSHIP.hasTarget(id)) {
            if (endsSelf) {
                setSelfNormal(living);
            }
            return false;
        }
        if (selfSmall && !endsSelf) {
            setTargetScale(living, 1.0F);
            return effectiveScale(living) > before;
        }
        resetScale(living);
        return before < 1.0F;
    }

    public static void clearRuntimeState() {
        PENDING_JOIN_REFRESH.clear();
        OWNERSHIP.clear();
    }

    public static boolean isOwnedTarget(LivingEntity target) {
        return OWNERSHIP.hasTarget(
                canonicalTarget(target).getUUID());
    }

    public static int ownedTargetCount(LivingEntity owner) {
        return OWNERSHIP.targetCount(owner.getUUID());
    }

    private static void tickTarget(
            LivingEntity target,
            Set<LittleFeetScaleOwnership.TargetLease> leases) {
        MinecraftServer server = target.getServer();
        if (!target.isAlive()) {
            clearTarget(target);
            return;
        }

        long now = target.level().getGameTime();
        for (LittleFeetScaleOwnership.TargetLease state : leases) {
            LivingEntity owner =
                    findLiving(server, state.ownerId());
            if (owner == null
                    || !owner.isAlive()
                    || !LittleFeetAddon.isLittleFeetUser(owner)
                    || OWNERSHIP.isStandReplaced(
                            state.ownerId(), standOf(owner))) {
                OWNERSHIP.remove(
                        state.ownerId(), target.getUUID());
                setTargetScale(target, 1.0F);
                continue;
            }
            if (now < state.nextShrinkTick()) {
                continue;
            }
            float current = currentTargetScale(target);
            if (current > MIN_SCALE) {
                setTargetScale(
                        target,
                        LittleFeetScaleMath.nextTargetShrink(
                                current));
                playShrinkSound(target);
            }
            OWNERSHIP.advance(
                    state.ownerId(),
                    target.getUUID(),
                    now + TARGET_SHRINK_INTERVAL);
        }
    }

    private static void clearOwner(LivingEntity owner) {
        Set<UUID> targetIds =
                OWNERSHIP.removeOwner(owner.getUUID());
        if (targetIds.isEmpty()) {
            return;
        }
        MinecraftServer server = owner.getServer();
        for (UUID targetId : targetIds) {
            LivingEntity target = findLiving(server, targetId);
            if (target != null) {
                setTargetScale(target, 1.0F);
            }
        }
    }

    private static void clearTarget(LivingEntity target) {
        OWNERSHIP.removeTarget(target.getUUID());
        resetScale(target);
    }

    private static void clearLease(
            UUID ownerId, LivingEntity target) {
        OWNERSHIP.remove(ownerId, target.getUUID());
        setTargetScale(target, 1.0F);
    }

    private static void removeTargetId(UUID targetId) {
        OWNERSHIP.removeTarget(targetId);
    }

    // The core swaps this object on every Stand change
    // (StandPower.setStandInstance), e.g. /stand give ... true.
    private static Object standOf(LivingEntity owner) {
        StandPower power = StandPower.get(owner);
        return power != null
                ? power.getStandInstance().orElse(null)
                : null;
    }

    private static LivingEntity canonicalTarget(
            LivingEntity target) {
        if (target instanceof StandEntity stand
                && stand.getUser() != null) {
            return stand.getUser();
        }
        return target;
    }

    static boolean stepScaleRecovery(LivingEntity user, float maxStep) {
        if (!serverBody(user) || !(maxStep > 0)) {
            return false;
        }
        SelfShrink active = user.getExistingDataOrNull(SELF_SHRINK);
        UUID id = user.getUUID();
        if (active == null && !OWNERSHIP.hasTarget(id)) {
            return false;
        }
        float actual = LittleFeetScaleTypes.scale().getScaleData(user).getScale();
        if (actual >= 1.0F) {
            return false;
        }
        float next = BodyScaleMath.towardOne(actual, maxStep);
        if (!(next > actual)) {
            return false;
        }
        float target = active != null ? active.target() : actual;
        if (next >= 1.0F) {
            if (target < 1.0F) {
                releaseTargetByAdaptation(user);
            } else {
                setSelfNormal(user);
            }
        } else {
            // A single paid step raises the smaller size. Neither source can hold it below that step.
            float self = active != null ? active.self() : 1.0F;
            applyScales(user, Math.max(self, next), Math.max(target, next));
            if (next > target) {
                OWNERSHIP.markRecoveryStep(id, user.level().getGameTime());
            }
        }
        return true;
    }

    private static void releaseTargetByAdaptation(LivingEntity target) {
        PENDING_JOIN_REFRESH.remove(target);
        clearTarget(target);
    }

    private static LivingEntity findLiving(
            MinecraftServer server, UUID entityId) {
        if (server == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(entityId);
            if (entity instanceof LivingEntity living) {
                return living;
            }
        }
        return null;
    }

    private static float effectiveScale(LivingEntity entity) {
        SelfShrink active = entity.getExistingDataOrNull(SELF_SHRINK);
        return active != null ? Math.min(active.self(), active.target())
                : LittleFeetScaleTypes.scale().getScaleData(entity).getTargetScale();
    }

    private static float currentTargetScale(LivingEntity entity) {
        SelfShrink active = entity.getExistingDataOrNull(SELF_SHRINK);
        return active != null ? active.target() : LittleFeetScaleTypes.scale().getScaleData(entity).getScale();
    }

    private static void setSelfScale(LivingEntity user, float scale) {
        float target = OWNERSHIP.hasTarget(user.getUUID()) ? currentTargetScale(user) : 1.0F;
        applyScales(user, scale, target);
    }

    static void setTargetScale(LivingEntity entity, float requestedScale) {
        SelfShrink active = entity.getExistingDataOrNull(SELF_SHRINK);
        applyScales(entity, active != null ? active.self() : 1.0F,
                LittleFeetScaleMath.clampScale(requestedScale));
    }

    private static void applyScales(LivingEntity entity, float self, float target) {
        float scale = Math.min(self, target);
        if (scale >= 1.0F) {
            resetScale(entity);
            return;
        }
        if (self < 1.0F) {
            SelfShrink shrink = new SelfShrink(self, target);
            if (!shrink.equals(entity.getExistingDataOrNull(SELF_SHRINK))) {
                entity.setData(SELF_SHRINK, shrink);
            }
        } else if (entity.hasData(SELF_SHRINK)) {
            entity.removeData(SELF_SHRINK);
        }

        // Keep persistence at Pehkui's null default. Toggling it races the LAN packet encoder.
        ScaleData data = LittleFeetScaleTypes.scale().getScaleData(entity);
        if (data.getBaseScale() != scale || data.getTargetScale() != scale) {
            data.setScaleTickDelay(1);
            data.setScale(scale);
        }
    }

    private static void resetScale(LivingEntity entity) {
        if (entity.hasData(SELF_SHRINK)) {
            entity.removeData(SELF_SHRINK);
        }
        ScaleData data = LittleFeetScaleTypes.scale().getScaleData(entity);
        if (!data.isReset()) {
            data.resetScale();
        }
    }

    private static void playShrinkSound(LivingEntity target) {
        target.playSound(
                LittleFeetAddon.LITTLE_FEET_SHRINK2.get(),
                1.0F,
                1.0F);
    }
}
