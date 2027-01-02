package rotp.addons.scr.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.world.StandingPlaces;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.scr.SilverChariotRequiemAddon;
import rotp.addons.scr.ability.ChariotDarkAuraAbility;
import rotp.addons.scr.entity.SilverChariotRequiemEntity;
import rotp.addons.scr.state.RequiemSoulState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class RequiemSoulService {
    public static final int PULSE_INTERVAL_TICKS = 20;
    public static final int SLUMBER_TICKS = 100;
    public static final int MAX_SLUMBER_TICKS = 200;
    public static final int SOUL_LINK_TICKS = 1200;
    public static final int SOURCE_GRACE_TICKS = 40;
    public static final int REENTRY_COOLDOWN_TICKS = 200;
    public static final int MAX_TARGETS_PER_PULSE = 32;

    private RequiemSoulService() {}

    /** The sleep and the exchange come with the held Dream Aura alone, over its reach; the Stand merely out does neither. */
    public static void tickStand(
            SilverChariotRequiemEntity stand) {
        if (!(stand.level() instanceof ServerLevel level)
                || stand.tickCount % PULSE_INTERVAL_TICKS != 0) {
            return;
        }
        LivingEntity owner = stand.getUser();
        if (owner == null
                || !owner.isAlive()
                || owner.isRemoved()) {
            return;
        }
        if (SilverChariotRequiemAddon.activeStand(owner) != stand) {
            clearBySource(stand, level);
            return;
        }
        if (!ChariotDarkAuraAbility.isHeldBy(stand)) {
            return;
        }

        List<LivingEntity> candidates =
                new ArrayList<>(level.getEntitiesOfClass(
                        LivingEntity.class,
                        owner.getBoundingBox().inflate(ChariotDarkAuraAbility.range(owner)),
                        target -> canEnterField(
                                stand, owner, target)));
        candidates.sort(
                Comparator.comparingDouble(
                                (LivingEntity target) ->
                                        stand.distanceToSqr(target))
                        .thenComparing(
                                target -> target.getUUID()
                                        .toString()));

        int admitted = 0;
        for (LivingEntity target : candidates) {
            RequiemSoulState state =
                    SilverChariotRequiemAddon.soulState(target);
            if (state.canEnterField()
                    && admitted < MAX_TARGETS_PER_PULSE) {
                state.beginSlumber(
                        stand.getUUID(), owner.getUUID());
                admitted++;
            }
        }

        List<LivingEntity> ready = candidates.stream()
                .filter(target -> isReadyForExchange(
                        stand, target))
                .toList();
        for (int i = 0; i + 1 < ready.size(); i += 2) {
            exchangePair(
                    stand, ready.get(i), ready.get(i + 1));
        }
    }

    public static void tickTarget(LivingEntity target) {
        RequiemSoulState state =
                SilverChariotRequiemAddon.soulState(target);
        state.tickPhase();
        if (!state.isActive()) {
            if (state.cooldownTicks() <= 0) {
                target.removeData(SilverChariotRequiemAddon.SOUL_STATE);
            }
            return;
        }

        if (isProof(target, target.level() instanceof ServerLevel level && state.sourceOwnerId() != null
                && level.getEntity(state.sourceOwnerId()) instanceof LivingEntity owner ? owner : null)) {
            clearStateAndPartner(target, state);
            return;
        }

        SilverChariotRequiemEntity source =
                resolveSource(target, state);
        if (source == null && !ownerStillHoldsTheStand(target, state)) {
            if (state.markSourceMissing()
                    >= SOURCE_GRACE_TICKS) {
                clearStateAndPartner(target, state);
            }
            return;
        }
        state.markSourcePresent();
        // With the Stand recalled no field reaches anyone new; who is in it stays, to the end of his own timers.
        if (source != null) {
            LivingEntity owner = source.getUser();
            if (owner == null
                    || !canRemainInField(source, owner, target)) {
                clearStateAndPartner(target, state);
                return;
            }
        }

        if (state.isSlumbering()) {
            // once the aura is let go nobody is exchanged any more, and a sleeper wakes as his sleep is over
            int sleepTicks = source != null && ChariotDarkAuraAbility.isHeldBy(source)
                    ? MAX_SLUMBER_TICKS : SLUMBER_TICKS;
            if (state.phaseTicks() > sleepTicks) {
                clearStateAndPartner(target, state);
                return;
            }
            enforceSlumber(target);
            return;
        }
        if (state.linkTicks() <= 0) {
            clearStateAndPartner(target, state);
            return;
        }
        if (!hasValidPartner(target, state)) {
            state.clear(REENTRY_COOLDOWN_TICKS);
            return;
        }
        target.addEffect(new MobEffectInstance(
                MobEffects.CONFUSION,
                5,
                0,
                false,
                false,
                false));
    }

    public static void clearOnDeath(LivingEntity target) {
        clearOnDeparture(target);
    }

    public static void clearOnDeparture(LivingEntity target) {
        ServerLevel level =
                target.level() instanceof ServerLevel serverLevel
                        ? serverLevel
                        : null;
        clearOnDeparture(target, level);
    }

    public static void clearOnDeparture(
            LivingEntity target, ServerLevel level) {
        if (!target.hasData(SilverChariotRequiemAddon.SOUL_STATE)) {
            return;
        }
        RequiemSoulState state =
                SilverChariotRequiemAddon.soulState(target);
        clearStateAndPartner(target, state, level);
    }

    public static void clearBySource(
            SilverChariotRequiemEntity stand,
            ServerLevel level) {
        UUID sourceId = stand.getUUID();
        LivingEntity center = stand.getUser() != null ? stand.getUser() : stand;
        double reach = Math.max(ChariotDarkAuraAbility.RANGE, ChariotDarkAuraAbility.range(center));
        List<LivingEntity> targets =
                level.getEntitiesOfClass(
                        LivingEntity.class,
                        center.getBoundingBox().inflate(reach),
                        target -> !(target instanceof StandEntity)
                                && target.hasData(SilverChariotRequiemAddon.SOUL_STATE)
                                && sourceId.equals(
                                        SilverChariotRequiemAddon
                                                .soulState(target)
                                                .sourceStandId()));
        for (LivingEntity target : targets) {
            clearStateAndPartner(
                    target,
                    SilverChariotRequiemAddon.soulState(target),
                    level);
        }
    }

    /**
     * The end of one creature's state when a Stand nullification reaches it (R773 SC1). The exchange of a pair moved
     * their places and their health, so the pair swaps them back if both bodies fit. Both states end even if neither
     * body can move. The creature that nullifies is not moved.
     */
    public static void clearByNullification(
            LivingEntity target,
            LivingEntity nullifier,
            ServerLevel level) {
        RequiemSoulState state =
                SilverChariotRequiemAddon.soulState(target);
        if (state.isExchanged()
                && target != nullifier
                && hasValidPartner(target, state)
                && level.getEntity(state.partnerId())
                        instanceof LivingEntity partner
                && partner != nullifier) {
            swapBodies(target, partner);
        }
        clearStateAndPartner(target, state, level);
    }

    /** Whether another power keeps the field from this soul. Only asks: the field meets the same being every tick. */
    private static boolean isProof(LivingEntity target, @Nullable LivingEntity owner) {
        return PowerEffectImmunity.isProtected(target)
                && PowerEffectImmunity.test(new PowerEffectImmunity.Query(target, owner, PowerClass.STAND,
                SilverChariotRequiemAddon.SILVER_CHARIOT_REQUIEM.getId(), PowerEffectImmunity.Kind.CONTROL,
                PowerEffectImmunity.Intent.HARMFUL, false, null)) != PowerEffectImmunity.Verdict.PASS;
    }

    private static boolean canEnterField(
            SilverChariotRequiemEntity stand,
            LivingEntity owner,
            LivingEntity target) {
        if (target == owner
                || target == stand
                || target instanceof StandEntity
                || !target.isAlive()
                || target.isRemoved()
                || target.isSpectator()
                || isProof(target, owner)
                || ChariotDarkAuraAbility.isOwnSide(owner, target)
                || owner.distanceToSqr(target)
                        > Mth.square(ChariotDarkAuraAbility.range(owner))) {
            return false;
        }
        return !(target instanceof Player player)
                || !player.isCreative();
    }

    private static boolean canRemainInField(
            SilverChariotRequiemEntity stand,
            LivingEntity owner,
            LivingEntity target) {
        return canEnterField(stand, owner, target);
    }

    private static boolean isReadyForExchange(
            SilverChariotRequiemEntity stand,
            LivingEntity target) {
        RequiemSoulState state =
                SilverChariotRequiemAddon.soulState(target);
        return state.isSlumbering()
                && stand.getUUID().equals(
                        state.sourceStandId())
                && state.phaseTicks() >= SLUMBER_TICKS;
    }

    private static boolean ownerStillHoldsTheStand(
            LivingEntity target, RequiemSoulState state) {
        if (!(target.level() instanceof ServerLevel level)
                || state.sourceOwnerId() == null
                || !(level.getEntity(state.sourceOwnerId())
                        instanceof LivingEntity owner)
                || !owner.isAlive()
                || owner.isRemoved()) {
            return false;
        }
        StandPower power = StandPower.get(owner);
        return power != null
                && power.hasPower()
                && power.getPowerType()
                        == SilverChariotRequiemAddon.SILVER_CHARIOT_REQUIEM.get();
    }

    private static SilverChariotRequiemEntity resolveSource(
            LivingEntity target, RequiemSoulState state) {
        if (!(target.level() instanceof ServerLevel level)
                || state.sourceStandId() == null
                || state.sourceOwnerId() == null) {
            return null;
        }
        Entity sourceEntity =
                level.getEntity(state.sourceStandId());
        if (!(sourceEntity
                instanceof SilverChariotRequiemEntity source)
                || !source.isAlive()
                || source.isRemoved()
                || source.getUser() == null
                || !state.sourceOwnerId().equals(
                        source.getUser().getUUID())
                || SilverChariotRequiemAddon.activeStand(
                        source.getUser()) != source) {
            return null;
        }
        return source;
    }

    private static void enforceSlumber(LivingEntity target) {
        target.addEffect(new MobEffectInstance(
                MobEffects.MOVEMENT_SLOWDOWN,
                5,
                10,
                false,
                false,
                false));
        target.addEffect(new MobEffectInstance(
                MobEffects.WEAKNESS,
                5,
                4,
                false,
                false,
                false));
        target.addEffect(new MobEffectInstance(
                MobEffects.DARKNESS,
                5,
                0,
                false,
                false,
                false));
        Vec3 motion = target.getDeltaMovement();
        target.setDeltaMovement(
                0.0D, Math.min(0.0D, motion.y), 0.0D);
        target.setSprinting(false);
        target.hasImpulse = true;

        if (target instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setTarget(null);
        }
        EntityActionInstance action =
                LivingComponentAction.getCurEntityAction(target);
        if (action != null) {
            action.startRecovery();
        }
        // the target's own Stand actions, the time stop among them, run in
        // its Stand-power slot, apart from its own slot
        EntityActionInstance standPowerAction =
                LivingComponentAction.getCurEntityAction(
                        target, PowerClass.STAND);
        if (standPowerAction != null && standPowerAction != action) {
            standPowerAction.startRecovery();
        }
    }

    private static void exchangePair(
            SilverChariotRequiemEntity stand,
            LivingEntity first,
            LivingEntity second) {
        if (first == second
                || first.level() != second.level()
                || !first.isAlive()
                || !second.isAlive()) {
            return;
        }
        RequiemSoulState firstState =
                SilverChariotRequiemAddon.soulState(first);
        RequiemSoulState secondState =
                SilverChariotRequiemAddon.soulState(second);
        if (!firstState.isSlumbering()
                || !secondState.isSlumbering()
                || !stand.getUUID().equals(
                        firstState.sourceStandId())
                || !stand.getUUID().equals(
                        secondState.sourceStandId())) {
            return;
        }

        if (!swapBodies(first, second)) {
            return;
        }
        firstState.markExchanged(
                second.getUUID(), SOUL_LINK_TICKS);
        secondState.markExchanged(
                first.getUUID(), SOUL_LINK_TICKS);
        notifyExchange(first, second);
        notifyExchange(second, first);
    }

    private static boolean swapBodies(LivingEntity first, LivingEntity second) {
        EntityDimensions firstSize = first.getDimensions(Pose.STANDING);
        EntityDimensions secondSize = second.getDimensions(Pose.STANDING);
        // An opening beside one body may be the other's only landing. Try the next pair before giving up.
        Vec3[] secondFeet = new Vec3[1];
        Vec3 firstFeet = StandingPlaces.find(first.level(), first, firstSize, second.position(), first.getY(),
                1, 1, 1, feet -> {
                    AABB firstBox = firstSize.makeBoundingBox(feet);
                    secondFeet[0] = StandingPlaces.find(second.level(), second, secondSize, first.position(),
                            second.getY(), 1, 1, 1, other -> !firstBox.intersects(secondSize.makeBoundingBox(other)));
                    return secondFeet[0] != null;
                });
        if (firstFeet == null) {
            // An exchange between swimmers may have no floor on either side.
            firstFeet = second.position();
            secondFeet[0] = first.position();
            if (!canSwimAt(first, firstSize, firstFeet)
                    || !canSwimAt(second, secondSize, secondFeet[0])) {
                return false;
            }
        }
        BodySnapshot firstBody = BodySnapshot.capture(first);
        BodySnapshot secondBody = BodySnapshot.capture(second);
        secondBody.applyTo(first, firstFeet);
        firstBody.applyTo(second, secondFeet[0]);
        return true;
    }

    /** Who can drown keeps their eyes above the water, unless they are diving already. */
    private static boolean canSwimAt(LivingEntity body, EntityDimensions size, Vec3 feet) {
        return StandingPlaces.isClear(body.level(), body, size, feet, body.getY())
                || body.isEyeInFluid(FluidTags.WATER)
                        && StandingPlaces.freeWithoutLava(body.level(), body, size, feet, body.getY());
    }

    private static void notifyExchange(
            LivingEntity entity, LivingEntity partner) {
        if (entity instanceof ServerPlayer player) {
            player.displayClientMessage(
                    Component.translatable(
                            "rotp_silver_chariot_requiem"
                                    + ".soul_exchange",
                            partner.getDisplayName()),
                    true);
        }
    }

    private static boolean hasValidPartner(
            LivingEntity target, RequiemSoulState state) {
        if (!(target.level() instanceof ServerLevel level)
                || state.partnerId() == null) {
            return false;
        }
        Entity partnerEntity =
                level.getEntity(state.partnerId());
        if (!(partnerEntity instanceof LivingEntity partner)
                || partner instanceof StandEntity
                || !partner.isAlive()
                || partner.isRemoved()) {
            return false;
        }
        RequiemSoulState partnerState =
                SilverChariotRequiemAddon.soulState(partner);
        return partnerState.isExchanged()
                && target.getUUID().equals(
                        partnerState.partnerId())
                && state.sourceStandId() != null
                && state.sourceStandId().equals(
                        partnerState.sourceStandId());
    }

    private static void clearStateAndPartner(
            LivingEntity target, RequiemSoulState state) {
        ServerLevel level =
                target.level() instanceof ServerLevel serverLevel
                        ? serverLevel
                        : null;
        clearStateAndPartner(target, state, level);
    }

    private static void clearStateAndPartner(
            LivingEntity target,
            RequiemSoulState state,
            ServerLevel level) {
        UUID partnerId = state.partnerId();
        if (partnerId != null && level != null) {
            Entity partnerEntity = level.getEntity(partnerId);
            if (partnerEntity instanceof LivingEntity partner
                    && !(partner instanceof StandEntity)) {
                RequiemSoulState partnerState =
                        SilverChariotRequiemAddon
                                .soulState(partner);
                if (target.getUUID().equals(
                        partnerState.partnerId())) {
                    partnerState.clear(
                            REENTRY_COOLDOWN_TICKS);
                }
            }
        }
        state.clear(REENTRY_COOLDOWN_TICKS);
    }

    private record BodySnapshot(
            float yaw,
            float pitch,
            Vec3 motion,
            float healthRatio,
            float absorption,
            int air,
            int fireTicks) {
        private static BodySnapshot capture(
                LivingEntity entity) {
            return new BodySnapshot(
                    entity.getYRot(),
                    entity.getXRot(),
                    entity.getDeltaMovement(),
                    entity.getHealth()
                            / Math.max(
                                    1.0F,
                                    entity.getMaxHealth()),
                    entity.getAbsorptionAmount(),
                    entity.getAirSupply(),
                    entity.getRemainingFireTicks());
        }

        private void applyTo(LivingEntity entity, Vec3 feet) {
            entity.teleportTo(feet.x, feet.y, feet.z);
            entity.setYRot(yaw);
            entity.setXRot(pitch);
            entity.setYHeadRot(yaw);
            entity.yBodyRot = yaw;
            entity.setDeltaMovement(motion);
            entity.setHealth(Mth.clamp(
                    healthRatio * entity.getMaxHealth(),
                    1.0F,
                    entity.getMaxHealth()));
            entity.setAbsorptionAmount(
                    Math.max(0.0F, absorption));
            entity.setAirSupply(air);
            entity.setRemainingFireTicks(
                    Math.max(0, fireTicks));
            entity.hasImpulse = true;
        }
    }
}
