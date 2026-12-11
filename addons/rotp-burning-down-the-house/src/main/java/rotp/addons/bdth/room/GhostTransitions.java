package rotp.addons.bdth.room;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.bdth.network.BdthPayloads;
import rotp.core.api.stand.StandNullificationEvent;

/** The squeeze through a crack: 16 server ticks of squashing before the move, 12 of expanding after it. */
public final class GhostTransitions {
    public static final int SQUASH_TICKS = 16;
    public static final int EXPAND_TICKS = 12;
    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    private GhostTransitions() {}

    public static boolean isInTransition(ServerPlayer player) {
        return PENDING.containsKey(player.getUUID()) || GhostRoomPreparation.isPending(player);
    }

    /** Starts one transition; a second request while one runs is refused and changes nothing. */
    public static boolean start(ServerPlayer player, Direction normal, Runnable onFinish) {
        return start(player, player.getUUID(), normal, onFinish);
    }

    static boolean start(ServerPlayer player, UUID owner, Direction normal, Runnable onFinish) {
        if (isInTransition(player)) {
            return false;
        }
        PENDING.put(player.getUUID(), new Pending(player, owner, normal,
                player.server.getTickCount() + SQUASH_TICKS, onFinish));
        sendSquash(player, normal, SQUASH_TICKS, true);
        return true;
    }

    static void cancelAffected(StandNullificationEvent.Others event) {
        Iterator<Pending> it = PENDING.values().iterator();
        while (it.hasNext()) {
            Pending pending = it.next();
            ServerPlayer player = pending.player;
            if (isLive(player) && !event.isCaster(pending.owner)
                    && GhostNullification.affectsBody(event, player)) {
                it.remove();
                sendSquash(player, pending.normal, EXPAND_TICKS, false);
            }
        }
    }

    public static void sendSquash(ServerPlayer player, Direction normal, int duration, boolean squashing) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new BdthPayloads.Squash(player.getId(),
                (byte) normal.getStepX(), (byte) normal.getStepZ(), duration, squashing));
    }

    public static void tick() {
        if (PENDING.isEmpty()) {
            return;
        }
        Iterator<Pending> it = PENDING.values().iterator();
        java.util.List<Runnable> due = new java.util.ArrayList<>();
        while (it.hasNext()) {
            Pending pending = it.next();
            ServerPlayer player = pending.player;
            if (!isLive(player)) {
                it.remove();
                continue;
            }
            if (player.server.getTickCount() < pending.finishTick) continue;
            it.remove();
            due.add(pending.onFinish);
        }
        due.forEach(Runnable::run);
    }

    static boolean isLive(ServerPlayer player) {
        return player.isAlive() && !player.hasDisconnected()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    public static void clear() {
        PENDING.clear();
    }

    private record Pending(ServerPlayer player, UUID owner, Direction normal, int finishTick, Runnable onFinish) {}
}
