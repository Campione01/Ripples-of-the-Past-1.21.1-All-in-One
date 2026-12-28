package rotp.addons.twoh.client.overwrite.placed.mixin;

import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

/** The picture of a block at its place: what flies off it, and what is before the eyes of someone who is stuck in it. */
@Mixin(BlockModelShaper.class)
abstract class LookTextureMixin {
    @ModifyVariable(method = "getTexture(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/core/BlockPos;)Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;", at = @At("HEAD"), argsOnly = true)
    private BlockState twoh$showLook(BlockState real, @Local(argsOnly = true) Level level, @Local(argsOnly = true) BlockPos pos) {
        return PlacedLooks.shown(level, pos, real);
    }
}
