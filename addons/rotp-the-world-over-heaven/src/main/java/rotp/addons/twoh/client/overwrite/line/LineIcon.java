package rotp.addons.twoh.client.overwrite.line;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** The 16 pixel picture of something, named by what it shows; drawing it is the view's. */
public sealed interface LineIcon {
    LineIcon NONE = new None();

    record None() implements LineIcon {}

    /** An item, or a block by its item. */
    record Stack(ItemStack stack) implements LineIcon {}

    /** A kind of being. */
    record Being(ResourceLocation type) implements LineIcon {}

    record Face(int entityId) implements LineIcon {}

    /** An effect of the registry. */
    record Effect(ResourceLocation effect) implements LineIcon {}

    /** A sprite of the game's GUI atlas, as the operations' own icons are. */
    record Sprite(ResourceLocation sprite) implements LineIcon {}

    /** A whole 16 x 16 texture file. */
    record Picture(ResourceLocation texture) implements LineIcon {}
}
