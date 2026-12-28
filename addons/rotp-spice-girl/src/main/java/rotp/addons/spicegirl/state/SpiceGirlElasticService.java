package rotp.addons.spicegirl.state;

import java.util.UUID;

import rotp.addons.spicegirl.SpiceGirlAddon;
import rotp.addons.spicegirl.entity.SpiceGirlStandEntity;
import rotp.core.api.stand.StandUserSize;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class SpiceGirlElasticService {
    public static final double APPLICATION_RANGE = 10.0D;
    public static final int MAX_DURATION_TICKS = 750;
    public static final int MAX_AMPLIFIER = 1;
    public static final double MAX_WATER_ASCENT = 0.25D;

    private SpiceGirlElasticService() {}

    public static boolean apply(
            ServerPlayer owner,
            SpiceGirlStandEntity stand,
            LivingEntity target,
            int requestedDuration,
            int requestedAmplifier) {
        if (!(owner.level() instanceof ServerLevel level)
                || stand != SpiceGirlAddon.activeStand(owner)
                || target == null
                || !target.isAlive()
                || target.isRemoved()
                || target.level() != level
                || target instanceof Player player
                        && player.getAbilities().instabuild
                || stand.distanceToSqr(target)
                        > APPLICATION_RANGE * APPLICATION_RANGE
                                * Mth.square(StandUserSize.of(stand).rangeScale())) {
            return false;
        }

        clearTarget(target);

        int duration = Mth.clamp(
                requestedDuration, 1, MAX_DURATION_TICKS);
        int amplifier = Mth.clamp(
                requestedAmplifier, 0, MAX_AMPLIFIER);
        UUID generation = UUID.randomUUID();
        long expiresAt = level.getGameTime() + duration;

        SpiceGirlAddon.targetState(target).apply(
                owner.getUUID(),
                stand.getUUID(),
                generation,
                level.dimension().location(),
                expiresAt,
                amplifier);
        if (!target.addEffect(new MobEffectInstance(
                SpiceGirlAddon.BOUNCE,
                duration,
                amplifier,
                false,
                true,
                true))) {
            clearTarget(target);
            return false;
        }
        // The source remembers the latest application only. Each target expires independently.
        SpiceGirlAddon.sourceState(owner).link(
                target.getUUID(),
                stand.getUUID(),
                generation,
                level.dimension().location(),
                expiresAt);
        return true;
    }

    public static boolean isElastic(LivingEntity target) {
        return validate(target) != null;
    }

    public static ElasticTargetState validate(
            LivingEntity target) {
        if (target == null
                || target.level().isClientSide()
                || !target.hasData(SpiceGirlAddon.ELASTIC_TARGET)) {
            return null;
        }
        ElasticTargetState targetState =
                SpiceGirlAddon.targetState(target);
        if (!(target.level() instanceof ServerLevel level)
                || !targetState.isActive()
                || !target.isAlive()
                || target.isRemoved()
                || !target.hasEffect(SpiceGirlAddon.BOUNCE)
                || level.getGameTime() >= targetState.expiresAt()
                || !level.dimension().location().equals(
                        targetState.dimension())) {
            clearTarget(target);
            return null;
        }

        return targetState;
    }

    public static void tickTarget(LivingEntity target) {
        if (validate(target) == null || !target.isInWater()) {
            return;
        }
        Vec3 movement = target.getDeltaMovement();
        if (movement.y < MAX_WATER_ASCENT) {
            target.setDeltaMovement(
                    movement.x,
                    Math.min(
                            MAX_WATER_ASCENT,
                            movement.y + 0.08D),
                    movement.z);
            target.hurtMarked = true;
        }
        target.fallDistance = 0.0F;
    }

    public static void validateOwner(ServerPlayer owner) {
        if (!owner.hasData(SpiceGirlAddon.ELASTIC_SOURCE)) {
            return;
        }
        ElasticSourceState source =
                SpiceGirlAddon.sourceState(owner);
        if (!source.isActive()) {
            return;
        }
        if (!(owner.level() instanceof ServerLevel level)
                || !owner.isAlive()
                || owner.isRemoved()
                || owner.isSpectator()
                || !level.dimension().location().equals(
                        source.dimension())
                || level.getGameTime() >= source.expiresAt()) {
            source.clear();
            return;
        }
        Entity target = level.getEntity(source.targetUuid());
        if (!(target instanceof LivingEntity living)
                || !living.hasData(SpiceGirlAddon.ELASTIC_TARGET)
                || !SpiceGirlAddon.targetState(living).matches(
                        owner.getUUID(), source.standUuid(), source.generationUuid())) {
            source.clear();
        }
    }

    public static boolean clearOwner(ServerPlayer owner) {
        return owner != null
                && owner.hasData(SpiceGirlAddon.ELASTIC_SOURCE)
                && SpiceGirlAddon.sourceState(owner).clear();
    }

    public static boolean clearTarget(LivingEntity target) {
        if (target == null
                || !target.hasData(
                        SpiceGirlAddon.ELASTIC_TARGET)) {
            return false;
        }
        ElasticTargetState targetState =
                SpiceGirlAddon.targetState(target);
        UUID ownerUuid = targetState.ownerUuid();
        UUID generationUuid = targetState.generationUuid();
        boolean changed = targetState.clear();
        target.removeEffect(SpiceGirlAddon.BOUNCE);
        MinecraftServer server = target.getServer();
        ServerPlayer owner = server != null && ownerUuid != null
                ? server.getPlayerList().getPlayer(ownerUuid)
                : null;
        if (owner != null
                && owner.hasData(
                        SpiceGirlAddon.ELASTIC_SOURCE)
                && SpiceGirlAddon.sourceState(owner)
                        .matchesTarget(
                                target.getUUID(),
                                generationUuid)) {
            SpiceGirlAddon.sourceState(owner).clear();
        }
        return changed;
    }
}
