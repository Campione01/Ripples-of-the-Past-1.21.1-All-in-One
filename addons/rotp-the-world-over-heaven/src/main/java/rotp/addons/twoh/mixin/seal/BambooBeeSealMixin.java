package rotp.addons.twoh.mixin.seal;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

/** The bamboo bee of Immersive Machinery. */
@Pseudo
@Mixin(targets = "immersive_machinery.entity.BambooBee", remap = false)
abstract class BambooBeeSealMixin {
    @WrapOperation(method = {"getTask", "findTask", "tick"}, remap = false, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;"
            + "getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity twoh$findNoSealedStore(Level level, BlockPos pos, Operation<BlockEntity> original) {
        return BlockOverwrites.storeSealed(level, pos) ? null : original.call(level, pos);
    }
}
