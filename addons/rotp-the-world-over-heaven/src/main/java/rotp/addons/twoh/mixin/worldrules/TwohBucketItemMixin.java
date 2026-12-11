package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;

@Mixin(BucketItem.class)
public abstract class TwohBucketItemMixin {
    @WrapOperation(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/BucketPickup;pickupBlock(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack twoh$denyBucketPickup(BucketPickup pickup, Player player, LevelAccessor level,
                                            BlockPos pos, BlockState state, Operation<ItemStack> original) {
        if (level instanceof Level world && TwohWorldRuleHooks.deniesBlockChange(world, pos, Denial.BLOCK_PLACE, player)) {
            return ItemStack.EMPTY;
        }
        return original.call(pickup, player, level, pos, state);
    }

    // Vanilla has found the actual destination once emptyContents has passed its fallback branch.
    @Inject(method = "emptyContents(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At(value = "INVOKE", target = "Ljava/util/Optional;isPresent()Z"), cancellable = true)
    private void twoh$denyBucketEmpty(@Nullable Player player, Level level, BlockPos pos,
                                      @Nullable BlockHitResult hit, @Nullable ItemStack container,
                                      CallbackInfoReturnable<Boolean> cir) {
        if (TwohWorldRuleHooks.deniesBlockChange(level, pos, Denial.BLOCK_PLACE, player)) {
            cir.setReturnValue(false);
        }
    }
}
