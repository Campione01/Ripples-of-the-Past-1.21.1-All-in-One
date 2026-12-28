package rotp.addons.maidinheaven.ops;

import net.minecraft.server.level.ServerPlayer;
import rotp.addons.maidinheaven.MaidInHeavenAddon;

public final class MihMilestones {
    private MihMilestones() {}

    public static void award(ServerPlayer player, String path) {
        if (player == null) return;
        var entry = player.serverLevel().getServer().getAdvancements().get(MaidInHeavenAddon.id(path));
        if (entry != null) player.getAdvancements().award(entry, "earned");
    }
}
