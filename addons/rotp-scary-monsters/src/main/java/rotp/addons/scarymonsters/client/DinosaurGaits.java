package rotp.addons.scarymonsters.client;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

/**
 * The gaits sidecar (CONTROLLER-SPEC 2): for each kind, the length of its walk and run loops and the ground speed they
 * plant the feet for, which the art lanes generate with the clips into one file for every kind. A kind without an entry
 * keeps the walk timed by its age (the clips made before the sidecar).
 */
final class DinosaurGaits {
    private static final Logger LOGGER = LogUtils.getLogger();
    // GeckoLib scans the animations directory on reload.
    static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath("scary_monsters",
            "dinosaur_gaits/dinosaur_gaits.json");
    /** The fastest a loop without its own max_rate plays, as a multiple of its design speed. */
    static final float DEFAULT_MAX_RATE = 1.5F;
    private static final String MODEL_PREFIX = "dinosaur_";

    /** One loop: its length in seconds, the speed it plants the feet for (model units a second), its cadence clamp. */
    record Loop(float length, float designSpeed, float maxRate) {}

    /** A kind's walk, and its run (null: it walks at any speed). */
    record Gaits(Loop walk, @Nullable Loop run) {
        /** The speed it starts running above (model units a second): between the two loops' design speeds. */
        float runAbove() {
            return run == null ? Float.POSITIVE_INFINITY : (float) Math.sqrt(walk.designSpeed() * run.designSpeed());
        }
    }

    private static Map<String, Gaits> loaded = Map.of();

    private DinosaurGaits() {}

    /** The gaits of a kind's clips by its model id ({@code dinosaur_velociraptor} is the entry {@code velociraptor}). */
    @Nullable
    static Gaits of(ResourceLocation model) {
        return loaded.get(key(model));
    }

    static String key(ResourceLocation model) {
        String path = model.getPath();
        return path.startsWith(MODEL_PREFIX) ? path.substring(MODEL_PREFIX.length()) : path;
    }

    static void use(Map<String, Gaits> gaits) {
        loaded = Map.copyOf(gaits);
    }

    /** Every pack's sidecar, a higher pack's entry over a lower one's. */
    static void reload(ResourceManager resources) {
        Map<String, Gaits> gaits = new HashMap<>();
        for (Resource resource : resources.getResourceStack(FILE)) {
            try (var reader = resource.openAsReader()) {
                gaits.putAll(parse(JsonParser.parseReader(reader).getAsJsonObject(), resource.sourcePackId()));
            } catch (IOException | RuntimeException error) {
                LOGGER.warn("Could not read the dinosaur gaits in {}", resource.sourcePackId(), error);
            }
        }
        use(gaits);
    }

    /** The entries of one sidecar; an entry that does not read is left out (its kind keeps the age-timed walk). */
    static Map<String, Gaits> parse(JsonObject json, String source) {
        Map<String, Gaits> gaits = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            try {
                JsonObject loops = entry.getValue().getAsJsonObject();
                if (!loops.has("walk")) throw new IllegalArgumentException("no walk");
                gaits.put(entry.getKey(), new Gaits(loop(loops.getAsJsonObject("walk")),
                        loops.has("run") ? loop(loops.getAsJsonObject("run")) : null));
            } catch (RuntimeException error) {
                LOGGER.warn("Dinosaur gaits of {} in {} left out: {}", entry.getKey(), source, error.getMessage());
            }
        }
        return gaits;
    }

    private static Loop loop(JsonObject json) {
        float length = json.get("length").getAsFloat();
        float speed = json.get("design_speed").getAsFloat();
        float maxRate = json.has("max_rate") ? json.get("max_rate").getAsFloat() : DEFAULT_MAX_RATE;
        if (!(length > 0.0F) || !(speed > 0.0F) || !(maxRate > 0.0F) || !Float.isFinite(length + speed + maxRate)) {
            throw new IllegalArgumentException("length, design_speed and max_rate must be positive");
        }
        return new Loop(length, speed, maxRate);
    }
}
