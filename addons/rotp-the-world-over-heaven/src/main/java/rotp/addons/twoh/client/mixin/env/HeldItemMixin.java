package rotp.addons.twoh.client.mixin.env;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.client.overwrite.fx.HeldItemStar;

/** Where the item in the player's hand is on the screen: RenderHandEvent comes before the arm has its pose. */
@Mixin(ItemInHandRenderer.class)
abstract class HeldItemMixin {
    @Inject(method = "renderItem", at = @At("HEAD"))
    private void twoh$whereItIs(LivingEntity holder, ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose,
            MultiBufferSource buffer, int light, CallbackInfo info) {
        HeldItemStar.drawn(holder, stack, context, left, pose);
    }
}
