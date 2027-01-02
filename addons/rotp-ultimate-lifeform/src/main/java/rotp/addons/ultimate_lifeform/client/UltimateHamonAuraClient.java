package rotp.addons.ultimate_lifeform.client;

import rotp.core.client.particle.CustomParticlesHelper;
import rotp.core.init.ModParticles;
import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.LivingEntity;

/**
 * The aura of the raised Hamon, as 1.16 UltimateLifeformData.tick drew it on the client: round(16 * share of the bar)
 * rainbow particles a tick around the lower half of the user, and while in water, rain or a bubble column
 * round(3 * share) green and core blue ones; for the camera user the aura on the first-person arms too
 * (renderParticleFirstPerson / renderULFParticleFirstPerson, both n / 5 particles a tick per arm).
 */
public final class UltimateHamonAuraClient {
    private UltimateHamonAuraClient() {}

    public static void tick(LivingEntity user, float share) {
        boolean wet = user.isInWaterRainOrBubble();
        if (wet) {
            for (int index = Math.round(3.0F * share); index > 0; index--) {
                thirdPerson(user, UltimateLifeformAddon.HAMON_AURA_GREEN.get());
                CustomParticlesHelper.createHamonAuraParticle(ModParticles.HAMON_AURA_BLUE.get(), user,
                        auraX(user), auraY(user), auraZ(user));
            }
        }
        for (int index = Math.round(16.0F * share); index > 0; index--) {
            thirdPerson(user, UltimateLifeformAddon.HAMON_AURA_RAINBOW.get());
        }
        firstPerson(user, share, wet);
    }

    // 1.16 CustomParticles.createUltimateHamonAuraParticle: the add-on's green and rainbow aura, following the user
    private static void thirdPerson(LivingEntity user, ParticleOptions aura) {
        UltimateHamonAuraParticle.spawn(aura, user, auraX(user), auraY(user), auraZ(user));
    }

    private static void firstPerson(LivingEntity user, float share, boolean wet) {
        if (share <= 0.0F || user != Minecraft.getInstance().getCameraEntity()) {
            return;
        }
        if (wet) {
            CustomParticlesHelper.summonHamonAuraParticlesFirstPerson(
                    UltimateLifeformAddon.HAMON_AURA_GREEN.get(), user, Math.round(6.0F * share) / 5.0F);
            CustomParticlesHelper.summonHamonAuraParticlesFirstPerson(
                    ModParticles.HAMON_AURA_BLUE.get(), user, Math.round(6.0F * share) / 5.0F);
        }
        else {
            for (int i = 0; i < 2; i++) {
                CustomParticlesHelper.summonHamonAuraParticlesFirstPerson(
                        UltimateLifeformAddon.HAMON_AURA_RAINBOW.get(), user, Math.round(4.0F * share) / 5.0F);
            }
        }
        CustomParticlesHelper.summonHamonAuraParticlesFirstPerson(
                UltimateLifeformAddon.HAMON_AURA_RAINBOW.get(), user, Math.round(8.0F * share) / 5.0F);
    }

    private static double auraX(LivingEntity user) {
        return user.getX() + (user.getRandom().nextDouble() - 0.5D) * (user.getBbWidth() + 0.5F);
    }

    private static double auraY(LivingEntity user) {
        return user.getY() + user.getRandom().nextDouble() * (user.getBbHeight() * 0.5F);
    }

    private static double auraZ(LivingEntity user) {
        return user.getZ() + (user.getRandom().nextDouble() - 0.5D) * (user.getBbWidth() + 0.5F);
    }
}
