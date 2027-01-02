package rotp.addons.shadowtheworld.ability;

import rotp.addons.shadowtheworld.ShadowTheWorldAddon;
import rotp.core.powersystem.standpower.StandUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

final class ShadowAbilitySupport {
    private ShadowAbilitySupport() {}

    static boolean isStable(LivingEntity user) {
        return user instanceof Player player
                && ShadowTheWorldAddon.state(player)
                        .usedNetherStar();
    }

    static void unsummonIfUnstable(LivingEntity user) {
        unsummonIfUnstable(user, false);
    }

    // blinkForAll: the barrage's recall, which 1.16 sounded through the world; the others are for Stand users
    static void unsummonIfUnstable(LivingEntity user, boolean blinkForAll) {
        if (user == null
                || user.level().isClientSide()
                || isStable(user)) {
            return;
        }
        var power = rotp.core
                .powersystem.standpower.StandPower.get(user);
        if (power != null
                && power.isSummoned()
                && power.getPowerType()
                        == ShadowTheWorldAddon
                                .SHADOW_THE_WORLD
                                .get()) {
            // 1.16 broadcast (null except): the user hears it too
            if (blinkForAll) {
                user.level().playSound(
                        null,
                        user.getX(),
                        user.getY(),
                        user.getZ(),
                        ShadowTheWorldAddon
                                .SHADOW_WORLD_TIME_STOP_BLINK
                                .get(),
                        SoundSource.AMBIENT,
                        1.0F,
                        0.9F);
            } else {
                StandUtil.playSoundToStandHearers(
                        (ServerLevel) user.level(),
                        user,
                        user.position(),
                        BuiltInRegistries.SOUND_EVENT.wrapAsHolder(
                                ShadowTheWorldAddon
                                        .SHADOW_WORLD_TIME_STOP_BLINK
                                        .get()),
                        SoundSource.AMBIENT,
                        1.0F,
                        0.9F);
            }
            // The core keeps the Stand HUD after a forced unsummon, as the
            // 1.16 Stand mode stayed open (EntityStandType.forceUnsummon).
            power.getPowerType().forceUnsummon(user, power);
        }
    }

    static void burst(ServerLevel level, LivingEntity user) {
        level.sendParticles(
                ParticleTypes.PORTAL,
                user.getX(),
                user.getY() + user.getBbHeight() * 0.5D,
                user.getZ(),
                50,
                2.0D,
                2.0D,
                2.0D,
                0.2D);
        level.sendParticles(
                ParticleTypes.END_ROD,
                user.getX(),
                user.getY() + user.getBbHeight() * 0.5D,
                user.getZ(),
                50,
                2.0D,
                2.0D,
                2.0D,
                0.1D);
    }

    static Vec3 targetCenter(LivingEntity target) {
        return target.position().add(
                0.0D, target.getBbHeight() * 0.5D, 0.0D);
    }
}
