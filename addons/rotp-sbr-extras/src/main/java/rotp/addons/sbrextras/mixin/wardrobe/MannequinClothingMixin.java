package rotp.addons.sbrextras.mixin.wardrobe;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.wardrobe.StorySets;
import rotp.core.mechanics.clothes.mannequin.MannequinEntity;

@Mixin(value = MannequinEntity.class, remap = false)
abstract class MannequinClothingMixin {
    @Inject(method = "interactAt", at = @At("HEAD"), cancellable = true)
    private void sbrExtras$wearClothing(Player player, Vec3 hit, InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir) {
        if (StorySets.isTack(player.getItemInHand(hand))) cir.setReturnValue(InteractionResult.PASS);
    }
}
