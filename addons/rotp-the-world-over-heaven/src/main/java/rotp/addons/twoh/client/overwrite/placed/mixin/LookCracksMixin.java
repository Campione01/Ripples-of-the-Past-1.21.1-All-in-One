package rotp.addons.twoh.client.overwrite.placed.mixin;

import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

@Mixin(BlockRenderDispatcher.class)
abstract class LookCracksMixin {
    @ModifyVariable(method = "renderBreakingTexture(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/neoforged/neoforge/client/model/data/ModelData;)V",
            at = @At("HEAD"), argsOnly = true)
    private BlockState twoh$crackLook(BlockState real, @Local(argsOnly = true) BlockPos pos, @Local(argsOnly = true) BlockAndTintGetter level) {
        return PlacedLooks.shown(level, pos, real);
    }
}
