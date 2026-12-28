package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.mandom.MandomTransfers;

// A boat, a painting or a mob from its egg is spawned by its item, not handed over: tie it to the player who used the item up.
@Mixin(ServerPlayerGameMode.class)
abstract class VehiclePlaceTransferMixin {
    @WrapMethod(method = "useItemOn")
    private InteractionResult rotpMandom$placeOn(ServerPlayer player, Level level, ItemStack stack,
            InteractionHand hand, BlockHitResult hit, Operation<InteractionResult> original) {
        return MandomTransfers.placing(player, () -> original.call(player, level, stack, hand, hit));
    }

    @WrapMethod(method = "useItem")
    private InteractionResult rotpMandom$place(ServerPlayer player, Level level, ItemStack stack,
            InteractionHand hand, Operation<InteractionResult> original) {
        return MandomTransfers.placing(player, () -> original.call(player, level, stack, hand));
    }
}
