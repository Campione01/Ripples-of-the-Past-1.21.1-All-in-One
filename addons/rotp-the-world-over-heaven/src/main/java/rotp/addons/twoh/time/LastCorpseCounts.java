package rotp.addons.twoh.time;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.saveddata.SavedData;

/** How many parts of the Saint's Corpse each player had when he was last there alive. Nobody with none is in it. */
final class LastCorpseCounts extends SavedData {
    private static final String DATA_NAME = "rotp_twoh_corpse_counts";
    private static final Factory<LastCorpseCounts> FACTORY = new Factory<>(LastCorpseCounts::new, LastCorpseCounts::load);
    private static final Codec<Map<UUID, Integer>> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, ExtraCodecs.POSITIVE_INT);

    private final Map<UUID, Integer> parts = new HashMap<>();

    static LastCorpseCounts get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    int of(UUID player) {
        return parts.getOrDefault(player, 0);
    }

    void keep(UUID player, int count) {
        if (count == of(player)) return;
        if (count == 0) parts.remove(player);
        else parts.put(player, count);
        setDirty();
    }

    private static LastCorpseCounts load(CompoundTag tag, HolderLookup.Provider registries) {
        var counts = new LastCorpseCounts();
        CODEC.parse(NbtOps.INSTANCE, tag.getCompound("players"))
                .resultOrPartial(reason -> LogUtils.getLogger().warn("Dropping unreadable corpse counts: {}", reason))
                .ifPresent(counts.parts::putAll);
        return counts;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("players", CODEC.encodeStart(NbtOps.INSTANCE, parts).getOrThrow());
        return tag;
    }
}
