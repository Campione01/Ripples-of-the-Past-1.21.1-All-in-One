package rotp.addons.maidinheaven.compat.tlm;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.ops.MihMaids;

public final class MihConstitution {
    private static final String LOSSES = "rotp_maid_in_heaven:near_deaths";
    private static final String PREFIX = "rotp_maid_in_heaven.arrow.";

    private MihConstitution() {}

    public static boolean recovering(Entity entity) {
        return TlmHooks.isMaid(entity) && entity.getPersistentData().getInt("rotp_maid_in_heaven:recovery") > 0;
    }

    public static boolean restab(Entity target) {
        if (!(target instanceof LivingEntity maid) || maid.level().isClientSide() || !maid.isAlive()
                || !recovering(maid)) return false;
        maid.kill();
        return true;
    }

    public static double chance(LivingEntity maid) {
        return halved(maid, MihConfig.OWNER_ARROW_AWAKEN_CHANCE.get());
    }

    public static double halved(LivingEntity maid, double chance) {
        return Math.scalb(chance, -maid.getPersistentData().getInt(LOSSES));
    }

    private static ServerPlayer recipient(LivingEntity maid, UUID shooter) {
        var player = shooter == null ? null : maid.getServer().getPlayerList().getPlayer(shooter);
        return player != null ? player : MihMaids.onlineOwner(maid);
    }

    public static void weakened(LivingEntity maid, UUID shooter) {
        var data = maid.getPersistentData();
        data.putInt(LOSSES, data.getInt(LOSSES) + 1);
        var player = recipient(maid, shooter);
        if (player != null) {
            player.sendSystemMessage(Component.translatable(PREFIX + "weakened"));
        }
    }

    public static void awakened(LivingEntity maid, UUID shooter) {
        if (!TlmHooks.isMaid(maid)) return;
        var player = recipient(maid, shooter);
        if (player != null) {
            MihMaids.standOf(maid).ifPresent(stand -> player.displayClientMessage(
                    Component.translatable(PREFIX + "awakened", stand.getStandName(false)), true));
        }
    }

    static boolean restore(LivingEntity maid, ServerPlayer feeder) {
        if (!maid.getPersistentData().contains(LOSSES)) return false;
        maid.getPersistentData().remove(LOSSES);
        if (feeder != null) feeder.displayClientMessage(Component.translatable(PREFIX + "restored"), true);
        return true;
    }
}
