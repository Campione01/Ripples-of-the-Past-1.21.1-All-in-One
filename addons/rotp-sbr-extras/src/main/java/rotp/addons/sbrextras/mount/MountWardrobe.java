package rotp.addons.sbrextras.mount;

import java.util.EnumMap;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.item.ItemStack;

public final class MountWardrobe {
    private record Binding(BiPredicate<Mob, ItemStack> accepts, BiFunction<Mob, ItemStack, ItemStack> display) {}

    private static final EnumMap<MountSlot, Binding> SLOTS = new EnumMap<>(MountSlot.class);

    private MountWardrobe() {}

    /** Bind once at mod construction. The display function receives a copy and returns only visible components. */
    public static void register(MountSlot slot, BiPredicate<Mob, ItemStack> accepts,
            BiFunction<Mob, ItemStack, ItemStack> display) {
        SLOTS.put(slot, new Binding(accepts, display));
    }

    public static boolean supports(Mob mount) {
        return mount instanceof Horse || mount instanceof Mule || mount instanceof Camel || mount instanceof Pig;
    }

    /** Compatibility applies equally to newly made items and items owned before a switch changed. */
    public static boolean accepts(Mob mount, MountSlot slot, ItemStack stack) {
        Binding binding = SLOTS.get(slot);
        return binding != null && !stack.isEmpty() && supports(mount) && binding.accepts.test(mount, stack);
    }

    public static Optional<MountSlot> slotFor(Mob mount, ItemStack stack) {
        return MountSlot.ORDER.stream().filter(slot -> accepts(mount, slot, stack)).findFirst();
    }

    /** Detached copy. The server holds physical items and the client sees only their display versions. */
    public static ItemStack equipped(Mob mount, MountSlot slot) {
        if (mount.level().isClientSide()) {
            return mount.getData(MountFeature.VIEW).items().get(slot.index()).copy();
        }
        return mount.hasData(MountFeature.WARDROBE)
                ? mount.getData(MountFeature.WARDROBE).getStackInSlot(slot.index()).copy() : ItemStack.EMPTY;
    }

    /** Commit a change to the physical slot only while it still holds the selected item. */
    public static boolean replace(Mob mount, MountSlot slot, ItemStack expected, ItemStack replacement) {
        if (mount.level().isClientSide() || !mount.hasData(MountFeature.WARDROBE)
                || replacement.getCount() != 1 || !accepts(mount, slot, replacement)) {
            return false;
        }
        MountInventory inventory = mount.getData(MountFeature.WARDROBE);
        if (!ItemStack.matches(inventory.getStackInSlot(slot.index()), expected)) {
            return false;
        }
        inventory.setStackInSlot(slot.index(), replacement.copy());
        return true;
    }

    static ItemStack display(Mob mount, MountSlot slot, ItemStack copy) {
        Binding binding = SLOTS.get(slot);
        return binding == null || copy.isEmpty() ? ItemStack.EMPTY : binding.display.apply(mount, copy);
    }
}
