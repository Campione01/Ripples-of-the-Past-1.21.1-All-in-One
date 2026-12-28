package rotp.addons.twoh.overwrite;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import rotp.addons.twoh.overwrite.ItemWrites.Origin;

/**
 * What a stack is only seen as. It stays the item it is, with its name, its number, its wear and what it can do, and takes the
 * look along wherever it goes. Both sides.
 *
 * @param item the item whose picture it has
 * @param end  the game time in ticks at which the look is over; 0 = when it is undone
 */
public record ItemLook(ResourceLocation item, long end, Origin origin) {
    static final Codec<ItemLook> CODEC = RecordCodecBuilder.create(look -> look.group(
            ResourceLocation.CODEC.fieldOf("item").forGetter(ItemLook::item),
            Codec.LONG.optionalFieldOf("end", 0L).forGetter(ItemLook::end),
            Origin.CODEC.fieldOf("origin").forGetter(ItemLook::origin)).apply(look, ItemLook::new));

    /** The item this stack is seen as at this game time; empty for a stack that is seen as what it is. */
    public static Optional<Item> shown(ItemStack stack, long gameTime) {
        ItemLook look = stack.get(ItemGrantComponents.LOOK.get());
        return look == null || look.isOver(gameTime) ? Optional.empty()
                : BuiltInRegistries.ITEM.getOptional(look.item).filter(item -> item != Items.AIR);
    }

    private boolean isOver(long gameTime) {
        return end != 0 && gameTime >= end;
    }

    /** Gives the stack its own picture back once the time of its look is over. Server side. */
    public static boolean takeOffWhenOver(ItemStack stack, long gameTime) {
        ItemLook look = stack.get(ItemGrantComponents.LOOK.get());
        if (look == null || !look.isOver(gameTime)) return false;
        stack.remove(ItemGrantComponents.LOOK.get());
        return true;
    }
}
