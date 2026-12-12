package rotp.addons.scarymonsters.tool;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.network.DinosaurToolActionPayload.Action;
import rotp.addons.scarymonsters.network.DinosaurToolsPayload;
import rotp.addons.scarymonsters.network.DinosaurToolsPayload.Result;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import rotp.addons.scarymonsters.state.DinosaurToolData.Entry;

public final class DinosaurToolManagement {
    private static final long REPLY_INTERVAL = 10;
    private static final Map<UUID, Long> LAST_REPLY = new HashMap<>();
    private static final Map<UUID, Result> PENDING_REPLY = new HashMap<>();

    private DinosaurToolManagement() {}

    public static void request(ServerPlayer player) {
        if (ScaryMonstersAddon.isUser(player)) sendOrQueue(player, Result.NONE);
    }

    public static void action(ServerPlayer player, UUID id, Action action) {
        if (!ScaryMonstersAddon.isUser(player)) return;
        boolean applied = action == Action.REMOVE ? DinosaurTools.removeFromInventory(player, id)
                : DinosaurTools.revoke(player, id);
        Result result = action == Action.REMOVE
                ? (applied ? Result.REMOVED : Result.NOT_CARRIED)
                : (applied ? Result.REVOKED : Result.MISSING);
        sendOrQueue(player, result);
    }

    private static void sendOrQueue(ServerPlayer player, Result result) {
        // A refresh may share an action's reply but must not erase its result.
        PENDING_REPLY.merge(player.getUUID(), result, (pending, update) -> update == Result.NONE ? pending : update);
        if (canReply(player)) send(player);
    }

    static void tick(ServerPlayer player) {
        UUID owner = player.getUUID();
        if (!PENDING_REPLY.containsKey(owner) || !canReply(player)) return;
        if (ScaryMonstersAddon.isUser(player)) send(player);
        else PENDING_REPLY.remove(owner);
    }

    static void forget(ServerPlayer player) {
        LAST_REPLY.remove(player.getUUID());
        PENDING_REPLY.remove(player.getUUID());
    }

    private static boolean canReply(ServerPlayer player) {
        var last = LAST_REPLY.get(player.getUUID());
        return last == null || player.serverLevel().getGameTime() - last >= REPLY_INTERVAL;
    }

    private static void send(ServerPlayer player) {
        Result result = PENDING_REPLY.remove(player.getUUID());
        LAST_REPLY.put(player.getUUID(), player.serverLevel().getGameTime());
        PacketDistributor.sendToPlayer(player, snapshot(player, result));
    }

    public static DinosaurToolsPayload snapshot(ServerPlayer player) {
        return snapshot(player, Result.NONE);
    }

    private static DinosaurToolsPayload snapshot(ServerPlayer player, Result result) {
        var found = DinosaurToolTracking.find(player);
        var level = player.serverLevel();
        var data = DinosaurToolData.get(level);
        int resolve = DinosaurTools.resolve(player);
        data.recordResolve(player.getUUID(), resolve);
        List<ToolRow> rows = data.owned(player.getUUID()).stream().filter(row -> !row.getValue().revoked())
                .sorted(Comparator.<Map.Entry<UUID, Entry>>comparingLong(row -> createdAt(row.getValue()))
                        .thenComparing(Map.Entry::getKey))
                .limit(DinosaurToolsPayload.MAX_ROWS)
                .map(row -> row(row.getKey(), row.getValue(), found.get(row.getKey()), level.getGameTime()))
                .toList();
        return new DinosaurToolsPayload(data.used(player.getUUID()), DinosaurToolRules.cap(resolve, DinosaurTools.serverTuning()),
                DinosaurTools.nextRise(resolve), rows, result);
    }

    private static long createdAt(Entry entry) {
        var mark = DinosaurTools.get(entry.icon());
        return mark == null ? entry.seenAt() : mark.since();
    }

    private static ToolRow row(UUID id, Entry entry, DinosaurToolTracking.Found found, long now) {
        var location = found == null ? entry.location() : found.location();
        var stack = found == null ? entry.icon() : found.stack();
        var mark = DinosaurTools.get(stack);
        return new ToolRow(id, stack.copyWithCount(1), stack.getDamageValue(), stack.getMaxDamage(),
                mark == null ? 0 : mark.kills(), found == null ? ToolPlace.UNKNOWN : location.place(),
                location.who(), Optional.ofNullable(location.pos()), location.place(),
                Math.max(0, now - entry.seenAt()), found != null && found.removable());
    }
}
