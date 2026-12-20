package rotp.core.mechanics.clothes.client.layer;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;

public final class ClothesModelLoaderSmokeTest {
    private static final String[] NAMESPACES = {"jojo_rotp_clothes", "jojo_ripples", "resource_pack"};

    private ClothesModelLoaderSmokeTest() {}

    public static void main(String[] args) {
        Resource resource = new Resource(pack("bundled-clothes-test"), () -> {
            var stream = ClothesModelLoaderSmokeTest.class.getResourceAsStream(
                    "/assets/jojo_rotp_clothes/geo/clothes/jotaro_p3_anime.geo.json");
            if (stream == null) throw new IOException("Missing bundled Jotaro clothes model");
            return stream;
        });
        Map<ResourceLocation, Resource> resources = new LinkedHashMap<>();
        for (String namespace : NAMESPACES) {
            resources.put(ResourceLocation.fromNamespaceAndPath(namespace,
                    "geo/clothes/jotaro_p3_anime.geo.json"), resource);
        }
        resources.put(ResourceLocation.fromNamespaceAndPath("unrelated", "geo/other.geo.json"), resource);
        resources.put(ResourceLocation.fromNamespaceAndPath("unrelated", "geo/clothes/readme.txt"), resource);

        var models = new ClothesModelLoader().prepare(manager(resources), InactiveProfiler.INSTANCE);
        if (models.size() != 3) {
            throw new AssertionError("Expected all three clothing namespaces, got " + models.keySet());
        }
        checkGoodModels(models);

        // R775 live re-check CLOTHES-1: as in official, a broken pack model is logged and left out, and the rest load.
        resources.put(ResourceLocation.fromNamespaceAndPath("broken_pack", "geo/clothes/syntax.geo.json"),
                text("{\"format_version\": \"1.12.0\", \"minecraft:geometry\": ["));
        resources.put(ResourceLocation.fromNamespaceAndPath("broken_pack", "geo/clothes/null.geo.json"), text("null"));
        resources.put(ResourceLocation.fromNamespaceAndPath("broken_pack", "geo/clothes/shape.geo.json"),
                text("{\"minecraft:geometry\": []}"));
        List<String> errors = captureErrors();
        try {
            models = new ClothesModelLoader().prepare(manager(resources), InactiveProfiler.INSTANCE);
        }
        catch (RuntimeException e) {
            throw new AssertionError("a broken clothes model must be logged and skipped, not stop the reload", e);
        }
        if (models.size() != 3 || models.keySet().stream().anyMatch(key -> key.getNamespace().equals("broken_pack"))) {
            throw new AssertionError("a broken clothes model must be left out while the good ones load, got " + models.keySet());
        }
        checkGoodModels(models);
        for (String broken : new String[] {"broken_pack:syntax", "broken_pack:geo/clothes/null.geo.json", "broken_pack:shape"}) {
            if (errors.stream().noneMatch(error -> error.contains(broken))) {
                throw new AssertionError("a broken clothes model must be logged as an error: " + broken + " in " + errors);
            }
        }
        System.out.println("Clothes model loader smoke test passed: bundled/core/custom namespaces, path filter, real geometry, "
                + "broken models logged and skipped.");
    }

    private static void checkGoodModels(Map<ResourceLocation, LayerDefinition> models) {
        for (String namespace : NAMESPACES) {
            var key = ResourceLocation.fromNamespaceAndPath(namespace, "jotaro_p3_anime");
            var definition = models.get(key);
            if (definition == null || definition.bakeRoot().getAllParts().noneMatch(part -> !part.cubes.isEmpty())) {
                throw new AssertionError("Missing or empty parsed clothing model: " + key);
            }
        }
    }

    private static List<String> captureErrors() {
        List<String> errors = new ArrayList<>();
        AbstractAppender appender = new AbstractAppender("clothes-loader-errors", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (event.getLevel().isMoreSpecificThan(Level.ERROR)) {
                    errors.add(event.getMessage().getFormattedMessage());
                }
            }
        };
        appender.start();
        ((org.apache.logging.log4j.core.Logger) LogManager.getLogger("rotp.core.core.JojoMod")).addAppender(appender);
        return errors;
    }

    private static PackResources pack(String id) {
        return (PackResources) Proxy.newProxyInstance(
                PackResources.class.getClassLoader(), new Class<?>[] {PackResources.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("packId")) return id;
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static Resource text(String json) {
        return new Resource(pack("broken-pack"), () -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    @SuppressWarnings("unchecked")
    private static ResourceManager manager(Map<ResourceLocation, Resource> resources) {
        return (ResourceManager) Proxy.newProxyInstance(
                ResourceManager.class.getClassLoader(), new Class<?>[] {ResourceManager.class},
                (proxy, method, arguments) -> {
                    if (!method.getName().equals("listResources")) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    String prefix = arguments[0] + "/";
                    Predicate<ResourceLocation> filter = (Predicate<ResourceLocation>) arguments[1];
                    Map<ResourceLocation, Resource> found = new LinkedHashMap<>();
                    resources.forEach((path, entry) -> {
                        if (path.getPath().startsWith(prefix) && filter.test(path)) found.put(path, entry);
                    });
                    return found;
                });
    }
}
