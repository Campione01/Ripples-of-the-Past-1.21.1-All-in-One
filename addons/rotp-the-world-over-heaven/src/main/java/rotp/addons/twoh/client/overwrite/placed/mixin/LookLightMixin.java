package rotp.addons.twoh.client.overwrite.placed.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

@Mixin(LevelRenderer.class)
abstract class LookLightMixin {
    @ModifyReturnValue(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/core/BlockPos;)I", at = @At("RETURN"))
    private static int twoh$lightLook(int light, BlockAndTintGetter level, BlockState state, BlockPos pos) {
        return PlacedLooks.light(level, pos, light);
    }
}
