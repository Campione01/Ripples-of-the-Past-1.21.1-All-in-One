package rotp.addons.twoh;

import java.util.function.BooleanSupplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.stand.StandSkillWalls;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.HitResultUtil;

final class TwohProjectileErasure {
    static final TagKey<EntityType<?>> ERASABLE = TagKey.create(Registries.ENTITY_TYPE,
            TheWorldOverHeavenAddon.id("erasable_projectiles"));
    static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE,
            TheWorldOverHeavenAddon.id("overwrite/immune"));

    private TwohProjectileErasure() {}

    static void register(IEventBus bus, BooleanSupplier enabled) {
        bus.addListener(EntityTickEvent.Post.class, event -> {
            if (event.getEntity() instanceof StandEntity stand && stand.level() instanceof ServerLevel level
                    && enabled.getAsBoolean() && stand.getUser() instanceof ServerPlayer holder
                    && isActiveTwoh(stand, holder)) {
                if (stand.isStandBlocking()) {
                    var box = stand.getBoundingBox().expandTowards(Vec3.directionFromRotation(0, stand.getYRot()));
                    level.getEntities(stand, box, entity -> erasable(entity, stand, holder)).forEach(Entity::discard);
                }
                else if (isBarraging(stand)) {
                    eraseInBarrage(level, stand, holder);
                }
            }
        });
        bus.addListener(ProjectileImpactEvent.class, event -> {
            if (event.getProjectile().level() instanceof ServerLevel && enabled.getAsBoolean()) {
                onImpact(event);
            }
        });
    }

    private static boolean isActiveTwoh(StandEntity stand, ServerPlayer holder) {
        var power = StandPower.get(holder);
        return holder.isAlive() && !holder.isSpectator() && stand.isAlive() && stand.level() == holder.level()
                && TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())
                && power != null && power.getSummonedStandEntity() == stand;
    }

    private static boolean isBarraging(StandEntity stand) {
        return stand.getCurStandAction() instanceof StandEntityBarrage barrage && barrage.getPhase() == ActionPhase.PERFORM;
    }

    private static void eraseInBarrage(ServerLevel level, StandEntity stand, ServerPlayer holder) {
        // The core strikes along the Stand's aim with its actual interaction reach. Its regular
        // target picker excludes non-pickable projectiles, so test those boxes against the same geometry.
        Vec3 from = stand.getEyePosition();
        Vec3 ray = stand.getLookAngle().normalize().scale(stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE));
        Vec3 to = from.add(ray);
        HitResult wall = StandSkillWalls.wallsHideEntities(stand)
                ? HitResultUtil.clipBlocks(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, stand), level)
                : null;
        Vec3 end = wall != null && wall.getType() != HitResult.Type.MISS ? wall.getLocation() : to;
        double reachSq = from.distanceToSqr(end);
        double precision = StandEntityPunchAbility.aimAssist(holder) ? stand.getPrecision() : 0;
        for (Entity entity : level.getEntities(stand, stand.getBoundingBox().expandTowards(ray).inflate(1),
                candidate -> erasable(candidate, stand, holder))) {
            AABB box = entity.getBoundingBox();
            AABB aimedBox = HitResultUtil.standPrecisionTargetHitbox(box.inflate(entity.getPickRadius()), precision);
            if (box.distanceToSqr(from) <= reachSq
                    && (aimedBox.contains(from) || aimedBox.clip(from, end).isPresent())) {
                entity.discard();
            }
        }
    }

    private static void onImpact(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)) {
            return;
        }
        StandEntity stand;
        ServerPlayer holder;
        if (hit.getEntity() instanceof StandEntity target && target.getUser() instanceof ServerPlayer owner) {
            stand = target;
            holder = owner;
        }
        else if (hit.getEntity() instanceof ServerPlayer owner) {
            var power = StandPower.get(owner);
            stand = power != null ? power.getSummonedStandEntity() : null;
            holder = owner;
        }
        else {
            return;
        }
        var projectile = event.getProjectile();
        if (stand != null && isActiveTwoh(stand, holder) && (stand.isStandBlocking() || isBarraging(stand))
                && erasable(projectile, stand, holder)) {
            event.setCanceled(true);
            projectile.discard();
        }
    }

    private static boolean erasable(Entity entity, StandEntity stand, ServerPlayer holder) {
        // The pinned core's DamagingEntity extends Projectile.
        return entity.isAlive() && (entity instanceof Projectile || entity.getType().is(ERASABLE))
                && !entity.getType().is(IMMUNE) && !ownedByHolder(entity, stand, holder)
                && !StandProof.carriesProtected(entity);
    }

    private static boolean ownedByHolder(Entity entity, StandEntity stand, ServerPlayer holder) {
        if (entity instanceof Projectile projectile && (projectile.ownedBy(holder) || projectile.ownedBy(stand))) {
            return true;
        }
        if (entity instanceof OwnableEntity ownable && holder.getUUID().equals(ownable.getOwnerUUID())) {
            return true;
        }
        Entity owner = entity instanceof TraceableEntity traceable ? traceable.getOwner()
                : entity instanceof OwnableEntity ownable ? ownable.getOwner() : null;
        return owner == holder || owner == stand || owner instanceof StandEntity ownerStand && ownerStand.getUser() == holder;
    }
}
