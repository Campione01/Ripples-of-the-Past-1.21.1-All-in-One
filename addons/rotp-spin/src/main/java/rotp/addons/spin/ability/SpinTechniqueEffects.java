package rotp.addons.spin.ability;

import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.spin.SpinAddon;

/** Spin Push rotation and the attack redirection from the GPL-3.0 sbraddon 0.1.2. */
@EventBusSubscriber(modid = SpinAddon.MOD_ID)
public final class SpinTechniqueEffects {
    private static final int ROTATION_TICKS = 30;
    private static final int REDIRECT_TICKS = 40;
    private static final float TIGHTENED_SKIN_DAMAGE = 0.25F;
    private static final Map<LivingEntity, Long> REDIRECTS = new WeakHashMap<>();

    private SpinTechniqueEffects() {}

    static void rotate(LivingEntity target) {
        float yaw = Mth.wrapDegrees(target.getYRot() + 90.0F + target.getRandom().nextFloat() * 180.0F);
        if (target instanceof ServerPlayer player && player.connection != null) {
            player.connection.teleport(player.getX(), player.getY(), player.getZ(), yaw, player.getXRot());
        }
        face(target, yaw);
        if (target instanceof Mob mob) {
            RotationGoal goal = mob.goalSelector.getAvailableGoals().stream()
                    .map(wrapped -> wrapped.getGoal())
                    .filter(RotationGoal.class::isInstance)
                    .map(RotationGoal.class::cast)
                    .findFirst().orElseGet(() -> {
                        RotationGoal added = new RotationGoal(mob);
                        mob.goalSelector.addGoal(-1, added);
                        return added;
                    });
            goal.yaw = yaw;
            goal.endsAt = mob.level().getGameTime() + ROTATION_TICKS;
        }
    }

    private static void face(LivingEntity target, float yaw) {
        target.setYRot(yaw);
        target.setYHeadRot(yaw);
        target.setYBodyRot(yaw);
    }

    private static final class RotationGoal extends Goal {
        private final Mob mob;
        private float yaw;
        private long endsAt;

        private RotationGoal(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override public boolean canUse() { return mob.level().getGameTime() < endsAt; }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { mob.getNavigation().stop(); }

        @Override
        public void tick() {
            face(mob, yaw);
            Vec3 lookAt = mob.getEyePosition().add(Vec3.directionFromRotation(0.0F, yaw).scale(8.0D));
            mob.getLookControl().setLookAt(lookAt.x, lookAt.y, lookAt.z);
        }
    }

    static boolean markRedirected(LivingEntity target) {
        REDIRECTS.put(target, target.level().getGameTime() + REDIRECT_TICKS);
        return true;
    }

    private static boolean isRedirected(LivingEntity source) {
        Long end = REDIRECTS.get(source);
        return end != null && source.level().getGameTime() < end;
    }

    /** What {@link #onDamage} will leave of a blow, told before it lands; server only. */
    public static float pastTechniques(LivingEntity body, DamageSource source, float amount) {
        if (source.getEntity() instanceof LivingEntity attacker && attacker != body && isRedirected(attacker)) return 0.0F;
        return SpinTechniques.isSkinTightened(body) ? amount * TIGHTENED_SKIN_DAMAGE : amount;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamage(LivingDamageEvent.Pre event) {
        if (event.getEntity().level().isClientSide()) return;
        if (SpinTechniques.isSkinTightened(event.getEntity())) {
            event.setNewDamage(event.getNewDamage() * TIGHTENED_SKIN_DAMAGE);
        }
        if (!(event.getSource().getEntity() instanceof LivingEntity source)
                || source == event.getEntity() || event.getNewDamage() <= 0.0F || !isRedirected(source)) return;
        event.setNewDamage(0.0F);
        source.hurt(event.getSource(), event.getOriginalDamage());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void ricochetOffTightenedSkin(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (!projectile.level().isClientSide() && event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity target && SpinTechniques.isSkinTightened(target)
                && projectile.deflect(ProjectileDeflection.REVERSE, target, projectile.getOwner(), true)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void redirectNewProjectile(EntityTickEvent.Pre event) {
        // The first tick follows the launcher's actual spawn and inventory transaction.
        if (!(event.getEntity() instanceof Projectile projectile) || projectile.level().isClientSide()
                || projectile.tickCount != 1 || !(projectile.getOwner() instanceof LivingEntity owner)
                || !owner.isAlive() || !isRedirected(owner)) return;
        EntityHitResult hit = new EntityHitResult(owner);
        if (EventHooks.onProjectileImpact(projectile, hit)) return;
        ProjectileDeflection deflection = projectile.hitTargetOrDeflectSelf(hit);
        if (projectile.isRemoved()) {
            event.setCanceled(true);
        } else if (deflection == ProjectileDeflection.NONE) {
            projectile.setDeltaMovement(projectile.getDeltaMovement().multiply(0.0D, 1.0D, 0.0D));
            projectile.hasImpulse = true;
        }
    }
}
