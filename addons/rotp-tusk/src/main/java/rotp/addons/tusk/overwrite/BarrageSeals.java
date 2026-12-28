package rotp.addons.tusk.overwrite;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.tusk.entity.NailEntity;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.RestoreOutcome;

/** One marker per flying nail. Unloading a chunk keeps the marker, consuming the shot ends it. */
public final class BarrageSeals extends SavedData {
    private static final String FILE = "rotp_t_barrage_seals";
    private static final Factory<BarrageSeals> FACTORY = new Factory<>(BarrageSeals::new, BarrageSeals::load);

    private record Seal(UUID record, long until) {}
    private final Map<UUID, Seal> seals = new HashMap<>();

    private static BarrageSeals load(CompoundTag root, HolderLookup.Provider registries) {
        var data = new BarrageSeals();
        for (Tag entry : root.getList("Seals", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) entry;
            data.seals.put(tag.getUUID("Nail"), new Seal(tag.getUUID("Record"), tag.getLong("Until")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        seals.forEach((id, seal) -> {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Nail", id);
            tag.putUUID("Record", seal.record());
            tag.putLong("Until", seal.until());
            entries.add(tag);
        });
        root.put("Seals", entries);
        return root;
    }

    @Nullable
    private static BarrageSeals find(MinecraftServer server) {
        return server.overworld().getDataStorage().get(FACTORY, FILE);
    }

    static boolean active(MinecraftServer server, UUID nail, long now) {
        BarrageSeals data = find(server);
        Seal seal = data == null ? null : data.seals.get(nail);
        return seal != null && now < seal.until();
    }

    public static boolean blocksBarrage(ServerLevel level, NailEntity nail) {
        return active(level.getServer(), nail.getUUID(), level.getServer().overworld().getGameTime());
    }

    static void apply(MinecraftServer server, UUID nail, UUID record, long until) {
        var data = server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
        data.seals.put(nail, new Seal(record, until));
        data.setDirty();
    }

    public static void spent(ServerLevel level, UUID nail) {
        BarrageSeals data = find(level.getServer());
        Seal seal = data == null ? null : data.seals.remove(nail);
        if (seal != null) {
            data.setDirty();
            OverwriteLifecycle.complete(level.getServer(), TuskOverwriteProvider.HANDLER, seal.record());
        }
    }

    static RestoreOutcome resolve(MinecraftServer server, UUID nail, UUID record, boolean loaded, long now, boolean undo) {
        BarrageSeals data = find(server);
        Seal seal = data == null ? null : data.seals.get(nail);
        if (seal == null) return RestoreOutcome.FINISHED;
        if (!seal.record().equals(record)) return RestoreOutcome.SUPERSEDED;
        if (now >= seal.until()) {
            data.seals.remove(nail);
            data.setDirty();
            return RestoreOutcome.FINISHED;
        }
        if (!loaded) return RestoreOutcome.UNAVAILABLE;
        if (!undo) return RestoreOutcome.ACTIVE;
        data.seals.remove(nail);
        data.setDirty();
        return RestoreOutcome.RESTORED;
    }
}
