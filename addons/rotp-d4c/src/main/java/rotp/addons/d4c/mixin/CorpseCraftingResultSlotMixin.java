package rotp.addons.d4c.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.d4c.D4CCorpseAssembly;

@Mixin(ResultSlot.class)
public abstract class CorpseCraftingResultSlotMixin implements D4CCorpseAssembly.ResultGrid {
    @Shadow @Final private CraftingContainer craftSlots;
    @Shadow @Final private Player player;

    @Override
    public CraftingContainer d4c$ingredients() {
        return craftSlots;
    }

    // Slot.tryRemove has already accepted the take. Commit before vanilla moves the output.
    @Inject(method = "remove", at = @At("HEAD"), cancellable = true)
    private void d4c$takeCorpseResult(int amount, CallbackInfoReturnable<ItemStack> callback) {
        if (amount < 1 || !(player instanceof ServerPlayer serverPlayer)) return;
        var slot = (ResultSlot) (Object) this;
        ItemStack result = slot.getItem();
        if (D4CCorpseAssembly.isAssembly(result) && !D4CCorpseAssembly.take(this, result, serverPlayer)) {
            slot.set(ItemStack.EMPTY);
            callback.setReturnValue(ItemStack.EMPTY);
        }
    }
}
