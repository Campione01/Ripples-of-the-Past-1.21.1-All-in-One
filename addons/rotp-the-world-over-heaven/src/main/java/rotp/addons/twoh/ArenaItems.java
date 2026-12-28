package rotp.addons.twoh;

import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.overwrite.ArenaHold;
import rotp.addons.twoh.overwrite.slots.Cells;
import rotp.addons.twoh.overwrite.undo.TimedItems;
import rotp.addons.twoh.realm.RealmOverwriteLifecycle;

/**
 * Ends what overwrites that end with an arena of the Dark Dimension have left on stacks and in cells: when it closes, and for each
 * body and drop when that leaves it. A stack that got out in a box ends where it is next seen, as those made for a time do.
 */
final class ArenaItems implements RealmOverwriteLifecycle.Stacks {
    /** For a stack that this drop or player has now: whether an arena that it is not in any more has left something on it. */
    static boolean endOutside(Entity holder, ItemStack stack) {
        return end(holder, stack, arena -> !TwohRealm.isInSession(holder, arena));
    }

    private static boolean end(Entity holder, ItemStack stack, Predicate<UUID> over) {
        return ArenaHold.isGone(stack, over) && TimedItems.takeAway(stack)
                || OwnItems.takeOffWhenOver(stack, over, holder.registryAccess());
    }

    @Override
    public void closing(MinecraftServer server, UUID arena) {
        OwnWrites.endCells(server, arena, null);
    }

    @Override
    public void left(Entity holder, UUID arena) {
        Predicate<UUID> over = arena::equals;
        // The undo of a cell knows a thing again by all that is on it.
        look(holder, stack -> OwnItems.takeOffWhenOver(stack, over, holder.registryAccess()));
        OwnWrites.endCells(holder.getServer(), arena, holder.getUUID());
        look(holder, stack -> end(holder, stack, over));
    }

    private static void look(Entity holder, Predicate<ItemStack> changes) {
        switch (holder) {
            case ItemEntity drop -> TimedItems.look(drop, changes);
            case ServerPlayer player -> {
                TimedItems.look(player, changes);
                TimedItems.look(player.getEnderChestInventory(), changes);
            }
            default -> {
                for (var cell : Cells.of(holder).cells()) {
                    var stack = cell.stack().copy();
                    if (changes.test(stack)) cell.write(stack.isEmpty() ? ItemStack.EMPTY : stack);
                }
                if (holder instanceof InventoryCarrier carrier) TimedItems.look(carrier.getInventory(), changes);
            }
        }
    }
}
