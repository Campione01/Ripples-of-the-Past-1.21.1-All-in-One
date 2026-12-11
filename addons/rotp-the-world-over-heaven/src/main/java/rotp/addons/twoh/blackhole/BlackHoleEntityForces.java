package rotp.addons.twoh.blackhole;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.api.BlackHoleEvent;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowMotion;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

final class BlackHoleEntityForces {
    private static final ResourceLocation ABILITY = TheWorldOverHeavenAddon.id("black_hole");
    private static final ResourceLocation CORPSE_REMAINS = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "corpse_remains");
    private static final TagKey<EntityType<?>> IMMUNE_ENTITIES = TagKey.create(Registries.ENTITY_TYPE,
            TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final int DAMAGE_INTERVAL = 10;
    private static final double PROJECTILE_SPEED_LIMIT = 5;
    private static final Map<LivingEntity, Long> LAST_PULSE = new WeakHashMap<>();

    private BlackHoleEntityForces() {}

    static boolean supported(Entity entity) {
        if (entity instanceof LivingEntity) {
            return !(entity instanceof StandEntity);
        }
        if (entity instanceof AbstractArrow arrow && (arrow.inGround || arrow.isNoPhysics())) {
            return false;
        }
        return canCrossHorizon(entity) || entity instanceof ItemEntity || entity instanceof AbstractArrow
                || entity instanceof DamagingEntity
                || entity instanceof Boat || entity instanceof AbstractMinecart;
    }

    static boolean canCrossHorizon(Entity entity) {
        Class<? extends Entity> kind = entity.getClass();
        return kind == ItemEntity.class || kind == ExperienceOrb.class || kind == PrimedTnt.class
                || entity instanceof Projectile projectile && vanillaProjectile(projectile);
    }

    private static boolean vanillaProjectile(Projectile projectile) {
        if (!"minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType()).getNamespace())) {
            return false;
        }
        if (projectile instanceof AbstractArrow arrow) {
            return !arrow.inGround && !arrow.isNoPhysics();
        }
        return projectile instanceof ThrowableProjectile || projectile instanceof AbstractHurtingProjectile;
    }

    static boolean exempt(BlackHoleRuntime.ActiveHole state, Entity entity) {
        if (!entity.isAlive() || entity == state.owner || entity instanceof StandEntity
                || entity instanceof BlackHoleEntity || entity.isSpectator() || entity.getType().is(IMMUNE_ENTITIES)
                || CreatureBonds.isBondedTo(entity, state.owner.getUUID())) {
            return true;
        }
        return entity instanceof Player player && (player.isCreative()
                || !state.level.getServer().isPvpAllowed() || !state.owner.canHarmPlayer(player));
    }

    /** Applies one granted native simulation step. The flight token records where that step actually began. */
    static @Nullable Flight apply(Entity entity, List<BlackHoleRuntime.ActiveHole> holes, long now, boolean fixture) {
        if (holes.isEmpty() || !supported(entity) || entity.isRemoved() || TimeStopState.shouldFreezeOnServer(entity)) {
            return null;
        }
        Vec3 position = entity.position();
        AABB body = entity.getBoundingBox();
        Vec3 point = body.getCenter();
        float fieldRate = entity instanceof Player
                ? EntityTimeRates.fieldRate(EntityTimeRates.Channel.MOTION, entity) : EntityTimeRates.NO_RATE;
        Player fieldPlayer = Float.isNaN(fieldRate) ? null : (Player) entity;
        Vec3 motion = fieldPlayer == null ? entity.getDeltaMovement() : TimeFlowMotion.velocityInVanillaUnits(fieldPlayer);
        if (!BlackHolePhysics.finite(position) || !BlackHolePhysics.finite(point) || !BlackHolePhysics.finite(motion)) {
            return null;
        }
        double rate = fieldPlayer != null ? fieldRate
                : entity instanceof Player ? EntityTimeRates.rate(EntityTimeRates.Channel.MOTION, entity) : 1;
        if (!Double.isFinite(rate) || rate <= 0) {
            return null;
        }
        boolean canCapture = canCrossHorizon(entity);
        double captureReach = fixture ? 0 : motion.length() + 0.5;
        boolean boss = entity instanceof LivingEntity && BossLikeEntities.is(entity);
        Vec3 acceleration = Vec3.ZERO;
        double drag = 0;
        double speedLimit = 0;
        double damageFactor = 0;
        BlackHoleRuntime.ActiveHole damageHole = null;
        List<BlackHoleRuntime.ActiveHole> captureHoles = null;
        boolean examinedCarrier = false;
        for (var state : holes) {
            if (!state.working() || state.level != entity.level() || state.frozen()) {
                continue;
            }
            Vec3 centre = state.hole.position();
            if (!BlackHolePhysics.finite(centre)) {
                continue;
            }
            Vec3 towards = centre.subtract(point);
            double distance = towards.length();
            boolean inPull = distance <= state.hole.pullRadius();
            boolean inCore = entity instanceof LivingEntity && distance <= state.hole.coreRadius();
            boolean nearHorizon = canCapture && distance <= state.captureRadius() + captureReach;
            if ((!inPull && !inCore && !nearHorizon) || exempt(state, entity)) {
                continue;
            }
            if (!(entity instanceof LivingEntity) && !examinedCarrier) {
                if (protectedCarrier(entity)) {
                    return null;
                }
                examinedCarrier = true;
            }
            if (!allows(state, entity) || !state.working() || !entity.isAlive()) {
                continue;
            }
            double strength = BlackHolePhysics.strength(state.hole.age());
            if (inCore && (fixture ? state.hole.age() % DAMAGE_INTERVAL == 0 : state.pulseTick == now)) {
                double factor = BlackHolePhysics.tidalFactor(point, body, centre, state.hole.coreRadius(),
                        state.captureRadius(), strength);
                if (factor > damageFactor || factor != 0 && factor == damageFactor
                        && damageHole != null && state.hole.getId() < damageHole.hole.getId()) {
                    damageFactor = factor;
                    damageHole = state;
                }
            }
            if ((!inPull && !nearHorizon) || !allowsDisplacement(state, entity)) {
                continue;
            }
            if (nearHorizon) {
                if (captureHoles == null) {
                    captureHoles = new ArrayList<>();
                }
                captureHoles.add(state);
            }
            if (inPull) {
                double resistance = 1;
                if (entity instanceof LivingEntity living) {
                    resistance -= Mth.clamp(state.tuning.knockbackResistanceScale()
                            * living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0, 0.5);
                }
                if (boss) {
                    resistance *= Math.min(0.25, state.tuning.bossPullFactor());
                }
                acceleration = acceleration.add(BlackHolePhysics.acceleration(towards, strength).scale(resistance));
                double looseDrag = entity instanceof Projectile ? 0.008
                        : entity instanceof ItemEntity || entity instanceof ExperienceOrb || entity instanceof PrimedTnt
                                ? 0.08 : 0;
                drag = Math.max(drag, looseDrag / (1 + distance * distance * 0.0625));
                speedLimit = Math.max(speedLimit, state.tuning.maxPullSpeed());
            }
        }

        if (damageHole != null && entity instanceof LivingEntity living && damageHole.working()
                && (fixture || LAST_PULSE.getOrDefault(living, Long.MIN_VALUE) != now)) {
            if (!fixture) {
                LAST_PULSE.put(living, now);
            }
            float damage = (float) (damageFactor * TwohConfig.value(TwohConfig.BLACK_HOLE_DAMAGE));
            if (damage > 0) {
                BlackHoleRuntime.hurt(living, damageHole.source(BlackHoleRuntime.CORE), damage);
            }
        }
        if (!entity.isAlive()) {
            return null;
        }
        Flight flight = captureHoles == null ? null : new Flight(position, body, captureHoles);
        if (flight != null && capture(entity, flight, Vec3.ZERO, false)) {
            return null;
        }

        if (speedLimit > 0 && (acceleration.lengthSqr() > 0 || drag > 0)) {
            Vec3 delta = fieldPlayer != null
                    ? BlackHolePhysics.clampLength(acceleration, BlackHolePhysics.MAX_ACCELERATION).scale(rate)
                    : BlackHolePhysics.clampLength(acceleration.scale(rate), BlackHolePhysics.MAX_ACCELERATION);
            Vec3 slowed = motion.scale(Math.exp(-drag));
            double cap = entity instanceof Projectile ? Math.max(speedLimit, PROJECTILE_SPEED_LIMIT) : speedLimit;
            Vec3 result = boundedAddition(slowed, delta, Math.max(motion.length(), cap));
            if (!result.equals(motion) && BlackHolePhysics.finite(result)) {
                if (fieldPlayer != null) {
                    TimeFlowMotion.setImpulse(fieldPlayer, result);
                    fieldPlayer.hasImpulse = true;
                    if (fieldPlayer instanceof ServerPlayer) {
                        fieldPlayer.hurtMarked = true;
                    }
                } else {
                    BlackHoleRuntime.velocity(entity, result);
                }
            }
        }
        return fixture ? null : flight;
    }

    static void afterStep(Entity entity, Flight flight) {
        if (entity.isAlive() && canCrossHorizon(entity)) {
            capture(entity, flight, entity.position().subtract(flight.origin()), false);
        }
    }

    static boolean beforeImpact(Projectile projectile, Flight flight, Vec3 hitLocation) {
        return projectile.isAlive() && canCrossHorizon(projectile)
                && capture(projectile, flight, hitLocation.subtract(flight.origin()), true);
    }

    private static boolean capture(Entity entity, Flight flight, Vec3 step, boolean nativeHitAtEnd) {
        if (!BlackHolePhysics.finite(step)) {
            return false;
        }
        BlackHoleRuntime.ActiveHole winner = null;
        double first = Double.POSITIVE_INFINITY;
        Vec3 point = flight.bounds().getCenter();
        for (var state : flight.holes()) {
            if (!state.working() || state.frozen() || state.level != entity.level()) {
                continue;
            }
            double entry = BlackHolePhysics.firstHorizon(point, step, state.hole.position(), state.captureRadius());
            if (!Double.isFinite(entry) || nativeHitAtEnd && entry >= 1
                    || entry > first || entry == first && winner != null && state.hole.getId() >= winner.hole.getId()) {
                continue;
            }
            var wall = BlackHolePhysics.firstBlock(state.level, flight.bounds(), step, entry, CollisionContext.of(entity));
            if (wall.fraction() > entry) {
                winner = state;
                first = entry;
            }
        }
        if (winner == null || !winner.working() || protectedCarrier(entity) || !allowsDisplacement(winner, entity)) {
            return false;
        }
        entity.discard();
        if (!entity.isRemoved()) {
            return false;
        }
        Vec3 hit = first == 0 ? flight.origin() : flight.origin().add(step.scale(first));
        String kind = entity instanceof ItemEntity ? "item" : entity instanceof Projectile ? "projectile" : "other";
        winner.swallowed(entity, hit, kind);
        return true;
    }

    private static boolean protectedCarrier(Entity entity) {
        if (CORPSE_REMAINS.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))) {
            return true;
        }
        if (entity instanceof ItemEntity item && !TwohConfig.value(TwohConfig.BLACK_HOLE_SWALLOWS_PLAYER_ITEMS)
                && item.getPersistentData().getBoolean(BlackHoleRuntime.PROTECTED_PLAYER_DROP)) {
            return true;
        }
        return StandProof.carriesProtected(entity);
    }

    private static boolean allows(BlackHoleRuntime.ActiveHole state, Entity target) {
        return !state.pullVetoes.computeIfAbsent(target.getUUID(), id -> NeoForge.EVENT_BUS
                .post(new BlackHoleEvent.Pull(state.owner, state.hole, target)).isCanceled());
    }

    private static boolean allowsDisplacement(BlackHoleRuntime.ActiveHole state, Entity target) {
        if (!displacementVerdict(state, target)) {
            return false;
        }
        return !target.isVehicle() || target.getSelfAndPassengers().skip(1)
                .noneMatch(passenger -> exempt(state, passenger) || !displacementVerdict(state, passenger));
    }

    private static boolean displacementVerdict(BlackHoleRuntime.ActiveHole state, Entity target) {
        if (target instanceof LivingEntity living && TwohWorldRules.deniesHostileOverwrite(state.owner, living)) {
            return false;
        }
        return !PowerEffectImmunity.isProtected(target)
                || PowerEffectImmunity.test(new PowerEffectImmunity.Query(target, state.owner, PowerClass.STAND,
                ABILITY, PowerEffectImmunity.Kind.DISPLACEMENT, PowerEffectImmunity.Intent.HARMFUL, false, state.hole))
                == PowerEffectImmunity.Verdict.PASS;
    }

    private static Vec3 boundedAddition(Vec3 motion, Vec3 acceleration, double speedLimit) {
        Vec3 result = motion.add(acceleration);
        if (result.lengthSqr() <= speedLimit * speedLimit) {
            return result;
        }
        double a = acceleration.lengthSqr();
        double b = motion.dot(acceleration);
        double headroom = Math.max(0, speedLimit * speedLimit - motion.lengthSqr());
        double discriminant = b * b + a * headroom;
        if (!(a > 0) || !Double.isFinite(discriminant)) {
            return motion;
        }
        double fraction = Mth.clamp((Math.sqrt(discriminant) - b) / a, 0, 1);
        return motion.add(acceleration.scale(fraction));
    }

    record Flight(Vec3 origin, AABB bounds, List<BlackHoleRuntime.ActiveHole> holes) {}
}
