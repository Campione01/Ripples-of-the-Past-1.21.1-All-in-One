package rotp.addons.tusk.history;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.stand.TuskActStats;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;

public final class TuskHistoryParticipant implements HistoryParticipant {
    public static final ResourceLocation ID = TuskAddon.id("tusk_history");

    private TuskHistoryParticipant() {}

    public static void register() {
        HistoryParticipants.register(new TuskHistoryParticipant());
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Nullable
    @Override
    public Runnable restore(MinecraftServer server, HistorySession session, @Nullable CompoundTag marked,
            RewindRequest request) {
        for (ServerLevel level : server.getAllLevels()) {
            level.getEntities(TuskAddon.TUSK_ENTITY.get(), TuskEntity::isNailAssaultBusy)
                    .forEach(TuskEntity::cancelNailAssault);
        }
        TuskGoldenSpin.clearAll(server);
        // Cancelled controllers point at the pre-rewind entities and cannot be replayed.
        return null;
    }

    @Override
    public void afterPlayerRestored(ServerPlayer player, HistorySession session, RewindRequest request) {
        if (TuskAddon.isTuskUser(player)) {
            TuskActStats.apply(player);
            var state = TuskAddon.state(player);
            state.evolution().readRecordedUnlocks(player);
            state.sync();
        }
    }
}
