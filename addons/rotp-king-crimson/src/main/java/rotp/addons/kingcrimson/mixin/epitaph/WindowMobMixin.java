package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal;

/**
 * What a creature takes up from the ground while a window is open is written down first, and what a participant dropped it
 * leaves. Around the call, for many kinds of creatures take up an item in a way of their own.
 */
@Mixin(Mob.class)
public abstract class WindowMobMixin {
    @WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;pickUpItem(Lnet/minecraft/world/entity/item/ItemEntity;)V"))
    private void kingCrimson$windowPickUp(Mob taker, ItemEntity item, Operation<Void> original) {
        if (WindowJournal.active) {
            WindowJournal.takeUp(taker, item, () -> original.call(taker, item));
        } else {
            original.call(taker, item);
        }
    }
}
