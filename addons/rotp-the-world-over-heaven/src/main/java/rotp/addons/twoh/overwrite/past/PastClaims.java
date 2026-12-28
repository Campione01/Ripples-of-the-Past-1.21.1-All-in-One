package rotp.addons.twoh.overwrite.past;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ObjIntConsumer;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Finds things on the ground and in bags before any of them is moved. What it has found for one purpose it does not find for
 * another. Server thread, for one rewrite or one way back.
 */
final class PastClaims {
    /**
     * Something that has been found and is not moved yet.
     *
     * @param holder in whose bag it is; null for what lies on the ground
     * @param stack what it is now, not to be changed
     * @param take takes it away from there
     */
    record Found(@Nullable Player holder, ItemStack stack, Runnable take) {}

    private record Place(Player player, int slot) {}

    private final Map<ItemEntity, Integer> heaps = new HashMap<>();
    private final Map<Place, Integer> places = new HashMap<>();

    /**
     * Among these things on the ground. A heap can have more of it than is asked for.
     *
     * @param whole see {@link PastPockets#isSame}
     * @param use gets each heap and how many of it are meant
     * @return how many of so many are missing
     */
    int lying(Iterable<ItemEntity> among, ItemStack wanted, int count, boolean whole, ObjIntConsumer<ItemEntity> use) {
        int missing = count;
        for (ItemEntity heap : among) {
            if (!PastPockets.isSame(wanted, heap.getItem(), whole)) continue;
            int some = claim(heaps, heap, heap.getItem().getCount(), missing);
            if (some == 0) continue;
            missing -= some;
            use.accept(heap, some);
        }
        return missing;
    }

    /**
     * Among what a player has with them, though it may be worn by now.
     *
     * @return how many of so many are missing
     */
    int held(Player player, ItemStack wanted, int count, Consumer<Found> use) {
        int missing = count;
        for (int slot : PastPockets.holding(player, wanted, true)) {
            ItemStack held = PastPockets.at(player, slot).get();
            int some = claim(places, new Place(player, slot), held.getCount(), missing);
            if (some == 0) continue;
            missing -= some;
            use.accept(new Found(player, held.copyWithCount(some), () -> PastPockets.take(player, slot, some)));
        }
        return missing;
    }

    private static <T> int claim(Map<T, Integer> claimed, T place, int there, int most) {
        int some = Math.min(there - claimed.getOrDefault(place, 0), most);
        if (some > 0) claimed.merge(place, some, Integer::sum);
        return some;
    }
}
