package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.mandom.MandomTransfers;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(Player.class)
abstract class PlayerInteractionTransferMixin {
    @WrapMethod(method = "interactOn")
    private InteractionResult rotpMandom$give(Entity target, InteractionHand hand, Operation<InteractionResult> original) {
        Player player = (Player) (Object) this;
        if (!(player.level() instanceof ServerLevel level) || !MandomRewindService.recording(level)) {
            return original.call(target, hand);
        }
        ItemStack before = player.getItemInHand(hand).copy();
        InteractionResult result = original.call(target, hand);
        if (result.consumesAction() && !ItemStack.matches(before, player.getItemInHand(hand))) {
            MandomTransfers.move(player, target);
        }
        return result;
    }
}
