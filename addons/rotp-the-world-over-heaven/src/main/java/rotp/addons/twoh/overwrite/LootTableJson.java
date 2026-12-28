package rotp.addons.twoh.overwrite;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.world.level.storage.loot.LootTable;

/** The server's loot tables as json. Writing one is the dearest step of the scarcity table, so those read again later are kept. */
public final class LootTableJson {
    private final ReloadableServerRegistries.Holder registries;
    private final DynamicOps<JsonElement> ops;
    private final Set<ResourceLocation> readAgain;
    private final Map<ResourceLocation, DataResult<JsonElement>> kept = new HashMap<>();

    /** @param readAgain the tables that somebody reads after {@link OverwriteLootScarcity#build} */
    public LootTableJson(MinecraftServer server, Set<ResourceLocation> readAgain) {
        registries = server.reloadableRegistries();
        ops = registries.get().createSerializationContext(JsonOps.INSTANCE);
        this.readAgain = readAgain;
    }

    public DynamicOps<JsonElement> ops() {
        return ops;
    }

    List<ResourceLocation> ids() {
        return registries.getKeys(Registries.LOOT_TABLE).stream().sorted().toList();
    }

    void cache(ResourceLocation id) {
        kept.put(id, read(id));
    }

    /** A table that is not there reads as the empty one. */
    public DataResult<JsonElement> read(ResourceLocation id) {
        var known = readAgain.contains(id) ? kept.get(id) : kept.remove(id);
        if (known != null) return known;
        var written = LootTable.DIRECT_CODEC.encodeStart(ops, registries.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id)));
        if (readAgain.contains(id)) kept.put(id, written);
        return written;
    }
}
