package rotp.addons.tubularbells.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.tubularbells.ScentStorage;

@Mixin({BaseContainerBlockEntity.class, AbstractFurnaceBlockEntity.class, HopperBlockEntity.class,
        ChiseledBookShelfBlockEntity.class})
abstract class ScentStorageMixin {
    @Inject(method = "setItem", at = @At("RETURN"))
    private void tubularBells$stored(int slot, ItemStack stack, CallbackInfo ci) {
        ScentStorage.stored((BlockEntity) (Object) this, stack);
    }
}
