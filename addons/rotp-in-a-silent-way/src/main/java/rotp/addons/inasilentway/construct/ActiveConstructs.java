package rotp.addons.inasilentway.construct;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.world.FinishedChunks;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Server-level attachment. The cap follows the caster even when a released sound travels out of view. */
@EventBusSubscriber(modid = InASilentWayAddon.MOD_ID)
public final class ActiveConstructs {
    // The letter can be tilted. Its ordinary collision box is only as tall as a platform.
    private static final double SHIELD_RADIUS = KanaConstruct.SIZE / Math.sqrt(2.0D);
    private final Set<KanaConstruct> shields = new HashSet<>();
    private final List<Entity> limited = new ArrayList<>();
    private final Map<Projectile, Reflection> reflections = new WeakHashMap<>();

    private record Reflection(Vec3 point, Vec3 end, Vec3 fullEnd) {}

    static void track(ServerLevel level, Entity entity) {
        ActiveConstructs active = level.getData(ConstructAbilities.ACTIVE.get());
        if (entity instanceof KanaConstruct kana && !kana.isPlatform()) {
            active.shields.add(kana);
        } else {
            active.limited.add(entity);
        }
    }

    static boolean full(ServerLevel level, LivingEntity user, ConstructAbility.Mode mode) {
        if (mode == ConstructAbility.Mode.DEFLECT || !level.hasData(ConstructAbilities.ACTIVE.get())) {
            return false;
        }
        int count = 0;
        for (Entity entity : level.getData(ConstructAbilities.ACTIVE.get()).limited) {
            boolean counted = switch (mode) {
                case PLATFORM -> entity instanceof KanaConstruct step && step.getOwner() == user;
                case HOMUNCULUS -> entity instanceof SoundHomunculus chaser && chaser.ownedBy(user);
                default -> false;
            };
            if (counted && entity.isAlive() && ++count >= 2) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void remove(EntityLeaveLevelEvent event) {
        Entity entity = event.getEntity();
        if ((entity instanceof KanaConstruct || entity instanceof SoundHomunculus)
                && event.getLevel() instanceof ServerLevel level && level.hasData(ConstructAbilities.ACTIVE.get())) {
            ActiveConstructs active = level.getData(ConstructAbilities.ACTIVE.get());
            active.shields.remove(entity);
            active.limited.remove(entity);
        }
    }

    static boolean canDeflect(Projectile shot, Supplier<KanaConstruct> shield) {
        return !SpinPiercing.pierces(shot)
                && (!(shot instanceof ModdedProjectileEntity special) || special.canBeDeflected(shield.get()));
    }

    // Sample the projectile's own step, after time-stop cancellation and before impact. A fast nail can
    // cross the entire shield and hit its user between two ticks of the shield itself.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeFlight(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Projectile shot) || !(shot.level() instanceof ServerLevel level)
                || !level.hasData(ConstructAbilities.ACTIVE.get())) {
            return;
        }
        ActiveConstructs active = level.getData(ConstructAbilities.ACTIVE.get());
        if (active.shields.isEmpty() || !shot.isAlive() || shot.getDeltaMovement().lengthSqr() < 1.0E-10) {
            return;
        }
        double largest = 0;
        for (KanaConstruct shield : active.shields) largest = Math.max(largest, shield.scale());
        AABB sweep = shot.getBoundingBox().expandTowards(shot.getDeltaMovement()).inflate(SHIELD_RADIUS * largest);
        KanaConstruct nearest = null;
        Vec3 point = null;
        for (KanaConstruct shield : level.getEntitiesOfClass(KanaConstruct.class, sweep, active.shields::contains)) {
            Vec3 hit = shield.intersection(shot);
            if (hit != null && (point == null || shot.distanceToSqr(hit) < shot.distanceToSqr(point))
                    && canDeflect(shot, () -> shield)) {
                nearest = shield;
                point = hit;
            }
        }
        if (nearest == null) {
            return;
        }
        var path = new AABB(shot.position(), point);
        if (path.maxY < level.getMinBuildHeight() || path.minY >= level.getMaxBuildHeight()
                || !FinishedChunks.areReady(level, BlockPos.containing(path.minX, path.minY, path.minZ),
                        BlockPos.containing(path.maxX, path.maxY, path.maxZ))
                || level.clip(new ClipContext(shot.position(), point, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, shot)).getType() == HitResult.Type.BLOCK
                || ProjectileUtil.getEntityHitResult(level, shot, shot.position(), point,
                        shot.getBoundingBox().expandTowards(point.subtract(shot.position())).inflate(1.0D),
                        target -> target.canBeHitByProjectile() && !(target instanceof KanaConstruct)
                                && !(target instanceof StandEntity) && target != shot.getOwner()) != null) {
            return;
        }
        // The projectile's tick uses full velocity for damage, drag and gravity. Only its remaining
        // displacement and collision reach are shorter on the tick when it reaches the letter.
        Vec3 normal = nearest.normal();
        Vec3 velocity = shot.getDeltaMovement();
        Vec3 reflected = velocity.subtract(normal.scale(2.0D * velocity.dot(normal)));
        double remaining = Math.max(0.0D, 1.0D - shot.position().distanceTo(point) / velocity.length());
        active.reflections.put(shot, new Reflection(point, point.add(reflected.scale(remaining)), point.add(reflected)));
        shot.setPos(point);
        shot.setDeltaMovement(reflected);
        shot.hasImpulse = true;
        shot.hurtMarked = true;
        if (shot instanceof ModdedProjectileEntity special) {
            special.setIsDeflected(reflected, point);
        }
    }

