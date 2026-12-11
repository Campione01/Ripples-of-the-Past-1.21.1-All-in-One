package rotp.addons.twoh.client.canonfx.real;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The realistic FX's programs (CANON-FX.md 12.3, 12.8): the shared ones, and each effect's own, which its
 * {@link RealFxItem} declares (an effect's lane adds programs in its own item file, never here). Built together after
 * each resource reload; a program that fails is logged by the caller and the realistic FX fall back to the classic ones.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxShaders {
    /** Where the files are, under the add-on's assets. */
    public static final String ROOT = "shaders/realfx/";

    /** A program: its name, its two files (under {@link #ROOT}) and its vertex attributes in location order. */
    public record Spec(String name, String vertex, String fragment, List<String> attributes) {
        public static Spec fullscreen(String name, String fragment) {
            return new Spec(name, "fullscreen.vsh", fragment, List.of());
        }
    }

    public static final String COPY = "copy";
    public static final String RIBBON = "ribbon";
    public static final String SMOKE = "sprite_smoke";
    public static final String GLOW = "sprite_glow";
    public static final String DISTORT = "distort";
    public static final String DECAL_SURFACE = "decal_surface";
    public static final String DECAL_SCORCH = "decal_scorch";
    public static final String DOF_MAP = "dofmap";
    public static final String BLOOM = "bloom";
    public static final String COMPOSITE = "composite";

    static final List<String> SPRITE_ATTRIBUTES = List.of("aPos", "aColor", "aParams", "aTrail");
    static final List<String> DECAL_ATTRIBUTES = List.of("aCentre", "aKind", "aG1", "aG2", "aG3");

    /** The shared programs. */
    public static final List<Spec> SHARED = List.of(
            Spec.fullscreen(COPY, "copy.fsh"),
            new Spec(RIBBON, "ribbon.vsh", "ribbon.fsh", List.of("aA", "aB", "aWidths", "aColor", "aTint")),
            new Spec(SMOKE, "sprite.vsh", "sprite_smoke.fsh", SPRITE_ATTRIBUTES),
            new Spec(GLOW, "sprite.vsh", "sprite_glow.fsh", SPRITE_ATTRIBUTES),
            new Spec(DISTORT, "distort.vsh", "distort.fsh",
                    List.of("aCentre", "aAxis", "aShape", "aWindow", "aDrift", "aExtra")),
            new Spec(DECAL_SURFACE, "decal.vsh", "decal_surface.fsh", DECAL_ATTRIBUTES),
            new Spec(DECAL_SCORCH, "decal.vsh", "decal_scorch.fsh", DECAL_ATTRIBUTES),
            new Spec(DOF_MAP, "dofmap.vsh", "dofmap.fsh", List.of("aRect", "aDistance")),
            Spec.fullscreen(BLOOM, "bloom.fsh"),
            Spec.fullscreen(COMPOSITE, "composite.fsh"));

    private static final Map<String, RealFxProgram> PROGRAMS = new HashMap<>();
    private static boolean built;

    private RealFxShaders() {}

    /** Every program to build: the shared ones, then the items' (in the items' order). */
    public static List<Spec> all(List<? extends RealFxItem> items) {
        Map<String, Spec> out = new LinkedHashMap<>();
        for (Spec s : SHARED) {
            out.put(s.name(), s);
        }
        for (RealFxItem item : items) {
            for (Spec s : item.programs()) {
                if (out.put(s.name(), s) != null) {
                    throw new IllegalStateException("two realistic FX programs are called " + s.name());
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Builds every program (on the render thread); the old ones go. Throws on the first failure, leaving none built. */
    public static void build(List<Spec> specs, Function<String, String> read) {
        close();
        Map<String, RealFxProgram> made = new HashMap<>();
        try {
            for (Spec s : specs) {
                made.put(s.name(), RealFxProgram.build(s.name(), s.vertex(), s.fragment(), s.attributes(), read));
            }
        } catch (RuntimeException e) {
            made.values().forEach(RealFxProgram::delete);
            throw e;
        }
        PROGRAMS.putAll(made);
        built = true;
    }

    public static boolean built() {
        return built;
    }

    /** A built program; null before a build or for an unknown name. */
    @Nullable
    public static RealFxProgram get(String name) {
        return PROGRAMS.get(name);
    }

    public static RealFxProgram require(String name) {
        RealFxProgram p = PROGRAMS.get(name);
        if (p == null) {
            throw new IllegalStateException("no realistic FX program " + name);
        }
        return p;
    }

    public static void close() {
        PROGRAMS.values().forEach(RealFxProgram::delete);
        PROGRAMS.clear();
        built = false;
    }
}
