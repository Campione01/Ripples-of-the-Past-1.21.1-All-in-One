package rotp.addons.sugarmountain;

import org.joml.Vector3f;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import rotp.core.init.ModStatusEffects;

final class VineEffects {
    private static final DustParticleOptions AMBER = new DustParticleOptions(new Vector3f(0.72F, 0.51F, 0.23F), 0.6F);
    private static final ItemParticleOption GOLD = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET));

    private VineEffects() {}

    static void ledger(ServerLevel level, LivingEntity user) {
        Vec3 forward = Vec3.directionFromRotation(0, user.yBodyRot);
        Vec3 side = new Vec3(forward.z, 0, -forward.x).scale(user.getBbWidth() * 0.62);
        Vec3 center = user.position().add(forward.scale(0.28)).add(0, user.getBbHeight() * 0.52, 0);
        glint(level, center.add(side));
        glint(level, center.subtract(side));
    }

    static void coin(ServerLevel level, Vec3 start, LivingEntity target, int age) {
        Vec3 crown = target.position().add(0, target.getBbHeight() + 0.36, 0);
        if (age < 8) {
            double t = age / 8.0;
            Vec3 point = start.lerp(crown, t).add(0, 2.4 * t * (1 - t), 0);
            level.sendParticles(GOLD, point.x, point.y, point.z, 2, 0.025, 0.025, 0.025, 0.01);
            glint(level, point);
        }
        else if (age % 4 == 0) {
            double angle = age * Math.PI / 40;
            glint(level, crown.add(0.22 * Math.cos(angle), 0.22 * Math.sin(angle), 0));
            level.sendParticles(GOLD, crown.x, crown.y, crown.z, 1, 0.03, 0.03, 0.03, 0);
        }
    }

    static void lure(ServerLevel level, Vec3 point) {
        level.sendParticles(GOLD, point.x, point.y, point.z, 3, 0.06, 0.04, 0.06, 0.02);
        glint(level, point);
    }

    private static void glint(ServerLevel level, Vec3 point) {
        level.sendParticles(AMBER, point.x, point.y, point.z, 2, 0.06, 0.05, 0.06, 0.01);
    }

    static void root(LivingEntity user, LivingEntity target, float damage, int ticks, boolean slow) {
        if (!(target.level() instanceof ServerLevel level)
                || !target.hurt(level.damageSources().indirectMagic(user, user), damage)) {
            return;
        }
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MANGROVE_ROOTS.defaultBlockState()),
                target.getX(), target.getY() + 0.25, target.getZ(), 26, 0.38, 0.36, 0.38, 0.12);
        level.playSound(null, target.blockPosition(), SoundEvents.WOOD_BREAK,
                user.getSoundSource(), 0.9F, 0.75F);
        if (target.isAlive()) {
            target.addEffect(new MobEffectInstance(ModStatusEffects.IMMOBILIZE, ticks), user);
            if (slow) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 2), user);
            }
        }
    }
}
