package rotp.addons.sbrextras.mount;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class PigMenu extends AbstractContainerMenu implements MountMenu.Host {
    private final Pig pig;
    private final MountMenu wardrobe;

    public PigMenu(int id, Inventory inventory, Pig pig) {
        super(MountFeature.PIG_MENU.get(), id);
        this.pig = pig;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, 9 + row * 9 + column, 8 + column * 18, 84 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, 142));
        }
        wardrobe = new MountMenu(this, inventory, pig, this::addSlot);
    }

    static PigMenu fromNetwork(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        return new PigMenu(id, inventory, (Pig) inventory.player.level().getEntity(data.readVarInt()));
    }

    /** Whether a click of this player opens the menu of this pig. Asked for a Stand's arms' mode too, on either side. */
    static boolean opens(Player player, Entity target) {
        return target instanceof Pig pig && !pig.isBaby() && player.isShiftKeyDown() && player.getMainHandItem().isEmpty();
    }

    static void interact(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (event.getHand() == InteractionHand.MAIN_HAND && opens(player, event.getTarget())
                && event.getTarget() instanceof Pig pig) {
            if (!player.level().isClientSide()) {
                player.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new PigMenu(id, inventory, pig),
                        pig.getDisplayName()), buf -> buf.writeVarInt(pig.getId()));
            }
            event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide()));
            event.setCanceled(true);
        }
    }

    public Pig pig() {
        return pig;
    }

    @Override
    public MountMenu extras$wardrobe() {
        return wardrobe;
    }

    @Override
    public boolean stillValid(Player player) {
        return pig.isAlive() && player.canInteractWithEntity(pig, 4.0);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return wardrobe.quickMove(index, this::moveItemStackTo);
    }
}
