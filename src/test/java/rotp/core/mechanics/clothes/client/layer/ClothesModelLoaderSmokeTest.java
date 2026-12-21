package rotp.core.mechanics.clothes.client.layer;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.imageio.ImageIO;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;

public final class ClothesModelLoaderSmokeTest {
    private static final String[] NAMESPACES = {"jojo_rotp_clothes", "jojo_ripples", "resource_pack"};

    private ClothesModelLoaderSmokeTest() {}

    public static void main(String[] args) throws IOException {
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
        checkSleeveFolds(models.get(ResourceLocation.fromNamespaceAndPath("jojo_rotp_clothes", "jotaro_p3_anime")).bakeRoot());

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
                + "broken models logged and skipped, sleeve folds.");
    }

    // D-P13A-07: overlays on the skin, such as the Rokakaka crust, cover the clothes that lie flat on it. A flat inner
    // sleeve seen through the folds cut into the raised one showed that crust as grey patches.
    private static void checkSleeveFolds(ModelPart root) throws IOException {
        int compared = 0;
        for (String name : new String[] {"jotaro_p3_anime", "jotaro_p3_manga"}) {
            var texture = ImageIO.read(ClothesModelLoaderSmokeTest.class.getResource(
                    "/assets/jojo_rotp_clothes/textures/clothes/" + name + ".png"));
            for (String arm : new String[] {"right_arm", "right_arm_slim", "left_arm", "left_arm_slim"}) {
                for (ModelPart sleeve : root.getChild(arm).children.values()) {
                    ModelPart.Cube inner = sleeve.cubes.get(0);
                    ModelPart.Cube outer = sleeve.cubes.get(1);
                    if (stand(outer) <= stand(inner)) throw new AssertionError("the raised sleeve must be the second cube: " + arm);
                    int seen = 0;
                    for (int face = 0; face < 6; face++) {
                        seen += texelsSeenThrough(texture, outer.polygons[face], inner.polygons[face]);
                    }
                    compared += seen;
                    if (seen > 0 && stand(inner) < 0.01F) {
                        throw new AssertionError(name + " " + arm + ": the raised sleeve shows " + seen
                                + " texels of a sleeve that lies flat on the skin, where skin overlays cover it");
                    }
                }
            }
        }
        System.out.println("Sleeve texels seen through folds: " + compared);
    }

    private static float stand(ModelPart.Cube cube) {
        float left = Float.MAX_VALUE;
        for (ModelPart.Vertex vertex : cube.polygons[0].vertices) left = Math.min(left, vertex.pos.x());
        return cube.minX - left;
    }

    private static int texelsSeenThrough(BufferedImage texture, ModelPart.Polygon outer, ModelPart.Polygon inner) {
        int seen = 0;
        int columns = texels(texture, outer.vertices[0], outer.vertices[1]);
        int rows = texels(texture, outer.vertices[0], outer.vertices[3]);
        for (int column = 0; column < columns; column++) {
            for (int row = 0; row < rows; row++) {
                float right = (column + 0.5F) / columns;
                float down = (row + 0.5F) / rows;
                if (!drawn(texture, outer, right, down) && drawn(texture, inner, right, down)) seen++;
            }
        }
        return seen;
    }

    private static int texels(BufferedImage texture, ModelPart.Vertex from, ModelPart.Vertex to) {
        return Math.round(Math.max(Math.abs(to.u - from.u) * texture.getWidth(), Math.abs(to.v - from.v) * texture.getHeight()));
    }

    private static boolean drawn(BufferedImage texture, ModelPart.Polygon face, float right, float down) {
        ModelPart.Vertex[] corners = face.vertices;
        float u = corners[0].u + (corners[1].u - corners[0].u) * right + (corners[3].u - corners[0].u) * down;
        float v = corners[0].v + (corners[1].v - corners[0].v) * right + (corners[3].v - corners[0].v) * down;
        int alpha = texture.getRGB((int) (u * texture.getWidth()), (int) (v * texture.getHeight())) >>> 24;
        return alpha >= 26; // the entity cut-out shaders drop a texel below 0.1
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
