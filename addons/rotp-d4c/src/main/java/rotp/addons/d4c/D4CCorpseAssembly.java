package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;

/** Server-side checks shared by the two vanilla crafting menus and the Crafter. */
public final class D4CCorpseAssembly {
    private D4CCorpseAssembly() {}

    public interface ResultGrid {
        CraftingContainer d4c$ingredients();
    }

    public static boolean isAssembly(ItemStack result) {
        return D4CCorpseRegistry.isWrapper(result.getItem());
    }

    static List<ItemStack> ingredients(RecipeInput input) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < input.size(); slot++) {
            ItemStack stack = input.getItem(slot);
            if (!stack.isEmpty()) stacks.add(stack);
        }
        return stacks;
    }

    public static boolean canPreview(RecipeInput input, Item output, ServerLevel level) {
        return D4CCorpseRegistry.get(level.getServer()).craftChildren(output, ingredients(input),
                D4CCorpseRegistry.enforced(level.getServer())) != null;
    }

    public static boolean take(ResultGrid grid, ItemStack result, ServerPlayer player) {
        return D4CCorpseRegistry.get(player.server).assemble(ingredients(grid.d4c$ingredients().asCraftInput()),
                result, player, player.serverLevel(), player.blockPosition()) != null;
    }

    public static ItemStack quickMove(ResultGrid grid, ItemStack result, ServerPlayer player, Supplier<ItemStack> move) {
        // The wrappers are unstackable. Both vanilla menus move their result into the 36 inventory slots.
        if (player.getInventory().getFreeSlot() < 0) return ItemStack.EMPTY;
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
        var transaction = registry.assemble(ingredients(grid.d4c$ingredients().asCraftInput()), result,
                player, player.serverLevel(), player.blockPosition());
        if (transaction == null) return ItemStack.EMPTY;
        ItemStack moved = move.get();
        if (moved.isEmpty() && !result.isEmpty()) registry.rollbackAssembly(transaction);
        return moved;
    }
}
