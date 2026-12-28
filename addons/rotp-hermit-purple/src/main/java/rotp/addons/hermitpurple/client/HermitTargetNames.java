package rotp.addons.hermitpurple.client;

import java.util.Locale;

import rotp.addons.hermitpurple.HermitPurpleSpec;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.type.StandType;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

/**
 * What the target picker, and for a Stand, a biome and a structure the map and the skill bar too, call a target, in the
 * user's language: a player by their name, a creature and a Stand by their own names, a biome by its lang key, a
 * structure by Hermit Purple's names for the vanilla ones or the mod's own key. A target with no name anywhere shows its
 * mod's name and its id's words in title case, never the id. The server names the map: a Stand, a biome or a structure
 * whose name it does not know keeps its key, so a reader whose game knows it still sees the name.
 */
public final class HermitTargetNames {
    public static final String STRUCTURE_KEY = "rotp_zhp.structure.";

    private HermitTargetNames() {}

    public static Component name(int mode, String id) {
        if (mode == HermitPurpleSpec.TARGET_MODE_PLAYER) {
            return Component.literal(id);
        }
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) {
            return Component.literal(title(id));
        }
        return switch (mode) {
            case HermitPurpleSpec.TARGET_MODE_ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(key)
                    .filter(type -> Language.getInstance().has(type.getDescriptionId()))
                    .map(type -> (Component) type.getDescription())
                    .orElseGet(() -> fallback(key));
            case HermitPurpleSpec.TARGET_MODE_STAND -> {
                StandType stand = JojoRegistries.DEFAULT_STANDS_REG.get(key);
                yield stand != null && has(stand.name.get()) ? stand.name.get()
                        : translated(Util.makeDescriptionId("stand", key), key);
            }
            case HermitPurpleSpec.TARGET_MODE_STRUCTURE -> structure(key);
            case HermitPurpleSpec.TARGET_MODE_BIOME -> translated(key.toLanguageKey("biome"), key);
            default -> fallback(key);
        };
    }

    /** Hermit Purple's name for a vanilla structure, else the mod's {@code structure.<mod>.<path>}, else its words. */
    public static Component structure(ResourceLocation key) {
        String own = STRUCTURE_KEY + key.getNamespace() + "." + key.getPath();
        return Language.getInstance().has(own) ? Component.translatable(own)
                : translated(key.toLanguageKey("structure"), key);
    }

    /** The mod list's name for the namespace; for one no mod has, its words in title case. */
    public static String modName(String namespace) {
        String listed = SearchQuery.modName(namespace);
        return listed.equals(namespace) ? title(namespace) : listed;
    }

    public static Component fallback(ResourceLocation key) {
        return Component.literal(modName(key.getNamespace()) + " " + title(key.getPath()));
    }

    /** An id's words in title case: {@code ocean_ruin_cold} is "Ocean Ruin Cold". */
    public static String title(String path) {
        StringBuilder title = new StringBuilder();
        for (String word : path.split("[_./:\\-]+")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!title.isEmpty()) {
                title.append(' ');
            }
            title.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return title.isEmpty() ? path : title.toString();
    }

    private static Component translated(String langKey, ResourceLocation key) {
        return Component.translatableWithFallback(langKey, fallback(key).getString());
    }

    private static boolean has(Component name) {
        return !(name.getContents() instanceof TranslatableContents translatable)
                || Language.getInstance().has(translatable.getKey());
    }
}
