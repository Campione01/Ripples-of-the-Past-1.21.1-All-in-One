package rotp.addons.twoh.overwrite.revive;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

final class ReviveRules extends SimplePreparableReloadListener<ReviveSnapshot.Rules> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath(
            "rotp_twoh", "rotp_twoh/revive_rules.json");

    private static volatile ReviveSnapshot.Rules current = ReviveSnapshot.Rules.DEFAULT;

    static ReviveSnapshot.Rules current() {
        return current;
    }

    @Override
    protected ReviveSnapshot.Rules prepare(ResourceManager manager, ProfilerFiller profiler) {
        var resource = manager.getResource(FILE);
        if (resource.isEmpty()) {
            return ReviveSnapshot.Rules.DEFAULT;
        }

        try (var reader = resource.get().openAsReader()) {
            var json = GsonHelper.convertToJsonObject(JsonParser.parseReader(reader), FILE.toString());
            Set<String> keep = Set.copyOf(paths(json, "keep_item_paths", List.of("Offers")));
            List<String> death = paths(json, "at_death_paths", List.of());
            Map<ResourceLocation, String> owners = new HashMap<>();
            if (json.has("owner_paths")) {
                for (var owner : GsonHelper.getAsJsonObject(json, "owner_paths").entrySet()) {
                    owners.put(ResourceLocation.parse(owner.getKey()),
                            checkedPath(GsonHelper.convertToString(owner.getValue(), owner.getKey())));
                }
            }
            return new ReviveSnapshot.Rules(owners, keep, death);
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[TWOH-OVERWRITE] Cannot load {}", FILE, ex);
            return current;
        }
    }

    private static List<String> paths(JsonObject json, String name, List<String> fallback) {
        if (!json.has(name)) {
            return fallback;
        }
        List<String> paths = new ArrayList<>();
        for (var path : GsonHelper.getAsJsonArray(json, name)) {
            paths.add(checkedPath(GsonHelper.convertToString(path, name)));
        }
        return paths;
    }

    private static String checkedPath(String path) {
        if (path.isBlank() || path.startsWith(".") || path.endsWith(".") || path.contains("..")) {
            throw new IllegalArgumentException("Invalid revive NBT path " + path);
        }
        return path;
    }

    @Override
    protected void apply(ReviveSnapshot.Rules rules, ResourceManager manager, ProfilerFiller profiler) {
        current = rules;
    }
}

