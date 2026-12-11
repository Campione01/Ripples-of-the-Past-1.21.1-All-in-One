package rotp.addons.twoh.realm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.realm.RealmCopyProtection;

@Mixin(Block.class)
abstract class RealmCopyBlockDropsMixin {
    // Ordinary captured loot is handled by BlockDropsEvent.
    @Inject(method = "popResource(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"), cancellable = true)
    private static void twoh$denyCopiedBlockResource(Level level, BlockPos pos, ItemStack stack, CallbackInfo callback) {
        if (Block.capturedDrops == null && RealmCopyProtection.protects(level, pos)) {
            callback.cancel();
        }
    }

    @Inject(method = "popResourceFromFace", at = @At("HEAD"), cancellable = true)
    private static void twoh$denyCopiedBlockFaceResource(Level level, BlockPos pos, Direction direction, ItemStack stack,
            CallbackInfo callback) {
        if (Block.capturedDrops == null && RealmCopyProtection.protects(level, pos)) {
            callback.cancel();
        }
    }
}
