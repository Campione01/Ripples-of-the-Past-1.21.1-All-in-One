package rotp.addons.sbrextras.mount;

import java.util.List;

import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Physical inventory. Vanilla horse containers and the client render mirror have separate lifetimes. */
final class MountInventory extends ItemStackHandler {
    private final Mob mount;
    private final List<ItemStack> previous = NonNullList.withSize(MountSlot.ORDER.size(), ItemStack.EMPTY);

    MountInventory(Mob mount) {
        super(MountSlot.ORDER.size());
        this.mount = mount;
    }

    @Override
    public boolean isItemValid(int index, ItemStack stack) {
        return MountWardrobe.accepts(mount, MountSlot.byIndex(index), stack);
    }

    @Override
    public int getSlotLimit(int index) {
        return 1;
    }

    @Override
    protected void onLoad() {
        for (MountSlot slot : MountSlot.ORDER) {
            previous.set(slot.index(), getStackInSlot(slot.index()).copy());
        }
    }

    @Override
    protected void onContentsChanged(int index) {
        ItemStack before = previous.get(index);
        ItemStack after = getStackInSlot(index);
        if (!ItemStack.matches(before, after)) {
            previous.set(index, after.copy());
            NeoForge.EVENT_BUS.post(new MountEvents.SlotChanged(mount, MountSlot.byIndex(index), before, after));
            MountSync.refresh(mount);
        }
    }

    static void settle(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mount) || mount.level().isClientSide()
                || !mount.hasData(MountFeature.WARDROBE)) {
            return;
        }
        MountInventory inventory = mount.getData(MountFeature.WARDROBE);
        if (inventory.stacks.stream().allMatch(ItemStack::isEmpty)) {
            return;
        }

        // Drain all four before notifying listeners. Open menus see the same emptied handler.
        List<ItemStack> contents = List.copyOf(inventory.stacks);
        inventory.stacks.clear();
        inventory.previous.clear();
        boolean mobLoot = mount.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT);
        if (mobLoot) {
            for (ItemStack stack : contents) {
                if (!stack.isEmpty()) {
                    ItemEntity drop = new ItemEntity(mount.level(), mount.getX(), mount.getY(), mount.getZ(), stack);
                    drop.setDefaultPickUpDelay();
                    event.getDrops().add(drop);
                }
            }
        }
        NeoForge.EVENT_BUS.post(new MountEvents.DeathSettled(mount, mobLoot, contents));
        MountSync.refresh(mount);
    }

    // A converted mount (a pig struck by lightning) is discarded without dying. Its tack falls where it stood.
    static void converted(LivingConversionEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mount) || mount.level().isClientSide()
                || !mount.hasData(MountFeature.WARDROBE)) {
            return;
        }
        MountInventory inventory = mount.getData(MountFeature.WARDROBE);
        List<ItemStack> contents = List.copyOf(inventory.stacks);
        inventory.stacks.clear();
        inventory.previous.clear();
        for (ItemStack stack : contents) {
            if (!stack.isEmpty()) {
                mount.spawnAtLocation(stack);
            }
        }
        MountSync.refresh(mount);
    }
}
