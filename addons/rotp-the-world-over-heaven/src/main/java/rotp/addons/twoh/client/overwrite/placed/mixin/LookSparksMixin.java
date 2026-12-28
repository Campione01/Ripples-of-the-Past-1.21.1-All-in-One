package rotp.addons.twoh.client.overwrite.placed.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

/** The flame of a torch and the smoke of a furnace belong to the picture. */
@Mixin(ClientLevel.class)
abstract class LookSparksMixin {
    @WrapOperation(method = "doAnimateTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;animateTick("
            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/util/RandomSource;)V"))
    private void twoh$animateLook(Block block, BlockState real, Level level, BlockPos pos, RandomSource random, Operation<Void> original) {
        BlockState shown = PlacedLooks.shown((ClientLevel) (Object) this, pos, real);
        if (shown == real) original.call(block, real, level, pos, random);
        else PlacedLooks.animate(shown, () -> original.call(shown.getBlock(), shown, level, pos, random));
    }
}
