package rotp.addons.novemberrain.ability;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.NovemberRainStandEntity;
import rotp.addons.novemberrain.NovemberRainZones;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandEntity;

@EventBusSubscriber(modid = NovemberRainAddon.MOD_ID)
public final class RainCurtain {
    private static final TagKey<EntityType<?>> UNDEFLECTABLE = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("rotp_nr", "undeflectable"));
    private static final int INFINITE_SPIN = 3;
    private static final double DOWN = 0.85D;
    private static final double OUT = Math.sqrt(1.0D - DOWN * DOWN);

    private RainCurtain() {}

    static void tick(StandEntity stand, LivingEntity user, boolean directional) {
        boolean protectsUser = NovemberRainZones.isProtectingUser(stand, user);
        LivingEntity companion = stand instanceof NovemberRainStandEntity nr ? nr.followedTarget() : null;
        for (Entity entity : stand.level().getEntities(stand, NovemberRainZones.bounds(stand))) {
            if (entity == user || entity == companion || !entity.isAlive() || !(entity instanceof Projectile || entity instanceof LivingEntity)
                    || directional && !RainShieldAbility.covers(stand, entity.position())
                    || !NovemberRainZones.canStrike(stand, entity)) {
                continue;
            }
            if (entity instanceof Projectile shot) {
                // An exposed user can still be inside the radius. Let the shot reach its actual
                // victim. If a companion is in front of the user, onImpact still protects them.
                if (protectsUser || !aimedAt(shot, user) || companion != null && aimedAt(shot, companion)
                        && shot.distanceToSqr(companion) < shot.distanceToSqr(user)) {
                    deflect(stand, shot);
                }
            }
            else if (entity instanceof LivingEntity living && attacker(stand, user, living, protectsUser)) {
                living.knockback(directional ? RainShieldAbility.KNOCKBACK : RainBarrierAbility.KNOCKBACK,
                        stand.getX() - living.getX(), stand.getZ() - living.getZ());
            }
        }
    }

    private static boolean aimedAt(Projectile shot, LivingEntity user) {
        Vec3 from = shot.position();
        // Vanilla's projectile ray tests the victim's box with a 0.3 block margin.
        AABB box = user.getBoundingBox().inflate(0.3D);
        Vec3 to = from.add(shot.getDeltaMovement().normalize().scale(from.distanceTo(box.getCenter()) + box.getSize()));
        if (box.contains(from) || box.clip(from, to).isPresent()) {
            return true;
        }
        // An arrow can still fall onto the exposed user after crossing the rain above head height.
        double gravity = shot.getGravity();
        if (!shot.isNoGravity() && gravity > 0.0D && from.y > box.maxY) {
            Vec3 motion = shot.getDeltaMovement();
            for (int tick = 0; tick < 20 && from.y >= box.minY; tick++) {
                to = from.add(motion);
                if (box.clip(from, to).isPresent()) {
                    return true;
                }
                from = to;
                motion = motion.scale(0.99D).subtract(0.0D, gravity, 0.0D);
            }
        }
        return false;
    }

    private static boolean attacker(StandEntity stand, LivingEntity user, LivingEntity living, boolean protectsUser) {
        if (living.isUnderWater() || stand.isAlliedTo(living) || !stand.canAttackEntity(living)) {
            return false;
        }
        LivingEntity target = living instanceof Mob mob ? mob.getTarget()
                : living.swinging ? living.getLastHurtMob() : null;
        if (target != null) {
            return target == user ? protectsUser : !target.isUnderWater() && NovemberRainZones.canStrike(stand, target);
        }
        return protectsUser && (living instanceof Enemy || living.swinging);
    }

    /** A fast shot can cross the entire curtain between two Stand ticks. Only intercept an actual
     * living-entity impact under a currently performing curtain, never a block or an unrelated hit. */
    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (event.isCanceled() || shot.level().isClientSide() || !shot.isAlive() || shot.isInWater()
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity victim) || victim.isUnderWater()) {
            return;
        }
        Vec3 point = hit.getLocation();
        for (NovemberRainStandEntity stand : shot.level().getEntitiesOfClass(NovemberRainStandEntity.class,
                NovemberRainZones.search(shot.level(), point))) {
            var action = stand.getCurStandAction();
            LivingEntity user = stand.getUser();
            if (!stand.isAlive() || user == null || action == null || action.isOver()
                    || action.getPhase() != ActionPhase.PERFORM || shot.getY() < stand.getY()) {
                continue;
            }
            boolean directional = action.ability instanceof RainShieldAbility;
            if (!directional && !(action.ability instanceof RainBarrierAbility)
                    || directional && !RainShieldAbility.inArc(stand, shot.position())
                    || directional && !RainShieldAbility.covers(stand, point) || !NovemberRainZones.contains(stand, point)
                    || !NovemberRainZones.canStrike(stand, victim)
                    || victim == user && !NovemberRainZones.isProtectingUser(stand, user)) {
                continue;
            }
            double top = NovemberRainZones.top(stand, point.x, point.z);
            if (NovemberRainZones.waterSurface(stand.level(), point, top) <= point.y
                    && NovemberRainZones.waterSurface(stand.level(), shot.position(), shot.getY()) <= shot.getY()
                    && deflect(stand, shot)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static boolean deflect(StandEntity stand, Projectile shot) {
        Vec3 motion = shot.getDeltaMovement();
        Vec3 offset = shot.position().subtract(stand.position());
        double approach = offset.x * motion.x + offset.z * motion.z;
        if (approach > 0.0D || approach == 0.0D && motion.y >= 0.0D
                || shot.getType().is(UNDEFLECTABLE)
                || shot instanceof AbstractArrow arrow && (arrow.inGround || arrow.isNoPhysics())
                || shot instanceof OwnerBoundProjectileEntity bound && bound.isBodyPart()
                || shot instanceof ModdedProjectileEntity modded && !modded.canBeDeflected(stand)
                || !stand.canAttackEntity(shot)) {
            return false;
        }
        // A fully charged ordinary shot carries Golden Spin (2). Only Infinite Spin (3) passes.
        if (Interplay.elementsOf(shot).contains(Element.SPIN)
                && Interplay.strength(shot, Element.SPIN) == INFINITE_SPIN) {
            return false;
        }
        double angle = offset.horizontalDistanceSqr() < 1.0E-8D
                ? Math.toRadians(-stand.getYRot()) : Math.atan2(offset.x, offset.z);
        angle += Math.toRadians(stand.getRandom().nextDouble() * 70.0D - 35.0D);
        double speed = motion.length();
        Vec3 redirected = new Vec3(Math.sin(angle) * OUT, -DOWN, Math.cos(angle) * OUT).scale(speed);
        shot.setDeltaMovement(redirected);
        shot.hasImpulse = true;
        if (shot instanceof ModdedProjectileEntity modded) {
            modded.setIsDeflected(redirected, shot.position());
        }
        return true;
    }
}
