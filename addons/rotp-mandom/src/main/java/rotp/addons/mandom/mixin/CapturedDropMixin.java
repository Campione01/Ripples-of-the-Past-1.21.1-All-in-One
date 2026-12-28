package rotp.addons.mandom.mixin;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.CommonHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.MandomTransfers;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(value = CommonHooks.class, remap = false)
abstract class CapturedDropMixin {
    @Inject(method = "onPlayerTossEvent", at = @At("RETURN"))
    private static void rotpMandom$toss(Player player, ItemStack stack, boolean includeName,
            CallbackInfoReturnable<ItemEntity> result) {
        MandomTransfers.dropped(player, result.getReturnValue());
    }

    @Inject(method = "handleBlockDrops", at = @At("RETURN"))
    private static void rotpMandom$harvest(ServerLevel level, BlockPos pos, BlockState state,
            BlockEntity block, List<ItemEntity> drops, Entity breaker, ItemStack tool, CallbackInfo callback) {
        if (MandomRewindService.recording(level)) {
            for (ItemEntity drop : drops) {
                MandomTransfers.dropped(pos, drop);
            }
        }
    }
}
