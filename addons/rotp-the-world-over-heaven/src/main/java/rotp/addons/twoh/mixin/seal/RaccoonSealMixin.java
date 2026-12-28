package rotp.addons.twoh.mixin.seal;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

/** The raccoon of Alex's Mobs, and every other animal of that mod with the same goal. */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.ai.AnimalAILootChests", remap = false)
abstract class RaccoonSealMixin {
    // Asked when it looks for a chest and again for as long as it is on the way.
    @WrapOperation(method = "isChestRaidable", remap = false, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelReader;"
            + "getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity twoh$smellNoSealedChest(LevelReader world, BlockPos pos, Operation<BlockEntity> original) {
        return world instanceof Level level && BlockOverwrites.storeSealed(level, pos) ? null : original.call(world, pos);
    }
}
