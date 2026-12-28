package rotp.addons.sbrextras.mount;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** Dresses a detached client-side mount for a screen preview, the same way a server snapshot dresses a tracked one. */
public final class MountPreview {
    private MountPreview() {}

    public static void dress(Mob mount, Map<MountSlot, ItemStack> pieces, Optional<ResourceLocation> coat) {
        List<ItemStack> items = new ArrayList<>(Collections.nCopies(MountSlot.ORDER.size(), ItemStack.EMPTY));
        pieces.forEach((slot, stack) -> items.set(slot.index(), stack.copy()));
        mount.setData(MountFeature.VIEW, new MountSync.View(List.copyOf(items), coat));
    }
}