    @Nullable
    private static Reflection reflection(Projectile shot, boolean finish) {
        if (!(shot.level() instanceof ServerLevel level) || !level.hasData(ConstructAbilities.ACTIVE.get())) return null;
        var paths = level.getData(ConstructAbilities.ACTIVE.get()).reflections;
        return finish ? paths.remove(shot) : paths.get(shot);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void limitImpact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        Reflection path = reflection(shot, false);
        if (path == null) return;
        HitResult hit = event.getRayTraceResult();
        if (hit instanceof EntityHitResult entityHit) {
            // ProjectileUtil stores the victim's position, which can lie beyond the actual contact.
            float scale = shot instanceof ModdedProjectileEntity special ? special.getSizeScale() : 1.0F;
            AABB box = entityHit.getEntity().getBoundingBox().inflate(0.3F * scale);
            if (box.contains(path.point()) || box.clip(path.point(), path.end()).isPresent()) return;
        }
        if (path.point().distanceToSqr(hit.getLocation()) > path.point().distanceToSqr(path.end()) + 1.0E-8) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void afterFlight(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Projectile shot)) return;
        Reflection path = reflection(shot, true);
        if (path != null && shot.isAlive() && shot.position().distanceToSqr(path.fullEnd()) < 1.0E-8) {
            shot.setPos(path.end());
        }
    }

    @SubscribeEvent
    public static void nullify(StandNullificationEvent.Others event) {
        // Homunculi use the core's DamagingEntity answer.
        ServerLevel level = event.getLevel();
        for (KanaConstruct kana : level.getEntitiesOfClass(KanaConstruct.class, event.getRegion())) {
            if (!event.isInRange(kana) || event.isCastersOwn(kana)) {
                continue;
            }
            if (kana.isPlatform()) {
                AABB top = kana.getBoundingBox().move(0.0D, KanaConstruct.THICKNESS * kana.scale(), 0.0D);
                for (LivingEntity rider : level.getEntitiesOfClass(LivingEntity.class, top)) {
                    if (rider.onGround() && Math.abs(rider.getY() - top.minY) < 0.01D) {
                        event.protectLanding(rider);
                    }
                }
            }
            kana.discard();
        }
    }
}
