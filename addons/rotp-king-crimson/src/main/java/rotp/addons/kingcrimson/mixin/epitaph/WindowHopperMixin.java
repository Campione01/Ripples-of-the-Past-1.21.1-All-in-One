package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal;

/**
 * A hopper takes no item a participant of a window dropped: in a container it could not be found again. What the hopper of
 * a participant takes is written down first.
 */
@Mixin(HopperBlockEntity.class)
public abstract class WindowHopperMixin {
    @WrapMethod(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z")
    private static boolean kingCrimson$windowAddItem(Container container, ItemEntity item, Operation<Boolean> original) {
        return WindowJournal.active ? WindowJournal.swallow(item, () -> original.call(container, item)) : original.call(container, item);
    }
}
