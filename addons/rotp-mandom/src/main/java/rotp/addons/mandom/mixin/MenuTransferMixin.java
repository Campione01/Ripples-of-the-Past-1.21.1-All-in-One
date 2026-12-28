package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.mandom.MandomTransfers;

@Mixin(AbstractContainerMenu.class)
abstract class MenuTransferMixin {
    @WrapMethod(method = "clicked")
    private void rotpMandom$observeClick(int slot, int button, ClickType type, Player player,
            Operation<Void> original) {
        var changes = MandomTransfers.beforeClick(
                (AbstractContainerMenu) (Object) this, slot, button, type, player);
        original.call(slot, button, type, player);
        MandomTransfers.afterClick(changes, player);
    }
}
