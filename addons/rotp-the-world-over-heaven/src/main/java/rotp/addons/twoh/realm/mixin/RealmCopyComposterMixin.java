package rotp.addons.twoh.realm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.realm.RealmCopyProtection;

@Mixin(ComposterBlock.class)
abstract class RealmCopyComposterMixin {
    // Villager work calls these directly, bypassing player interaction, capability and hopper hooks.
    @Inject(method = "insertItem", at = @At("HEAD"), cancellable = true)
    private static void twoh$denyCopiedCompostInput(Entity entity, BlockState state, ServerLevel level, ItemStack stack,
            BlockPos pos, CallbackInfoReturnable<BlockState> callback) {
        if (RealmCopyProtection.protects(level, pos)) {
            callback.setReturnValue(state);
        }
    }

    @Inject(method = "extractProduce", at = @At("HEAD"), cancellable = true)
    private static void twoh$denyCopiedCompostOutput(Entity entity, BlockState state, Level level, BlockPos pos,
            CallbackInfoReturnable<BlockState> callback) {
        if (RealmCopyProtection.protects(level, pos)) {
            callback.setReturnValue(state);
        }
    }
}
