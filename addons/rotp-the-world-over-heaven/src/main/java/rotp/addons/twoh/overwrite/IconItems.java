package rotp.addons.twoh.overwrite;

import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/**
 * The item the page draws for a type it has no portrait for: the item that stands for an entity (a minecart, a boat:
 * pass H1-D10), an item itself, or a block's item. No client classes, so a GameTest can call it.
 */
public final class IconItems {
    /** Entities whose item has another name (pass H1-D10); any other type tries the item of its own id. */
    private static final Map<String, String> RENAMED = Map.ofEntries(
            Map.entry("minecraft:boat", "minecraft:oak_boat"),
            Map.entry("minecraft:chest_boat", "minecraft:oak_chest_boat"),
            Map.entry("minecraft:spawner_minecart", "minecraft:minecart"),
            Map.entry("minecraft:leash_knot", "minecraft:lead"),
            Map.entry("minecraft:eye_of_ender", "minecraft:ender_eye"),
            Map.entry("minecraft:fishing_bobber", "minecraft:fishing_rod"),
            Map.entry("minecraft:fireball", "minecraft:fire_charge"),
            Map.entry("minecraft:small_fireball", "minecraft:fire_charge"),
            Map.entry("minecraft:dragon_fireball", "minecraft:dragon_breath"),
            Map.entry("minecraft:wither_skull", "minecraft:wither_skeleton_skull"),
            Map.entry("minecraft:breeze_wind_charge", "minecraft:wind_charge"),
            Map.entry("minecraft:experience_orb", "minecraft:experience_bottle"),
            Map.entry("minecraft:potion", "minecraft:splash_potion"));
    // An item id can also be an entity's (minecraft:potion, the thrown potion; minecraft:chicken, raw chicken), so an
    // item's own type is sent under this path: no entity has it, and it skips the entity renames above.
    private static final String ITEM = "item/";

    private IconItems() {}

    /** The type a row sends for an item of its own (a block or item vessel), drawn as that item and nothing else. */
    public static ResourceLocation itemType(ResourceLocation item) {
        return item.withPrefix(ITEM);
    }

    /** The item for the type, or null: the item of its id (or its renamed one), else the item of a block of that id. */
    @Nullable
    public static Item of(ResourceLocation type) {
        if (type.getPath().startsWith(ITEM)) {
            return item(type.withPath(type.getPath().substring(ITEM.length())));
        }
        ResourceLocation id = ResourceLocation.tryParse(RENAMED.getOrDefault(type.toString(), type.toString()));
        return id == null ? null : item(id);
    }

    @Nullable
    private static Item item(ResourceLocation id) {
        Item item = BuiltInRegistries.ITEM.getOptional(id)
                .or(() -> BuiltInRegistries.BLOCK.getOptional(id).map(Block::asItem))
                .orElse(Items.AIR);
        return item == Items.AIR ? null : item;
    }
}
