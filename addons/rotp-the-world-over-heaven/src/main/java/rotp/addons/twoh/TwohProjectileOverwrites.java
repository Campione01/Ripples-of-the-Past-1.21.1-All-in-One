package rotp.addons.twoh;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Kind;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class TwohProjectileOverwrites {
    private static final TagKey<EntityType<?>> OBJECTS = TagKey.create(Registries.ENTITY_TYPE,
            TheWorldOverHeavenAddon.id("overwrite/objects"));
    private static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE,
            TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final double CONTACT_REACH = 2;
    private static RealmPricing realmPricing = (player, target, mode, permanent) -> new RealmQuote(1, Optional.empty());

    private TwohProjectileOverwrites() {}

    public static void register(IEventBus modBus) {
        var gameBus = NeoForge.EVENT_BUS;
        TwohProjectileStasis.register(modBus, gameBus);
        TwohInviolability.register(gameBus);
    }

    public static void setRealmPricing(RealmPricing pricing) {
        realmPricing = Objects.requireNonNull(pricing);
    }

    @FunctionalInterface
    public interface RealmPricing {
        RealmQuote quote(ServerPlayer player, Entity target, RealmPrice mode, boolean permanent);
    }

    public record RealmQuote(double factor, Optional<UUID> binding) {}

    public static boolean areaReverse(ServerPlayer player, OverwriteOperationDefinition definition) {
        return definition.handler() == Handler.PROJECTILE && definition.kind() == Kind.EVENT
                && areaRadius(TwohCorpseLimits.limitsFor(player, definition.id())) > 0;
    }

    private static double areaRadius(Limits limits) {
        return limits.number("area_radius", 0);
    }

    public static @Nullable Target targetKind(Entity entity) {
        if (entity instanceof Projectile) {
            return Target.PROJECTILE;
        }
        if (entity instanceof ItemEntity) {
            return Target.ITEM_ENTITY;
        }
        if (entity instanceof Boat || entity instanceof AbstractMinecart || entity instanceof PrimedTnt
                || entity instanceof EndCrystal || entity.getType().is(OBJECTS)) {
            return Target.OBJECT;
        }
        return null;
    }

    public static @Nullable Entity aimTarget(ServerPlayer player, StandEntity stand, OverwriteOperationDefinition definition) {
        Entity aiming = aiming(player, stand);
        Vec3 from = aiming.getEyePosition();
        double reach = from.distanceTo(stand.getEyePosition()) + CONTACT_REACH + 1;
        Vec3 to = from.add(aiming.getViewVector(1).scale(reach));
        var level = player.serverLevel();
        Vec3 clipped = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, aiming))
                .getLocation();
        var hit = ProjectileUtil.getEntityHitResult(level, aiming, from, clipped, new AABB(from, clipped).inflate(1),
                entity -> targetKind(entity) != null && inContact(player, stand, entity)
                        && (definition.handler() == Handler.RESTORE_TRUTH
                                ? TwohProjectileStasis.restorable(player, entity) != null
                                : definition.targets().contains(targetKind(entity))), 0.15F);
        return hit == null ? null : hit.getEntity();
    }

    public static Plan prepare(ServerPlayer player, StandEntity stand, @Nullable Entity target,
            OverwriteOperationDefinition definition, double magnitude, String option, String shape, boolean permanent) {
        return prepare(player, stand, target, definition, magnitude, option, shape, permanent,
                caster -> TwohCorpseLimits.limitsFor(caster, definition.id()));
    }

    static Plan prepare(ServerPlayer player, StandEntity stand, @Nullable Entity target,
            OverwriteOperationDefinition definition, double magnitude, String option, String shape, boolean permanent,
            Function<ServerPlayer, Limits> resolveLimits) {
        var rules = TwohOverwriteView.rules();
        if (!rules.allowProjectileOverwrite()) {
            return Plan.refuse(Code.DISABLED);
        }
        if (definition.handler() == Handler.NEGATE_ATTACKS) {
            if (target != player) {
                return Plan.refuse(Code.WRONG_TARGET);
            }
            Code code = OverwriteAvailability.check(definition, new Facts(Target.SELF), rules, magnitude, option, shape);
            if (code != Code.OK) {
                return Plan.refuse(code);
            }
            if (TwohInviolability.process(player) != null) {
                return Plan.refuse(Code.ALREADY_EXISTS);
            }
            return Plan.ready(player, TwohInviolability.openingCost(player, definition), List.of(player),
                    () -> TwohInviolability.start(player, stand, definition, resolveLimits));
        }
        if (definition.handler() != Handler.PROJECTILE) {
            return Plan.refuse(Code.WRONG_TARGET);
        }
        Code enabled = OverwriteAvailability.checkEnabled(definition, rules, magnitude);
        if (enabled != Code.OK) {
            return Plan.refuse(enabled);
        }
        double radius = areaRadius(resolveLimits.apply(player));
        if (definition.kind() == Kind.EVENT && radius > 0) {
            Code code = OverwriteAvailability.check(definition, new Facts(Target.PROJECTILE), rules, magnitude, option, shape);
            return code == Code.OK ? prepareAreaReverse(player, stand, definition, permanent, radius, resolveLimits)
                    : Plan.refuse(code);
        }
        if (target == null || !target.isAlive()) {
            return Plan.refuse(Code.TARGET_LOST);
        }
        var kind = targetKind(target);
        if (kind == null) {
            return Plan.refuse(Code.WRONG_TARGET);
        }
        Code code = OverwriteAvailability.check(definition, new Facts(kind, false, false, true,
                target.getType().is(IMMUNE) ? Code.IMMUNE : Code.OK), rules, magnitude, option, shape);
        if (code != Code.OK) {
            return Plan.refuse(code);
        }
        if (!inContact(player, stand, target)) {
            return Plan.refuse(Code.OUT_OF_REACH);
        }
        if (TwohProjectileStasis.state(target) != null) {
            return Plan.refuse(Code.ALREADY_EXISTS);
        }
        var realm = realmPricing.quote(player, target, definition.realmPrice(), permanent);
        long cost = quote(definition.baseCost(), realm.factor()).souls();
        if (definition.kind() == Kind.STATE) {
            if (!withinStasisQuota(player, resolveLimits.apply(player))) {
                return Plan.refuse(Code.LIMIT_REACHED);
            }
            return Plan.ready(player, cost, List.of(target), () -> inContact(player, stand, target)
                    && withinStasisQuota(player, resolveLimits.apply(player))
                    && TwohProjectileStasis.freeze(player, target, definition.id(), cost, realm.binding()));
        }
        if (!(target instanceof Projectile projectile)) {
            return Plan.refuse(Code.WRONG_TARGET);
        }
        return Plan.ready(player, cost, List.of(projectile), () -> {
            if (!inContact(player, stand, projectile) || !redirectable(projectile) || areaRadius(resolveLimits.apply(player)) > 0) {
                return false;
            }
            redirect(player, stand, projectile);
            return true;
        });
    }

    public static Plan prepareRestore(ServerPlayer player, StandEntity stand, @Nullable Entity target,
            OverwriteOperationDefinition definition, @Nullable UUID record, boolean permanent) {
        if (definition.handler() != Handler.RESTORE_TRUTH || target == null || !target.isAlive()) {
            return Plan.refuse(Code.TARGET_LOST);
        }
        var enabled = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), 0);
        if (enabled != Code.OK) {
            return Plan.refuse(enabled);
        }
        if (!inContact(player, stand, target)) {
            return Plan.refuse(Code.OUT_OF_REACH);
        }
        var state = TwohProjectileStasis.restorable(player, target);
        if (state == null || !state.id().equals(record)) {
            return Plan.refuse(Code.NO_PERMISSION);
        }
        double realm = realmPricing.quote(player, target, definition.realmPrice(), permanent).factor();
        var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
        long cost = formula.restoreTruth(state.soulsPaid(), TwohConfig.value(TwohConfig.RESTORE_OWN_FACTOR),
                realm, multiplier()).souls();
        return Plan.ready(player, cost, List.of(target),
                () -> inContact(player, stand, target) && TwohProjectileStasis.restore(target, state.id()));
    }

    public static boolean apply(ServerPlayer player, Plan plan) {
        return plan.caster == player && plan.effect != null && plan.effect.getAsBoolean();
    }

    private static Plan prepareAreaReverse(ServerPlayer player, StandEntity stand, OverwriteOperationDefinition definition,
            boolean permanent, double radius, Function<ServerPlayer, Limits> resolveLimits) {
        var targets = player.serverLevel().getEntitiesOfClass(Projectile.class, stand.getBoundingBox().inflate(radius),
                projectile -> stand.distanceToSqr(projectile) <= radius * radius && redirectable(projectile));
        if (targets.isEmpty()) {
            return Plan.refuse(Code.TARGET_LOST);
        }
        var cost = OverwriteCost.Price.FREE;
        for (var projectile : targets) {
            double realm = realmPricing.quote(player, projectile, definition.realmPrice(), permanent).factor();
            cost = cost.plus(quote(definition.baseCost(), realm));
        }
        return Plan.ready(player, cost.souls(), targets, () -> {
            double currentRadius = areaRadius(resolveLimits.apply(player));
            if (currentRadius <= 0 || targets.stream().anyMatch(projectile -> !redirectable(projectile)
                    || projectile.level() != stand.level() || stand.distanceToSqr(projectile) > currentRadius * currentRadius)) {
                return false;
            }
            targets.forEach(projectile -> redirect(player, stand, projectile));
            return true;
        });
    }

    private static boolean inContact(ServerPlayer player, StandEntity stand, Entity target) {
        return target.isAlive() && !target.isSpectator() && stand.isAlive() && target.level() == player.level()
                && target.getBoundingBox().distanceToSqr(stand.getEyePosition()) <= CONTACT_REACH * CONTACT_REACH
                && stand.hasLineOfSight(target);
    }

    private static boolean withinStasisQuota(ServerPlayer player, Limits limits) {
        long stasis = TwohProjectileStasis.authoredCount(player);
        double cap = limits.number("max_concurrent", 8);
        return stasis < cap && !OverwriteStates.authorLimitReached(player, stasis);
    }

    private static boolean redirectable(Projectile projectile) {
        return projectile.isAlive() && !projectile.getType().is(IMMUNE) && TwohProjectileStasis.state(projectile) == null;
    }

    private static void redirect(ServerPlayer player, StandEntity stand, Projectile projectile) {
        Entity previous = projectile.getOwner();
        Entity aiming = aiming(player, stand);
        Vec3 direction = previous != null && previous != player && previous != stand && previous.isAlive()
                && previous.level() == projectile.level()
                ? previous.getBoundingBox().getCenter().subtract(projectile.position()) : aiming.getViewVector(1);
        if (direction.lengthSqr() < 1.0E-8) {
            direction = aiming.getViewVector(1);
        }
        float speed = (float) projectile.getDeltaMovement().length();
        projectile.setOwner(player);
        projectile.leftOwner = false;
        if (projectile instanceof AbstractArrow arrow) {
            arrow.inGround = false;
            arrow.shakeTime = 0;
        }
        projectile.shoot(direction.x, direction.y, direction.z, speed >= 1.0E-4F ? speed : 1, 0);
    }

    private static Entity aiming(ServerPlayer player, StandEntity stand) {
        return stand.aimsWithoutUser() ? stand : player;
    }

    private static double multiplier() {
        return TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING);
    }

    private static OverwriteCost.Price quote(double base, double realm) {
        var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
        return formula.price(base, 1, 1, 1, false, realm, multiplier());
    }

    public static final class Plan {
        private final Code code;
        private final long cost;
        private final List<Entity> targets;
        private final @Nullable ServerPlayer caster;
        private final @Nullable BooleanSupplier effect;

        private Plan(Code code, long cost, List<Entity> targets, @Nullable ServerPlayer caster,
                @Nullable BooleanSupplier effect) {
            this.code = code;
            this.cost = cost;
            this.targets = targets;
            this.caster = caster;
            this.effect = effect;
        }

        public Code code() { return code; }

        public long cost() { return cost; }

        public List<Entity> targets() { return targets; }

        private static Plan refuse(Code code) {
            return new Plan(code, 0, List.of(), null, null);
        }

        private static Plan ready(ServerPlayer caster, long cost, List<? extends Entity> targets, BooleanSupplier effect) {
            return new Plan(Code.OK, cost, List.copyOf(targets), caster, effect);
        }
    }
}
