package rotp.addons.twoh.client.overwrite.placed.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

/** The colour of what flies off a block. {@link LookTextureMixin} sees to the rest of its picture. */
@Mixin(TerrainParticle.class)
abstract class LookPiecesMixin {
    @ModifyVariable(method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/core/BlockPos;)V", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/Minecraft;getInstance()Lnet/minecraft/client/Minecraft;"), argsOnly = true)
    private BlockState twoh$breakOffLook(BlockState real, @Local(argsOnly = true) ClientLevel level, @Local(argsOnly = true) BlockPos pos) {
        return PlacedLooks.shown(level, pos, real);
    }

    /** The dust under running feet is made where they are, and its block is under that. */
    @ModifyExpressionValue(method = "createTerrainParticle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/particles/BlockParticleOption;getState()Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState twoh$raiseDustOfLook(BlockState real, BlockParticleOption dust, ClientLevel level) {
        return dust.getPos() == null ? real : PlacedLooks.shown(level, dust.getPos(), real);
    }
}
