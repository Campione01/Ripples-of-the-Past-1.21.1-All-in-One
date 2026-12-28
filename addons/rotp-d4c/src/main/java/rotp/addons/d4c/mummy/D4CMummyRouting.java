package rotp.addons.d4c.mummy;

import java.util.Set;

import javax.annotation.Nullable;

/**
 * What the mummified look does with each draw of a vessel, decided from plain names so the GameTest server can test it:
 * the body's own textures are swapped for dried copies, equipment and effects stay as they are, and an entity draw it
 * cannot read gets the stage's vertex tint.
 */
public final class D4CMummyRouting {
    public static final String DRIED_NAMESPACE = "rotp_d4c";
    private static final String DRIED_PREFIX = "mummy/";

    /** Vanilla entity render types whose factory takes the texture: the dried copy goes through the same factory. */
    public static final Set<String> SWAPPED = Set.of("entity_solid", "entity_cutout", "entity_cutout_no_cull",
            "entity_cutout_no_cull_z_offset", "entity_translucent", "entity_translucent_cull", "entity_smooth_cutout",
            "entity_no_outline");
    /**
     * The core's types on the player model: worn clothes, and the stone form and zombie skin over them. Each is a vanilla
     * type with a depth layering of its own, which the dried copy keeps.
     */
    public static final Set<String> LAYERED = Set.of("jojo_clothes", "jojo_skin_overlay");
    /** Entity-format draws that are not the body: armour, glowing eyes, emissive and energy layers, shadows, items. */
    public static final Set<String> KEPT = Set.of("armor_cutout_no_cull", "armor_decal_cutout_no_cull", "eyes",
            "breeze_eyes", "entity_translucent_emissive", "energy_swirl", "breeze_wind", "entity_shadow",
            "item_entity_translucent_cull", "dragon_explosion_alpha", "entity_glint", "entity_glint_direct",
            "armor_entity_glint");

    public enum Route {
        /** Draw with the dried copy of the texture. */
        SWAP,
        /** Draw as it is with the stage's vertex tint. */
        TINT,
        /** Draw as it is. */
        PASS
    }

    private D4CMummyRouting() {}

    /** Whether an entity at this stage is drawn mummified (never a phantom of a moment, never the core's mask pass). */
    public static boolean wraps(int stage, boolean phantom, boolean maskCapture) {
        return stage > 0 && stage <= D4CMummyLook.MAX_STAGE && !phantom && !maskCapture;
    }

    /**
     * @param name the render type's name
     * @param entityFormat whether it takes the entity vertex format
     * @param namespace its texture's namespace, null when the texture cannot be read
     * @param path its texture's path, null when the texture cannot be read
     * @param atlas whether the texture is a stitched atlas (held and worn items, blocks)
     * @param equipment whether a held or worn item or head is drawing ({@link D4CMummyEquipment#active})
     */
    public static Route route(String name, boolean entityFormat, @Nullable String namespace, @Nullable String path,
            boolean atlas, boolean equipment) {
        if (equipment) {
            return Route.PASS;
        }
        if (!entityFormat || KEPT.contains(name)) {
            return Route.PASS;
        }
        boolean known = namespace != null && path != null;
        if (known && (atlas || isDried(namespace, path))) {
            return Route.PASS;
        }
        return known && (SWAPPED.contains(name) || LAYERED.contains(name)) ? Route.SWAP : Route.TINT;
    }

    /** The path of a texture's dried copy at a stage, in the D4C namespace. */
    public static String driedPath(int stage, String namespace, String path) {
        return DRIED_PREFIX + D4CMummyLook.clamp(stage) + "/" + namespace + "/" + path;
    }

    public static boolean isDried(String namespace, String path) {
        return DRIED_NAMESPACE.equals(namespace) && path.startsWith(DRIED_PREFIX);
    }
}
