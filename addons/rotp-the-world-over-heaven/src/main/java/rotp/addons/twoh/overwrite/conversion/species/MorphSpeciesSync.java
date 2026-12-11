package rotp.addons.twoh.overwrite.conversion.species;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = "rotp_twoh")
public final class MorphSpeciesSync {
    private static final Map<ServerPlayer, MorphSpeciesPayload> LAST = new WeakHashMap<>();

    private MorphSpeciesSync() {}

    public static void refresh(ServerPlayer player) {
        var payload = payload(player);
        var previous = LAST.put(player, payload);
        if (payload.equals(previous) || previous == null && payload.species() == null) return;
        send(player, payload);
        player.serverLevel().getChunkSource().chunkMap.getPlayersWatching(player)
                .forEach(viewer -> send(viewer, payload));
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) refresh(player);
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer player) {
            var payload = payload(player);
            if (payload.species() != null) send(viewer, payload);
        }
    }

    @SubscribeEvent
    public static void reload(OnDatapackSyncEvent event) {
        event.getRelevantPlayers().forEach(MorphSpeciesSync::refresh);
    }

    static MorphSpeciesPayload payload(ServerPlayer player) {
        long revision = MorphSpecies.revision(player.serverLevel());
        return MorphSpecies.active(player).map(active -> new MorphSpeciesPayload(revision, player.getId(),
                player.getUUID(), active.profile().entityId(), active.profile().traits())).orElseGet(
                        () -> new MorphSpeciesPayload(revision, player.getId(), player.getUUID(), null, Map.of()));
    }

    private static void send(ServerPlayer player, MorphSpeciesPayload payload) {
        if (player.connection != null && player.connection.getConnection().isConnected()
                && player.connection.hasChannel(MorphSpeciesPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }
}
