package rotp.addons.scarymonsters.object;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;

public final class ExplosivePower {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final float FALLBACK_POWER = 3.0F;
    private static volatile Map<ResourceLocation, Float> sources = Map.of();

    private ExplosivePower() {}

    public static float of(ScaryDinosaurEntity dinosaur, ServerLevel level) {
        var object = dinosaur.getObjectSource();
        var data = object.getCompound("Data");
        ResourceLocation source = switch (object.getString("Kind")) {
            case ObjectSources.BLOCK -> ResourceLocation.tryParse(data.getCompound("State").getString("Name"));
            case ObjectSources.ITEM -> BuiltInRegistries.ITEM.getKey(ObjectSources.item(level, data).getItem());
            default -> ResourceLocation.tryParse(dinosaur.getSourceEntityNbt().getString("id"));
        };
        return resolve(source, sources, ScaryMonstersConfig.MAX_SELF_DESTRUCT_POWER.get());
    }

    public static float resolve(@Nullable ResourceLocation id, Map<ResourceLocation, Float> data, double limit) {
        float power = id == null ? FALLBACK_POWER : data.getOrDefault(id, FALLBACK_POWER);
        return (float) Math.min(power, limit);
    }

    public static Map<ResourceLocation, Float> parse(JsonObject object) {
        Map<ResourceLocation, Float> result = new HashMap<>();
        object.entrySet().forEach(entry -> {
            float power = entry.getValue().getAsFloat();
            if (!Float.isFinite(power) || power <= 0) throw new IllegalArgumentException("Invalid explosive power");
            result.put(ResourceLocation.parse(entry.getKey()), power);
        });
        return Map.copyOf(result);
    }

    public static final class ReloadListener extends SimpleJsonResourceReloadListener {
        public ReloadListener() {
            super(new Gson(), "explosive_power");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
            Map<ResourceLocation, Float> loaded = new HashMap<>();
            for (var file : files.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
                if (!"scary_monsters".equals(file.getKey().getNamespace())) continue;
                try {
                    loaded.putAll(parse(file.getValue().getAsJsonObject()));
                } catch (RuntimeException error) {
                    LOGGER.error("Skipping explosive power map {}: {}", file.getKey(), error.getMessage());
                }
            }
            sources = Map.copyOf(loaded);
        }
    }
}
