package rotp.addons.tusk.state;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskStatePayload;

public final class TuskStateSync {
    private static final String LAST_REQUEST = "rotp_t:last_state_request";
    private static final int REQUEST_INTERVAL = 10;

    private TuskStateSync() {}

    public static void send(ServerPlayer subject) {
        if (TuskAddon.isTuskUser(subject)) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(subject, payload(subject));
        }
    }

    public static void sendTo(ServerPlayer viewer, Player subject) {
        PacketDistributor.sendToPlayer(viewer, payload(subject));
    }

    public static void request(ServerPlayer subject) {
        if (!TuskAddon.isTuskUser(subject)) {
            return;
        }
        long tick = subject.server.overworld().getGameTime();
        var data = subject.getPersistentData();
        if (!data.contains(LAST_REQUEST) || tick - data.getLong(LAST_REQUEST) >= REQUEST_INTERVAL) {
            data.putLong(LAST_REQUEST, tick);
            sendTo(subject, subject);
        }
    }

    private static TuskStatePayload payload(Player subject) {
        return new TuskStatePayload(subject.getId(), TuskAddon.state(subject).toSyncNBT());
    }
}
