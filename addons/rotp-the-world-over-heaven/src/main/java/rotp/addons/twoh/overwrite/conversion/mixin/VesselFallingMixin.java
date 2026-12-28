package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;
import rotp.addons.twoh.realm.RealmSetBlocks;

@Mixin(FallingBlockEntity.class)
abstract class VesselFallingMixin {
    @WrapMethod(method = "fall")
    private static FallingBlockEntity twoh$takeAlong(Level level, BlockPos pos, BlockState state, Operation<FallingBlockEntity> original) {
        FallingBlockEntity body = VesselBlockTrail.whileFalling(level, pos, () -> original.call(level, pos, state));
        if (level instanceof ServerLevel serverLevel) RealmSetBlocks.falls(serverLevel, pos, body);
        return body;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean twoh$land(Level level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        FallingBlockEntity body = (FallingBlockEntity) (Object) this;
        boolean landed = VesselBlockTrail.whileLanding(level, pos, body, () -> original.call(level, pos, state, flags));
        if (landed && level instanceof ServerLevel serverLevel) RealmSetBlocks.landed(serverLevel, pos, body);
        return landed;
    }
}
