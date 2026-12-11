package rotp.addons.twoh.overwrite;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** Datapack catalogue, published and synced as one immutable snapshot. */
public final class OverwriteDefinitions {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final FileToIdConverter OP_FILES = FileToIdConverter.json("rotp_twoh/overwrite_ops");
    private static final ResourceLocation TUNING_FILE =
            ResourceLocation.fromNamespaceAndPath("rotp_twoh", "rotp_twoh/overwrite_tuning.json");
    public static final int ACTIVE_WAVE = 2;
    private static final Set<Handler> ACTIVE_WAVE_FOUR_HANDLERS =
            Set.of(Handler.SEAL_ALL, Handler.STAND_ERASE, Handler.STAND_AWAKENING,
                    Handler.WORLD_EFFECT_CANCEL, Handler.WORLD_EFFECT_ALTER);

    private static volatile Snapshot current = new Snapshot(List.of(), OverwriteTuning.DEFAULT);

    private OverwriteDefinitions() {}

    public static Snapshot current() {
        return current;
    }

    public static final class Snapshot {
        private final List<OverwriteOperationDefinition> operations;
        private final Map<ResourceLocation, Integer> indices;
        private final OverwriteTuning tuning;

        public Snapshot(List<OverwriteOperationDefinition> operations, OverwriteTuning tuning) {
            this.operations = operations.stream()
                    .sorted(Comparator.comparing(operation -> operation.id().toString()))
                    .toList();
            this.tuning = Objects.requireNonNull(tuning, "tuning");
            Map<ResourceLocation, Integer> indices = new HashMap<>();
            for (int index = 0; index < this.operations.size(); index++) {
                ResourceLocation id = this.operations.get(index).id();
                if (indices.put(id, index) != null) {
                    throw new IllegalArgumentException("Duplicate overwrite operation " + id);
                }
            }
            this.indices = Map.copyOf(indices);
        }

        public List<OverwriteOperationDefinition> operations() {
            return operations;
        }

        public OverwriteTuning tuning() {
            return tuning;
        }

        public OverwriteOperationDefinition operation(ResourceLocation id) {
            return operation(indexOf(id));
        }

        public OverwriteOperationDefinition operation(int index) {
            return index >= 0 && index < operations.size() ? operations.get(index) : null;
        }

        public int indexOf(ResourceLocation id) {
            return id == null ? -1 : indices.getOrDefault(id, -1);
        }

        public JsonObject toJson() {
            JsonObject json = new JsonObject();
            JsonObject files = new JsonObject();
            for (OverwriteOperationDefinition operation : operations) {
                files.add(operation.id().toString(), operation.toJson());
            }
            json.add("operations", files);
            json.add("tuning", tuning.toJson());
            return json;
        }

        public static Snapshot fromJson(JsonObject json) {
            OverwriteOperationDefinition.onlyFields(json, Set.of("operations", "tuning"), "definition snapshot");
            JsonObject files = OverwriteOperationDefinition.readObject(json.get("operations"), "operations");
            List<OverwriteOperationDefinition> definitions = new ArrayList<>();
            for (var entry : files.entrySet()) {
                ResourceLocation id = OverwriteOperationDefinition.resourceId(entry.getKey(), "operations");
                definitions.add(OverwriteOperationDefinition.fromJson(id,
                        OverwriteOperationDefinition.readObject(entry.getValue(), entry.getKey())));
            }
            return new Snapshot(definitions,
                    OverwriteTuning.fromJson(OverwriteOperationDefinition.readObject(json.get("tuning"), "tuning")));
        }
    }

    public static final class Loader extends SimplePreparableReloadListener<Snapshot> {
        @Override
        protected Snapshot prepare(ResourceManager manager, ProfilerFiller profiler) {
            return read(manager, current().tuning(), error -> LOGGER.error("[TWOH-OVERWRITE] {}", error));
        }

        @Override
        protected void apply(Snapshot loaded, ResourceManager manager, ProfilerFiller profiler) {
            current = loaded;
        }
    }

    /** Reads the highest-priority definitions in the active resource stack. Each bad file gets one diagnostic. */
    public static Snapshot read(ResourceManager manager, OverwriteTuning previous, Consumer<String> reportError) {
        List<OverwriteOperationDefinition> operations = new ArrayList<>();
        OP_FILES.listMatchingResourceStacks(manager)
                .forEach((file, stack) -> {
                    try {
                        OverwriteOperationDefinition operation = readOperation(OP_FILES.fileToId(file), stack);
                        if (operation != null && operation.handler() == OverwriteOperationDefinition.Handler.CURIOS_SLOTS
                                && !rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.loaded()) return;
                        if (operation != null && operation.handler() == OverwriteOperationDefinition.Handler.INDIVIDUAL_TIME
                                && !IndividualTimeOverwrite.available()) return;
                        if (operation != null && (operation.wave() <= ACTIVE_WAVE
                                || (operation.wave() == 4 && ACTIVE_WAVE_FOUR_HANDLERS.contains(operation.handler())))) {
                            validateRegistryChoices(operation);
                            operations.add(operation);
                        }
                    }
                    catch (IOException | RuntimeException error) {
                        reportError.accept("Cannot load " + file + ": " + error.getMessage());
                    }
                });
        OverwriteTuning tuning = previous;
        var resource = manager.getResource(TUNING_FILE);
        if (resource.isPresent()) {
            try {
                tuning = OverwriteTuning.fromJson(readJson(resource.get(), TUNING_FILE.toString()));
            }
            catch (IOException | RuntimeException error) {
                reportError.accept("Cannot load " + TUNING_FILE + ": " + error.getMessage());
            }
        }
        return new Snapshot(operations, tuning);
    }

    private static OverwriteOperationDefinition readOperation(ResourceLocation id, List<Resource> resources)
            throws IOException {
        // A short disable can leave the lower pack's display metadata in the catalogue.
        boolean disabled = false;
        for (Resource resource : resources.reversed()) {
            JsonObject json = readJson(resource, id.toString());
            if (json.size() == 1 && json.has("enabled")
                    && !OverwriteOperationDefinition.readBoolean(json.get("enabled"), "enabled")) {
                disabled = true;
                continue;
            }
            if (disabled) {
                json.addProperty("enabled", false);
            }
            return OverwriteOperationDefinition.fromJson(id, json);
        }
        return null;
    }

    private static void validateRegistryChoices(OverwriteOperationDefinition operation) {
        for (ResourceLocation attribute : operation.attributes()) {
            if (!BuiltInRegistries.ATTRIBUTE.containsKey(attribute)) {
                throw new IllegalArgumentException("Unknown attribute " + attribute);
            }
        }
        if (operation.handler() == OverwriteOperationDefinition.Handler.EFFECT) {
            for (String option : operation.options()) {
                if (!BuiltInRegistries.MOB_EFFECT.containsKey(ResourceLocation.parse(option))) {
                    throw new IllegalArgumentException("Unknown effect " + option);
                }
            }
        }
    }

    private static JsonObject readJson(Resource resource, String name) throws IOException {
        try (var reader = resource.openAsReader()) {
            return OverwriteOperationDefinition.readObject(JsonParser.parseReader(reader), name);
        }
    }
}
