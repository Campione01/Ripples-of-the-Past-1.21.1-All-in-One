package rotp.addons.scarymonsters.tool;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;

/**
 * The "Dinosaurized" prefix of a dinosaurized item's name (design 6.3). The name is a translation of two arguments, the
 * cyan prefix and the item's own name, so only the prefix is cyan: the rarity colour the caller puts on the whole name
 * still reaches the item's own name, and each language orders the two parts itself.
 */
public final class DinosaurizedNames {
    public static final String NAME_KEY = "scary_monsters.dinosaurized.name";
    public static final String PREFIX_KEY = "scary_monsters.dinosaurized.prefix";
    /** The theme cyan of the glint and the outlines (MotionVisionRules.OUTLINE_RGB). */
    public static final int PREFIX_RGB = 0x22D3EE;

    private DinosaurizedNames() {}

    public static Component name(ItemStack stack, Component original) {
        return DinosaurTools.isDinosaurized(stack) ? prefixed(original) : original;
    }

    public static Component prefixed(Component original) {
        return Component.translatable(NAME_KEY, Component.translatable(PREFIX_KEY).withColor(PREFIX_RGB), original);
    }

    /** The name without the prefix, for the anvil's rename field and its "did the name change" test. */
    public static Component plain(Component name) {
        if (name.getContents() instanceof TranslatableContents contents && NAME_KEY.equals(contents.getKey())
                && contents.getArgs().length == 2 && contents.getArgs()[1] instanceof Component original
                && name.getSiblings().isEmpty()) {
            return original;
        }
        return name;
    }
}
