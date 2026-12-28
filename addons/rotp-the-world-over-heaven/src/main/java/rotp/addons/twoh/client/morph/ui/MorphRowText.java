package rotp.addons.twoh.client.morph.ui;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwText;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The morph row's words and pictures. The title names the species by vanilla's own entity name; a slot is named by its
 * ability (morph.rotp_twoh.ability.&lt;type&gt;, shoot_projectile by what the species fires) and drawn with a vanilla
 * item's texture (the coordinator's ruling, 2026-11-27: by ResourceLocation, never copied), the species' own where it
 * has one (MorphRowSpecies), and one of ours only where vanilla has nothing that fits (textures/gui/morph).
 */
public final class MorphRowText {
    private static final String ITEM = "minecraft:textures/item/%s.png";

    /** Each ability type's picture when the species has none of its own. */
    static final Map<String, String> TYPE_ICONS = Map.ofEntries(
            Map.entry("explode", item("gunpowder")), Map.entry("shoot_projectile", item("arrow")),
            Map.entry("teleport", item("ender_pearl")),
            Map.entry("summon_fangs", "rotp_twoh:textures/gui/morph/evoker_fangs.png"),
            Map.entry("beam", item("prismarine_shard")), Map.entry("sonic_boom", item("echo_shard")),
            Map.entry("area_effect", item("heart_of_the_sea")), Map.entry("roar", item("goat_horn")),
            Map.entry("ram", item("goat_horn")), Map.entry("toss", item("iron_ingot")),
            Map.entry("leap", item("rabbit_foot")), Map.entry("dash", item("sugar")),
            Map.entry("self_effect", item("fermented_spider_eye")), Map.entry("play_dead", item("axolotl_bucket")),
            Map.entry("clear_effects", item("milk_bucket")), Map.entry("saturate", item("mushroom_stew")),
            Map.entry("lay_item", item("egg")), Map.entry("dig", item("torchflower_seeds")),
            Map.entry("graze", item("wheat")), Map.entry("ink", item("ink_sac")),
            Map.entry("puff", item("pufferfish")), Map.entry("tongue", item("slime_ball")),
            Map.entry("call_friends", "minecraft:textures/block/cracked_stone_bricks.png"),
            Map.entry("infect", item("rotten_flesh")));

    /** What a slot shows for an ability no table names (a data pack's own): a plain book. */
    static final ResourceLocation FALLBACK_ICON = ResourceLocation.parse(item("book"));

    /** The row is asked for every frame: each picture's location is parsed once (render thread only). */
    private static final Map<String, ResourceLocation> PARSED = new HashMap<>();

    private MorphRowText() {}

    private static String item(String path) {
        return String.format(ITEM, path);
    }

    /** "Form: Blaze": the species by its vanilla entity name (entity.&lt;namespace&gt;.&lt;path&gt;). */
    public static Component title(ResourceLocation species) {
        return Component.translatable("gui.rotp_twoh.morph.row", Component.translatableWithFallback("entity."
                + species.getNamespace() + "." + species.getPath().replace('/', '.'), OwText.words(species.toString())));
    }

    /** The ability's name; shoot_projectile by the projectile this species fires when the table knows it. */
    public static Component name(ResourceLocation ability, @Nullable ResourceLocation species) {
        String type = ability.getPath();
        String key = "morph.rotp_twoh.ability." + type;
        String projectile = species != null ? MorphRowSpecies.PROJECTILE.get(species + "/" + type) : null;
        if (projectile != null) {
            key = key + "." + projectile;
        }
        return Component.translatableWithFallback(key, OwText.words(type));
    }

    /** The slot's 16 x 16 texture: the species' own, else the ability type's, else a book. */
    public static ResourceLocation icon(ResourceLocation ability, @Nullable ResourceLocation species) {
        String type = ability.getPath();
        String own = species != null ? MorphRowSpecies.ICON.get(species + "/" + type) : null;
        String path = own != null ? own : TYPE_ICONS.get(type);
        return path != null ? PARSED.computeIfAbsent(path, ResourceLocation::parse) : FALLBACK_ICON;
    }
}
