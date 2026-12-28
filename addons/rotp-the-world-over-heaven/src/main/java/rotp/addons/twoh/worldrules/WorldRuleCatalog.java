package rotp.addons.twoh.worldrules;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import rotp.addons.twoh.worldrules.compat.WorldRuleAdapters;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/** Reloads the datapack rule catalogue as one immutable snapshot. */
public final class WorldRuleCatalog extends SimplePreparableReloadListener<Map<ResourceLocation, WorldRuleDefinition>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final FileToIdConverter RULE_FILES = FileToIdConverter.json("rotp_twoh/world_rules");
    // The world view can send up to 4096 availability rows, at most four scopes by two forms per definition.
    private static final int MAX_DEFINITIONS = 512;

    private static volatile Snapshot current = new Snapshot(0, List.of(), Map.of(), Map.of(), Map.of(),
            WorldRuleGameRuleIndex.Settings.DEFAULT);
    private static Map<ResourceLocation, WorldRuleDefinition> manual = Map.of();
    private static Map<ResourceLocation, WorldRuleDefinition> pending;
    private static Supplier<WorldRuleGameRuleIndex.Settings> autoSettings = () -> WorldRuleGameRuleIndex.Settings.DEFAULT;
    private final boolean immediate;

    public WorldRuleCatalog() {
        this(true);
    }

    WorldRuleCatalog(boolean immediate) {
        this.immediate = immediate;
    }

    public static Supplier<WorldRuleGameRuleIndex.Settings> configureAuto(Supplier<WorldRuleGameRuleIndex.Settings> settings) {
        var previous = autoSettings;
        autoSettings = settings;
        return previous;
    }

    public static long revision() {
        return current.revision();
    }

    static Snapshot snapshot() {
        return current;
    }

    static WorldRuleGameRuleIndex.Settings gameruleSettings() {
        return current.settings();
    }

    @Nullable
    static WorldRuleGameRuleIndex.Registered<?> registered(String key) {
        return current.registered().get(key);
    }

    /** Publish only after the whole server datapack reload succeeded. */
    public static void commitReload() {
        if (pending != null) {
            manual = pending;
            pending = null;
            refresh();
        }
    }

    public static void refresh() {
        var configured = autoSettings.get();
        var registered = WorldRuleGameRuleIndex.collect();
        Map<ResourceLocation, WorldRuleDefinition> combined = new LinkedHashMap<>();
        Map<String, WorldRuleGameruleOrigins.Source> sources = new HashMap<>();
        var manualKeys = new HashSet<String>();
        for (var rule : manual.values()) {
            if (rule.gamerule() != null) {
                String key = rule.gamerule().key();
                manualKeys.add(key);
                if (configured.excluded(key)) continue;
                resolveSource(registered.get(key), configured, sources);
            }
            if (rule.handler().adapter() && !WorldRuleAdapters.installed(rule.handler())) continue;
            combined.put(rule.id(), rule);
        }
        WorldRuleGameRuleIndex.COVERED.forEach((key, path) -> {
            var id = ResourceLocation.fromNamespaceAndPath("rotp_twoh", path);
            var definition = manual.get(id);
            if (definition != null && definition.scopes().contains(Scope.UNIVERSE)) manualKeys.add(key);
        });
        String firstOmitted = null;
        int omitted = 0;
        for (var entry : registered.entrySet()) {
            String key = entry.getKey();
            if (manualKeys.contains(key) || configured.excluded(key)) continue;
            var rule = entry.getValue().definition(configured);
            if (rule == null || combined.containsKey(rule.id())) continue;
            if (combined.size() >= MAX_DEFINITIONS) {
                if (firstOmitted == null) firstOmitted = key;
                omitted++;
                continue;
            }
            combined.put(rule.id(), rule);
            resolveSource(entry.getValue(), configured, sources);
        }
        if (omitted > 0) {
            LOGGER.warn("[TWOH-WORLD-RULES] Omitted {} automatic rules after {} definitions (first: {})",
                    omitted, MAX_DEFINITIONS, firstOmitted);
        }
        var definitions = List.copyOf(combined.values());
        if (!definitions.equals(current.definitions()) || !sources.equals(current.sources())
                || !configured.equals(current.settings()) || !registered.keySet().equals(current.registered().keySet())) {
            current = new Snapshot(current.revision() + 1, definitions, Map.copyOf(combined), Map.copyOf(registered),
                    Map.copyOf(sources), configured);
        }
    }

    private static void resolveSource(@Nullable WorldRuleGameRuleIndex.Registered<?> rule,
            WorldRuleGameRuleIndex.Settings settings, Map<String, WorldRuleGameruleOrigins.Source> sources) {
        if (rule != null) {
            var source = WorldRuleGameruleOrigins.resolve(rule, settings);
            if (source != null) sources.put(rule.key().getId(), source);
        }
    }

    @Nullable
    public static WorldRuleDefinition get(ResourceLocation id) {
        return id == null ? null : current.byId().get(id);
    }

    public static List<WorldRuleDefinition> definitions() {
        return current.definitions();
    }

    @Override
    protected Map<ResourceLocation, WorldRuleDefinition> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, List<Resource>> stacks = RULE_FILES.listMatchingResourceStacks(manager);
        List<ResourceLocation> files = stacks.keySet().stream()
                .sorted(Comparator.comparing(file -> RULE_FILES.fileToId(file).toString()))
                .toList();
        Map<ResourceLocation, WorldRuleDefinition> definitions = new LinkedHashMap<>();
        Map<ResourceLocation, JsonObject> healing = new LinkedHashMap<>();
        for (ResourceLocation file : files) {
            if (definitions.size() + healing.size() == MAX_DEFINITIONS) {
                LOGGER.warn("[TWOH-WORLD-RULES] Skipping remaining rule files after {} definitions", MAX_DEFINITIONS);
                break;
            }
            ResourceLocation id = RULE_FILES.fileToId(file);
            try {
                JsonObject json = read(stacks.get(file));
                if (json == null) {
                    continue;
                }
                if (WorldRuleDefinition.heals(json)) {
                    healing.put(id, json);
                }
                else {
                    definitions.put(id, WorldRuleDefinition.fromJson(id, json, definitions));
                }
            }
            catch (IOException | RuntimeException error) {
                notLoaded(file, error);
            }
        }
        healing.forEach((id, json) -> {
            try {
                definitions.put(id, WorldRuleDefinition.fromJson(id, json, definitions));
            }
            catch (RuntimeException error) {
                notLoaded(RULE_FILES.idToFile(id), error);
            }
        });
        return java.util.Collections.unmodifiableMap(definitions);
    }

    private static void notLoaded(ResourceLocation file, Exception error) {
        LOGGER.error("[TWOH-WORLD-RULES] Cannot load {}: {}", file, error.getMessage());
    }

    @Override
    protected void apply(Map<ResourceLocation, WorldRuleDefinition> loaded, ResourceManager manager, ProfilerFiller profiler) {
        if (immediate) {
            manual = loaded;
            refresh();
        } else {
            pending = loaded;
        }
    }

    @Nullable
    private static JsonObject read(List<Resource> stack) throws IOException {
        boolean disabled = false;
        for (Resource resource : stack.reversed()) {
            JsonObject json;
            try (var reader = resource.openAsReader()) {
                var value = JsonParser.parseReader(reader);
                if (!value.isJsonObject()) {
                    throw new IllegalArgumentException("Expected a rule object");
                }
                json = value.getAsJsonObject();
            }
            // A short disable preserves the lower pack's catalogue entry and display metadata.
            if (json.size() == 1 && new JsonPrimitive(false).equals(json.get("enabled"))) {
                disabled = true;
                continue;
            }
            if (disabled) {
                json.addProperty("enabled", false);
            }
            return json;
        }
        return null;
    }

    record Snapshot(long revision, List<WorldRuleDefinition> definitions, Map<ResourceLocation, WorldRuleDefinition> byId,
            Map<String, WorldRuleGameRuleIndex.Registered<?>> registered,
            Map<String, WorldRuleGameruleOrigins.Source> sources, WorldRuleGameRuleIndex.Settings settings) {}
}
