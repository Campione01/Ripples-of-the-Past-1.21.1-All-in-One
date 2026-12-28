package rotp.addons.sbrextras.bear;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;

public final class BearRest {
    private BearRest() {}

    public static void onStartSleeping(ServerPlayer player) {
        if (player.isHolding(BearFeature.KUMA_CHAN.get())) {
            player.getStats().setValue(player, Stats.CUSTOM.get(Stats.TIME_SINCE_REST), -168000);
        }
    }
}
