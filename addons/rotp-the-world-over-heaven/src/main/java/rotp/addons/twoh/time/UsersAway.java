package rotp.addons.twoh.time;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import rotp.core.api.history.HistoryPreservation;

/** Who had this Stand and was alive when they left the server. Of somebody who is there the Stand itself tells. Server thread. */
final class UsersAway extends SavedData {
    private static final String DATA_NAME = "rotp_twoh_users_away";
    private static final Factory<UsersAway> FACTORY = new Factory<>(UsersAway::new, UsersAway::load);
    private static final String PLAYERS_TAG = "players";

    private final Set<UUID> players = new HashSet<>();

    static void register() {
        // A rewind of the world would forget who has left since, and take them back the next time.
        HistoryPreservation.keepWorldData(DATA_NAME);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                get(player.server).note(player.getUUID(), TwohTimeImmunity.holder(player) == player);
            }
        });
    }

    static boolean has(MinecraftServer server, UUID player) {
        return server.getPlayerList().getPlayer(player) == null && get(server).players.contains(player);
    }

    private static UsersAway get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private void note(UUID player, boolean isUser) {
        if (isUser ? players.add(player) : players.remove(player)) setDirty();
    }

    private static UsersAway load(CompoundTag tag, HolderLookup.Provider registries) {
        var away = new UsersAway();
        UUIDUtil.CODEC_SET.parse(NbtOps.INSTANCE, tag.get(PLAYERS_TAG))
                .resultOrPartial(reason -> LogUtils.getLogger().warn("Dropping an unreadable list of users who are away: {}", reason))
                .ifPresent(away.players::addAll);
        return away;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put(PLAYERS_TAG, UUIDUtil.CODEC_SET.encodeStart(NbtOps.INSTANCE, players).getOrThrow());
        return tag;
    }
}
