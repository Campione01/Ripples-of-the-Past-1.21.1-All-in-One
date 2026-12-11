package rotp.addons.maidinheaven.ops;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.addons.maidinheaven.config.MihConfig;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;

/** What MiH asks of a maid, without naming a Touhou Little Maid class. */
public final class MihMaids {
    private MihMaids() {}

    public static Optional<StandInstance> standOf(@Nullable LivingEntity entity) {
        StandPower power = entity != null ? StandPower.get(entity) : null;
        return power != null ? power.getStandInstance() : Optional.empty();
    }

    @Nullable
    public static ResourceLocation standIdOf(@Nullable LivingEntity entity) {
        return standOf(entity).map(StandInstance::getStandId).orElse(null);
    }

    /** Her Stand unlocks the job (server and client: the core sends a mob's Stand to the clients that track it). */
    public static boolean hasJobStand(@Nullable LivingEntity maid) {
        return MihConfig.isJobStand(standIdOf(maid));
    }

    public static boolean hasStand(@Nullable LivingEntity entity) {
        return standOf(entity).isPresent();
    }

    public static boolean isOwner(@Nullable Entity maid, @Nullable Player player) {
        return maid instanceof OwnableEntity ownable && player != null
                && player.getUUID().equals(ownable.getOwnerUUID());
    }

    /** Her owner while he is online on this server, in any level; null otherwise or on a client. */
    @Nullable
    public static ServerPlayer onlineOwner(@Nullable Entity maid) {
        if (!(maid instanceof OwnableEntity ownable) || ownable.getOwnerUUID() == null
                || !(maid.level() instanceof ServerLevel level)) {
            return null;
        }
        return level.getServer().getPlayerList().getPlayer(ownable.getOwnerUUID());
    }
}
