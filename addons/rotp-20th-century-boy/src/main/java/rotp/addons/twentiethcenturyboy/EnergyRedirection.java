package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;

@EventBusSubscriber(modid = TwentiethCenturyBoyAddon.MOD_ID)
final class EnergyRedirection {
    static final TagKey<DamageType> PIERCING = TagKey.create(Registries.DAMAGE_TYPE, id("pierces_stasis"));
    static final int LIGHT_IMPACT_INTERVAL_TICKS = 10;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void damage(LivingIncomingDamageEvent event) {
        LivingEntity user = event.getEntity();
        DamageSource source = event.getSource();
        if (stripped(user)) {
            user.invulnerableTime = 0;
            event.setInvulnerabilityTicks(0);
        }
        if (!defending(user) || source.is(PIERCING)) {
            return;
        }
        if (infiniteNail(source.getDirectEntity())) {
            // The hit counts, or its rotation would not be put on; it only does no harm.
            event.setAmount(0);
            return;
        }
        event.setCanceled(true);
        if (user.level() instanceof ServerLevel level) {
            impact(level, user, false, event.getAmount() >= 8 || source.is(DamageTypeTags.IS_EXPLOSION));
        }
    }

    static boolean infiniteNail(Entity entity) {
        return entity instanceof RotationNail nail && nail.isInfiniteNail() && nail.getAct() == 3
                || entity instanceof RotationHole hole && hole.isInfiniteHole();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void projectile(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity user) || !defending(user) || infiniteNail(shot)) {
            return;
        }
        event.setCanceled(true);
        if (user.level() instanceof ServerLevel level) {
            Vec3 incoming = shot.getDeltaMovement();
            Vec3 outward = hit.getLocation().subtract(user.position()).multiply(1, 0, 1);
            if (outward.lengthSqr() < 0.0001) {
                outward = incoming.reverse().multiply(1, 0, 1);
            }
            Vec3 direction = outward.normalize().yRot((user.getRandom().nextFloat() - 0.5F) * 0.6F)
                    .add(0, -0.6, 0).normalize();
            shot.setDeltaMovement(direction.scale(Math.max(0.3, incoming.length() * 0.6)));
            shot.hasImpulse = true;
            shot.hurtMarked = true;
            impact(level, user, true, false);
        }
    }

    @SubscribeEvent
    public static void knockback(LivingKnockBackEvent event) {
        if (defending(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void blast(ExplosionKnockbackEvent event) {
        if (event.getAffectedEntity() instanceof LivingEntity user && defending(user)) {
            event.setKnockbackVelocity(Vec3.ZERO);
        }
    }

    private static void impact(ServerLevel level, LivingEntity user, boolean projectile, boolean heavy) {
        DefenseState state = DefenseState.find(user);
        ConductionZone.redirect(level, user, heavy);
        long now = level.getGameTime();
        // A cancelled hit starts no invulnerability, so fire, lava or a slime strikes again every tick.
        if (!projectile && !heavy && now < state.nextLightImpact) {
            return;
        }
        state.nextLightImpact = now + LIGHT_IMPACT_INTERVAL_TICKS;
        state.impactEnd = now + 7;
        state.heavyImpact = heavy;
        state.send(user);
        level.playSound(null, user.getX(), user.getY(), user.getZ(), projectile ? RICOCHET.get() : REDIRECT.get(),
                user.getSoundSource(), 0.8F, (projectile ? 1.0F : 0.95F) + user.getRandom().nextFloat() * 0.1F);
        if (user.isInWater()) {
            level.sendParticles(ParticleTypes.BUBBLE, user.getX(), user.getY() + 0.2, user.getZ(),
                    heavy ? 18 : 6, 0.18, 0.1, 0.18, 0.06);
            level.playSound(null, user.blockPosition(), user.isUnderWater()
                    ? SoundEvents.BUBBLE_COLUMN_BUBBLE_POP : SoundEvents.PLAYER_SPLASH,
                    user.getSoundSource(), heavy ? 0.8F : 0.4F, 0.85F);
        } else if (supported(user)) {
            BlockPos foot = user.getOnPos();
            var surface = level.getBlockState(foot);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, surface),
                    user.getX(), user.getY() + 0.04, user.getZ(), heavy ? 20 : 6, 0.23, 0.02, 0.23, 0.09);
            level.playSound(null, foot, surface.getSoundType(level, foot, user).getHitSound(),
                    user.getSoundSource(), heavy ? 0.8F : 0.35F, heavy ? 0.65F : 1.0F);
        }
    }

    // The suit vents through its surroundings. No secondary hit, impulse or block edit.
    static void ripple(ServerLevel level, LivingEntity user, int left) {
        if (left <= 0 || left % 2 != 0 || (!user.isInWater() && !supported(user))) {
            return;
        }
        boolean heavy = DefenseState.find(user).heavyImpact;
        var random = user.getRandom();
        double reach = (8 - left) * (heavy ? 0.32 : 0.16);
        for (int i = 0; i < (heavy ? 9 : 4); i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double radius = reach * (0.35 + 0.65 * random.nextDouble()) + (random.nextDouble() - 0.5) * 0.30;
            double dx = Math.cos(angle);
            double dz = Math.sin(angle);
            double x = user.getX() + radius * dx;
            double z = user.getZ() + radius * dz;
            BlockPos pos = BlockPos.containing(x, user.getY() + 0.02, z);
            if (!level.hasChunkAt(pos)) {
                continue;
            }
            if (user.isInWater()) {
                var fluid = level.getFluidState(pos);
                if (!fluid.is(FluidTags.WATER)) {
                    continue;
                }
                boolean submerged = level.getFluidState(pos.above()).is(FluidTags.WATER);
                double y = submerged ? user.getY() + 0.15 + random.nextDouble() * 0.40
                        : pos.getY() + fluid.getHeight(level, pos);
                level.sendParticles(submerged ? ParticleTypes.BUBBLE : ParticleTypes.FISHING,
                        x, y, z, 0, dx, 0.2, dz, 0.04);
            } else {
                BlockPos support = BlockPos.containing(x, user.getY() - 0.01, z);
                var surface = level.getBlockState(support);
                if (!surface.getCollisionShape(level, support).isEmpty()) {
                    if (random.nextBoolean()) {
                        level.sendParticles(ParticleTypes.POOF, x, user.getY() + 0.06, z, 0, dx, 0.3, dz, 0.025);
                    } else {
                        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, surface),
                                x, user.getY() + 0.04, z, 2, 0.05, 0.02, 0.05, 0.035);
                    }
                }
            }
        }
    }

    static void anchorSettle(ServerLevel level, LivingEntity user) {
        level.playSound(null, user.blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE,
                user.getSoundSource(), 0.65F, 0.7F);
        level.sendParticles(user.isInWater() ? ParticleTypes.BUBBLE : ParticleTypes.POOF,
                user.getX(), user.getY() + 0.08, user.getZ(), 4, 0.24, 0.04, 0.24, 0.015);
    }
}
