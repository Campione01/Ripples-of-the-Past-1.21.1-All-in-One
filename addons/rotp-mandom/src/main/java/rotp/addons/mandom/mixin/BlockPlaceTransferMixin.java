package rotp.addons.mandom.mixin;

import java.util.List;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.MandomTransfers;

@Mixin(value = EventHooks.class, remap = false)
abstract class BlockPlaceTransferMixin {
    @Inject(method = "onBlockPlace", at = @At("RETURN"))
    private static void rotpMandom$placed(Entity actor, BlockSnapshot snapshot, Direction side,
            CallbackInfoReturnable<Boolean> canceled) {
        if (!canceled.getReturnValueZ() && actor instanceof Player) {
            MandomTransfers.move(actor, snapshot.getPos());
        }
    }

    @Inject(method = "onMultiBlockPlace", at = @At("RETURN"))
    private static void rotpMandom$placedSeveral(Entity actor, List<BlockSnapshot> snapshots, Direction side,
            CallbackInfoReturnable<Boolean> canceled) {
        if (!canceled.getReturnValueZ() && actor instanceof Player) {
            for (BlockSnapshot snapshot : snapshots) {
                MandomTransfers.move(actor, snapshot.getPos());
            }
        }
    }
}
