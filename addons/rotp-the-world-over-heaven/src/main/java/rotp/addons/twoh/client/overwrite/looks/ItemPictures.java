package rotp.addons.twoh.client.overwrite.looks;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.client.overwrite.looks.mixin.LookUse;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemLook;

/** Which stack is drawn for one that only looks like another item. Its name, its number and its wear are still its own. */
public final class ItemPictures {
    private static final Map<Item, ItemStack> PICTURES = new ConcurrentHashMap<>();

    private ItemPictures() {}

    /** The same stack for one that is seen as what it is. What comes back is shared: it is drawn, never changed. */
    public static ItemStack of(ItemStack stack) {
        if (!stack.has(ItemGrantComponents.LOOK.get())) return stack;
        ClientLevel level = Minecraft.getInstance().level;
        return ItemLook.shown(stack, level == null ? 0 : level.getGameTime()).map(ItemPictures::of).orElse(stack);
    }

    /**
     * Asks something about the picture of this stack as if it were the picture its holder uses: how far a bow is drawn, whether a
     * shield is held up, the game asks him who does it.
     *
     * @param holder null for a stack that nobody holds
     */
    public static <T> T whileUsed(ItemStack stack, ItemStack picture, @Nullable LivingEntity holder, Supplier<T> ask) {
        if (holder == null || holder.getUseItem() != stack) return ask.get();
        LookUse use = (LookUse) holder;
        int left = holder.getUseItemRemainingTicks();
        use.twoh$use(picture);
        use.twoh$useFor(picture.getUseDuration(holder) - (stack.getUseDuration(holder) - left));
        try {
            return ask.get();
        }
        finally {
            use.twoh$use(stack);
            use.twoh$useFor(left);
        }
    }

    /** This item as it comes, without a glint, a colour or a trim that somebody gave it. Shared as well. */
    static ItemStack of(Item item) {
        return PICTURES.computeIfAbsent(item, Item::getDefaultInstance);
    }
}
