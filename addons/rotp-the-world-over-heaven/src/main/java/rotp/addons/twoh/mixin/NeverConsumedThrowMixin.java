package rotp.addons.twoh.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rotp.addons.twoh.NeverConsumedUse;
import rotp.addons.twoh.overwrite.NeverConsumed;

@Mixin(ServerPlayerGameMode.class)
abstract class NeverConsumedThrowMixin {
    @Redirect(method = "useItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;use(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResultHolder;"))
    private InteractionResultHolder<ItemStack> rotpTwoh$keepThrowable(
            ItemStack stack, Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer) || !NeverConsumedUse.protectsThrow(stack)) {
            return stack.use(level, player, hand);
        }
        ItemStack original = stack.copy();
        var result = stack.use(level, player, hand);
        if (!result.getResult().consumesAction() || !stack.isEmpty() && !result.getObject().isEmpty()
                || !original.get(NeverConsumed.TYPE.get()).rollPreserve(serverPlayer.getRandom())) {
            return result;
        }
        NeverConsumedUse.applyCooldown(serverPlayer, original.getItem(), NeverConsumedUse.potionCooldown(original));
        // A replacement forces the server's normal hand update after the client predicts the throw.
        return new InteractionResultHolder<>(result.getResult(), original);
    }
}
