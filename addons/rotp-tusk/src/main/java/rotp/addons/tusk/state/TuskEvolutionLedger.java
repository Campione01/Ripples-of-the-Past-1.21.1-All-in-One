package rotp.addons.tusk.state;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class TuskEvolutionLedger extends SavedData {
    private static final Factory<TuskEvolutionLedger> FACTORY =
            new Factory<>(TuskEvolutionLedger::new, TuskEvolutionLedger::load, null);
    private static final Map<MinecraftServer, TuskEvolutionLedger> ACTIVE = new WeakHashMap<>();

    private final Map<UUID, Integer> unlocks = new HashMap<>();

    public static void open(MinecraftServer server) {
        // Fetch once before a world-history mark so its rewind leaves player unlocks intact.
        get(server);
    }

    static TuskEvolutionLedger get(MinecraftServer server) {
        return ACTIVE.computeIfAbsent(server,
                key -> key.overworld().getDataStorage().computeIfAbsent(FACTORY, "rotp_t_evolution"));
    }

    int unlocks(UUID player) {
        return unlocks.getOrDefault(player, 0);
    }

    void remember(UUID player, int acts) {
        if ((acts & ~unlocks(player)) != 0) {
            unlocks.merge(player, acts, (previous, earned) -> previous | earned);
            setDirty();
        }
    }

    private static TuskEvolutionLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        var ledger = new TuskEvolutionLedger();
        for (Tag entry : tag.getList("Players", Tag.TAG_COMPOUND)) {
            CompoundTag player = (CompoundTag) entry;
            if (player.hasUUID("Id")) {
                ledger.unlocks.put(player.getUUID("Id"), player.getInt("Acts"));
            }
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var entries = new ListTag();
        unlocks.forEach((id, acts) -> {
            var player = new CompoundTag();
            player.putUUID("Id", id);
            player.putInt("Acts", acts);
            entries.add(player);
        });
        tag.put("Players", entries);
        return tag;
    }
}
