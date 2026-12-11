package rotp.addons.lonesomeme.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.lonesomeme.client.LonesomeClientEvents;

// The donor emptied the selected inventory slot while drawing; this hides only the body's main-hand item instead.
@Mixin(PlayerItemInHandLayer.class)
abstract class PlayerItemInHandLayerMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 1)
    private void rotp_lonesomeme$hideDetachedHandItem(LivingEntity entity, ItemStack stack, ItemDisplayContext context,
            HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffer, int light, CallbackInfo ci) {
        if (entity instanceof AbstractClientPlayer player && arm == player.getMainArm()
                && LonesomeClientEvents.hidesMainHandItem(player)) {
            ci.cancel();
        }
    }
}
