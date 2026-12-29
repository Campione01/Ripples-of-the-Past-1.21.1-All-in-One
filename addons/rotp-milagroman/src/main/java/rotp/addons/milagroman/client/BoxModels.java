package rotp.addons.milagroman.client;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import rotp.addons.milagroman.MilagromanAddon;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel.ModelFormat;

/** The module's geo files: Milagro Man, and the heap in its three heights. A model that cannot be read is told once a reload and not drawn. */
final class BoxModels implements ResourceManagerReloadListener {
    static final BoxModels INSTANCE = new BoxModels();
    static final String SPIRIT = "milagro_spirit";
    private static final String[] HEAPS = {"milagro_heap_1", "milagro_heap_2", "milagro_heap_3"};
    static final int HEAP_STAGES = HEAPS.length;
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Map<String, ModelPart> models = new HashMap<>();

    private BoxModels() {}

    @Nullable
    static ModelPart get(String name) {
        return INSTANCE.models.get(name);
    }

    /** @param stage 0 is the lowest */
    @Nullable
    static ModelPart heap(int stage) {
        return get(HEAPS[stage]);
    }

    @Override
    public void onResourceManagerReload(ResourceManager resources) {
        models.clear();
        load(resources, SPIRIT);
        for (String heap : HEAPS) load(resources, heap);
    }

    private void load(ResourceManager resources, String name) {
        ResourceLocation path = MilagromanAddon.id("geo/" + name + ".geo.json");
        try (Reader reader = resources.openAsReader(path)) {
            models.put(name, ParseModEntityModel.parse(JsonParser.parseReader(reader), ModelFormat.GECKO).bakeRoot());
        } catch (IOException | JsonParseException | IllegalArgumentException failure) {
            LOGGER.warn("Model {} cannot be read; it is not drawn", path, failure);
        }
    }
}
