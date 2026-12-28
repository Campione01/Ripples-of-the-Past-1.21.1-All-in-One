package rotp.addons.sugarmountain;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

/** Hiding or destroying a gift condemns its original trial, even while the owner is offline. */
public final class SpringViolations {
    private SpringViolations() {}

    // Workstation inputs are returned on close. A crafter, unlike a crafting table, stores its inputs.
    static boolean storage(AbstractContainerMenu menu) {
        return !(menu instanceof InventoryMenu || menu instanceof MerchantMenu || menu instanceof CraftingMenu
                || menu instanceof ItemCombinerMenu || menu instanceof EnchantmentMenu || menu instanceof BeaconMenu
                || menu instanceof GrindstoneMenu || menu instanceof CartographyTableMenu
                || menu instanceof StonecutterMenu || menu instanceof LoomMenu);
    }

    private static void stored(MinecraftServer server, Slot slot, ItemStack stack) {
        if (!(slot.container instanceof Inventory) && !(slot.container instanceof ResultContainer)
                && SunsetLedger.stamped(stack)) {
            SunsetLedger.violate(server, stack);
        }
    }

    // A hopper can empty a container before the player closes it.
    private record Watch(MinecraftServer server) implements ContainerListener {
        @Override
        public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {
            stored(server, menu.getSlot(index), stack);
        }

        @Override public void dataChanged(AbstractContainerMenu menu, int index, int value) {}
    }

    @SubscribeEvent
    public static void open(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && storage(event.getContainer())) {
            event.getContainer().addSlotListener(new Watch(player.server));
        }
    }

    @SubscribeEvent
    public static void close(PlayerContainerEvent.Close event) {
        AbstractContainerMenu menu = event.getContainer();
        if (event.getEntity() instanceof ServerPlayer player && storage(menu)) {
            menu.removeSlotListener(new Watch(player.server));
            for (Slot slot : menu.slots) stored(player.server, slot, slot.getItem());
        }
    }

    public static void placed(Level level, ItemStack stack) {
        if (level instanceof ServerLevel serverLevel && SunsetLedger.stamped(stack)) {
            SunsetLedger.violate(serverLevel.getServer(), stack);
        }
    }

    @SubscribeEvent
    public static void destroyed(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof ItemEntity drop) || drop.getItem().isEmpty()) return;
        // Pickup and merging empty the stack before discard. Chunk and dimension changes keep it alive.
        var reason = drop.getRemovalReason();
        if (reason != null && reason.shouldDestroy()) placed(event.getLevel(), drop.getItem());
    }
}
