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

/** The copper golem of VanillaBackport. */
@Pseudo
@Mixin(targets = "com.blackgear.vanillabackport.common.level.entities.mob.animal.golem.copper_golem.TransportItemsBetweenContainers",
        remap = false)
abstract class CopperGolemSealMixin {
    // It asks this every tick before it walks on, opens the chest or touches what is in it.
    @WrapOperation(method = "targetHasNotChanged", remap = false, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;"
            + "getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity twoh$leaveSealedChest(Level level, BlockPos pos, Operation<BlockEntity> original) {
        return BlockOverwrites.storeSealed(level, pos) ? null : original.call(level, pos);
    }
}
