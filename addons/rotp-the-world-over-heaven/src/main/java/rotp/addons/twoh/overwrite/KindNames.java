package rotp.addons.twoh.overwrite;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;
import rotp.core.api.world.DimensionNames;

/** What a kind is called: as its mod calls it, and by its id in words where the reader's language has no name for it. Both sides. */
public final class KindNames {
    private KindNames() {}

    public static Component of(EntityType<?> type) {
        return readable(type.getDescription(), EntityType.getKey(type));
    }

    public static Component of(Block block) {
        return readable(block.getName(), BuiltInRegistries.BLOCK.getKey(block));
    }

    public static Component of(ItemStack stack) {
        return readable(stack.getHoverName(), BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    private static Component readable(Component own, ResourceLocation id) {
        String path = id.getPath().substring(id.getPath().lastIndexOf('/') + 1);
        if (own.getString().isBlank()) return Component.literal(DimensionNames.words(path));
        return own.getContents() instanceof TranslatableContents text && text.getFallback() == null && !Language.getInstance().has(text.getKey())
                ? Component.translatableWithFallback(text.getKey(), DimensionNames.words(path), text.getArgs()).withStyle(own.getStyle())
                : own;
    }
}
