package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A dimension's name for the page, never its namespace:path (coordinator 12-03): this add-on's own name, else the
 * core's, else the name a mod commonly gives its dimension, else the path made readable ("mr_president" reads
 * "Mr President"). The id itself stays for tooltips only.
 */
public final class DimensionNames {
    private DimensionNames() {}

    /** The translation keys tried in order: this add-on's, the core's, then the two common mod conventions. */
    public static List<String> keys(ResourceLocation id) {
        String ns = id.getNamespace();
        String path = id.getPath();
        return List.of("gui.rotp_twoh.page.dimension." + ns + "." + path,
                "jojo_ripples.lifeforms.dimension." + ns + "." + path,
                "dimension." + ns + "." + path,
                ns + ".dimension." + path);
    }

    public static Component of(ResourceLocation id) {
        Language language = Language.getInstance();
        return of(id, language::has);
    }

    static Component of(ResourceLocation id, Predicate<String> known) {
        for (String key : keys(id)) {
            if (known.test(key)) {
                return Component.translatable(key);
            }
        }
        return Component.literal(readable(id.getPath()));
    }

    /** The last segment of a path, its words split at "_" and "-" and capitalised; the path itself when blank. */
    public static String readable(String path) {
        String last = path.substring(path.lastIndexOf('/') + 1);
        StringBuilder out = new StringBuilder();
        for (String word : last.split("[_\\-]+")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return out.isEmpty() ? path : out.toString();
    }
}
