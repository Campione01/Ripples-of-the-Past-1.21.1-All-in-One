package rotp.addons.ger.creature;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import org.slf4j.Logger;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

final class GerLifeformConversions extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<Item, EntityType<?>> VANILLA = Map.of(
            Items.NETHER_STAR, EntityType.WITHER, Items.DRAGON_HEAD, EntityType.ENDER_DRAGON);
    private static volatile Map<Item, EntityType<?>> current = VANILLA;

    private GerLifeformConversions() {
        super(new Gson(), "rotp_lifeform_conversions");
    }

    static void addReloadListener(AddReloadListenerEvent event) {
        event.addListener(new GerLifeformConversions());
    }

    static Map<Item, EntityType<?>> current() {
        return current;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        current = resolve(files, id -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null));
    }

    static Map<Item, EntityType<?>> resolve(Map<ResourceLocation, JsonElement> files,
            Function<ResourceLocation, EntityType<?>> installed) {
        Map<Item, List<ResourceLocation>> candidates = new HashMap<>();
        for (var entry : files.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            try {
                JsonObject file = GsonHelper.convertToJsonObject(entry.getValue(), "conversion");
                Item source = BuiltInRegistries.ITEM.get(ResourceLocation.parse(GsonHelper.getAsString(file, "source")));
                if (!VANILLA.containsKey(source)) {
                    continue;
                }
                List<ResourceLocation> names = GsonHelper.getAsJsonArray(file, "candidates").asList().stream()
                        .map(value -> ResourceLocation.parse(GsonHelper.convertToString(value, "candidate"))).toList();
                candidates.computeIfAbsent(source, key -> new ArrayList<>()).addAll(names);
            }
            catch (RuntimeException invalidFile) {
                LOGGER.warn("Ignoring invalid GER lifeform conversion {}: {}", entry.getKey(), invalidFile.getMessage());
            }
        }

        Map<Item, EntityType<?>> resolved = new HashMap<>();
        VANILLA.forEach((item, vanilla) -> {
            EntityType<?> type = candidates.getOrDefault(item, List.of()).stream()
                    .filter(id -> !id.getNamespace().equals("minecraft"))
                    .map(installed).filter(Objects::nonNull).findFirst().orElse(vanilla);
            resolved.put(item, type);
        });
        return Map.copyOf(resolved);
    }
}
