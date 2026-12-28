package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.StackContents;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.BornWith;
import rotp.addons.twoh.overwrite.conversion.mixin.VesselEquipmentInvoker;
import rotp.addons.twoh.overwrite.slots.Cells;

/** What others put into a thing or gave to a body is theirs: it stays behind when the form ends, the thing itself leaves nothing. */
public final class VesselContents {
    private VesselContents() {}

    /** The block gives it back by its own removal, as when the game breaks it. */
    static void leave(ServerLevel level, BlockPos pos, BlockState next) {
        BlockEntity holder = level.getBlockEntity(pos);
        if (holder != null) leave(level, pos, level.getBlockState(pos), next, holder);
    }

    /**
     * The same for a block that may not stand there; its code has to find this holder at that place all the same. Server side.
     *
     * @param thing the block it is in
     * @param next  what comes in the place of that block
     */
    public static void leave(ServerLevel level, BlockPos pos, BlockState thing, BlockState next, BlockEntity holder) {
        if (holder instanceof BeehiveBlockEntity hive) {
            hive.emptyAllLivingFromHive(null, thing, BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY);
        }
        thing.onRemove(level, pos, next, false);
        // A shulker box would take it along in its own item.
        if (holder instanceof Container inventory) Containers.dropContents(level, pos, inventory);
    }

    /** @return whether there was anything in it */
    static boolean leave(ServerLevel level, Vec3 at, ItemStack thing) {
        if (thing.isEmpty()) return false;
        boolean filled = !StackContents.of(thing).isEmpty();
        // The mod of a box may not do that by itself, and one that does then finds nothing left to drop.
        for (ItemStack held : StackContents.takeOut(thing)) level.addFreshEntity(new ItemEntity(level, at.x, at.y, at.z, held));
        thing.onDestroyed(new ItemEntity(level, at.x, at.y, at.z, thing));
        return filled;
    }

    static void empty(ItemStack thing) {
        if (thing.has(DataComponents.CONTAINER)) thing.set(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        if (thing.has(DataComponents.BUNDLE_CONTENTS)) thing.set(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
    }

    /**
     * The same for a thing or a body that is about to be taken out of the world. Server side.
     *
     * @return whether it had anything
     */
    public static boolean leave(Entity thing) {
        // The realm keeps back whatever something bound to it drops.
        TwohSoulEnergy.clearRealmBound(thing);
        thing.captureDrops(new ArrayList<>());
        if (thing instanceof Leashable leashed) leashed.dropLeash(true, true);
        if (thing instanceof LivingEntity body) {
            BornWith born = BornWith.of(body);
            ((VesselEquipmentInvoker) body).twoh$dropEquipment();
            thing.captureDrops().removeIf(drop -> {
                int given = born.given(drop.getItem(), body.registryAccess());
                drop.setItem(drop.getItem().copyWithCount(given));
                return given == 0;
            });
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack held = body.getItemBySlot(slot);
                int given = born.given(held, body.registryAccess());
                if (given == 0) continue;
                body.spawnAtLocation(held.copyWithCount(given));
                body.setItemSlot(slot, held.copyWithCount(held.getCount() - given));
            }
            if (body instanceof InventoryCarrier carrier) empty(body, carrier.getInventory(), born);
        }
        else if (thing instanceof ItemFrame frame) {
            ItemStack shown = frame.getItem().copy();
            frame.setItem(ItemStack.EMPTY);
            lay(frame, shown);
        }
        else if (thing instanceof Container inventory) {
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) lay(thing, inventory.removeItemNoUpdate(slot));
        }
        else {
            var items = Cells.handler(thing);
            for (int slot = 0; items != null && slot < items.getSlots(); slot++) {
                ItemStack held = items.getStackInSlot(slot).copy();
                items.setStackInSlot(slot, ItemStack.EMPTY);
                lay(thing, held);
            }
        }
        var drops = thing.captureDrops(null);
        for (ItemEntity drop : drops) {
            // What nobody threw, a place that goes back counts as the drop of something that is there again, and takes it along.
            drop.setThrower(thing);
            thing.level().addFreshEntity(drop);
        }
        return !drops.isEmpty();
    }

    private static void empty(LivingEntity holder, Container inventory, BornWith born) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            lay(holder, inventory.removeItem(slot, born.given(inventory.getItem(slot), holder.registryAccess())));
        }
    }

    /** Some mods lay down even an empty stack. */
    private static void lay(Entity holder, ItemStack stack) {
        if (!stack.isEmpty()) holder.spawnAtLocation(stack);
    }
}
