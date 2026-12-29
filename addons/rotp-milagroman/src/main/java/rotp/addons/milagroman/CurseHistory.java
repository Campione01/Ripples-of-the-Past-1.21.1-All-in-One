package rotp.addons.milagroman;

import java.util.ArrayList;
import java.util.Comparator;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.common.NeoForge;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.time.event.RewindAppliedEvent;

/**
 * Time turned back. A rewind of the whole world brings the ledger back by itself. One of a part of it (Return to Zero, Mandom)
 * brings back only the players it reaches, with what they carry and with the host's copy of the ledger; what they carry tells
 * whether they were reached. If everybody who counts was, the ledger follows them, otherwise it stands and they follow it.
 * Either way there is one host afterwards if there was one.
 */
final class CurseHistory {
    private CurseHistory() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((RewindAppliedEvent event) -> reconcile(event.getLevel().getServer()));
        NeoForge.EVENT_BUS.addListener((WorldRewindEvent.Post event) -> reconcile(event.getServer()));
    }

    static void reconcile(MinecraftServer server) {
        Ledger ledger = Ledger.get(server);
        if (!ledger.knowsMoney()) return;
        ServerPlayer host = ledger.host() == null ? null : server.getPlayerList().getPlayer(ledger.host());
        CompoundTag copy = copyOf(host);
        if (copy != null && Ledger.serialOf(copy) == ledger.serial()) {
            if (Ledger.revisionOf(copy) < ledger.revision()) ledger.takeBack(copy);
        } else if (ledger.host() == null || host != null) {
            // Whoever the ledger names was not the host yet, or nobody is: the one before may have it back.
            ServerPlayer before = lastHostAmong(server);
            if (before != null) {
                ledger.takeBack(before.getData(Content.HOST_COPY));
            } else if (host != null && ledger.origin != null) {
                Villager villager = Curse.findVillager(server, ledger.origin);
                ledger.end();
                if (villager != null) Curse.curseVillager(server, villager);
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (ledger.isHost(player.getUUID())) {
                Curse.giveCopy(player, ledger);
            } else {
                if (player.hasData(Content.HOST_COPY)) {
                    Hands.strip(player, mark -> true);
                    player.removeData(Content.HOST_COPY);
                    player.removeData(Content.BURIED_SINCE);
                }
                Hands.strip(player, mark -> mark.serial() != ledger.serial());
            }
        }
        Traces.nothingLeft();
        showVillager(server, ledger);
    }

    @Nullable
    private static CompoundTag copyOf(@Nullable ServerPlayer player) {
        return player == null ? null : player.getExistingDataOrNull(Content.HOST_COPY);
    }

    @Nullable
    private static ServerPlayer lastHostAmong(MinecraftServer server) {
        var hosts = new ArrayList<ServerPlayer>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (copyOf(player) != null) hosts.add(player);
        }
        return hosts.stream().max(Comparator.comparingLong(player -> Ledger.revisionOf(copyOf(player)))).orElse(null);
    }

    private static void showVillager(MinecraftServer server, Ledger ledger) {
        Villager villager = Curse.findVillager(server, ledger.villager);
        if (villager != null && !villager.hasData(Content.CURSED_VILLAGER)) Curse.curseVillager(server, villager);
    }
}
