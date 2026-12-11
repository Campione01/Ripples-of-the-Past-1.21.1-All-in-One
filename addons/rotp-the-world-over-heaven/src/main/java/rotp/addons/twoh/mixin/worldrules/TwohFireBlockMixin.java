package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;

@Mixin(FireBlock.class)
public abstract class TwohFireBlockMixin {
    // Preserve scheduling, aging and extinguishing before the first attempt to spread.
    @Inject(method = "tick", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/block/FireBlock;checkBurnOut(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;ILnet/minecraft/util/RandomSource;ILnet/minecraft/core/Direction;)V"),
            cancellable = true)
    private void twoh$denyOutgoingSpread(BlockState state, ServerLevel level, BlockPos pos,
                                        RandomSource random, CallbackInfo ci) {
        if (TwohWorldRuleHooks.deniesFireSpread(level, pos)) {
            ci.cancel();
        }
    }

    // The first setBlock ages the existing fire. The second ignites a new position.
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean twoh$denyIncomingSpread(ServerLevel level, BlockPos pos, BlockState state,
                                           int flags, Operation<Boolean> original) {
        return !TwohWorldRuleHooks.deniesFireSpread(level, pos) && original.call(level, pos, state, flags);
    }

    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void twoh$denyBurnout(Level level, BlockPos pos, int chance, RandomSource random,
                                  int age, Direction face, CallbackInfo ci) {
        if (TwohWorldRuleHooks.deniesFireSpread(level, pos)) {
            ci.cancel();
        }
    }
}
