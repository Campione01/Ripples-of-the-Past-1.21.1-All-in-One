package rotp.addons.anubis.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.client.render.LentSword;
import rotp.addons.anubis.client.render.StandEyes;

/** For the hands of a player there is an event; the core draws those of a steered Stand in their place and leaves the method before it. */
@Mixin(ItemInHandRenderer.class)
abstract class ItemInHandRendererMixin {
    @WrapMethod(method = "renderHandsWithItems")
    private void anubis$throughTheEyesOfAStand(float partialTick, PoseStack pose, MultiBufferSource.BufferSource buffers, LocalPlayer player,
            int light, Operation<Void> hands) {
        StandEyes.around(() -> hands.call(partialTick, pose, buffers, player, light), buffers);
    }

    /** Only the game itself draws the bare arm of an empty hand, and the event can give it no other stack. */
    @ModifyVariable(method = "renderArmWithItem", at = @At("HEAD"), argsOnly = true)
    private ItemStack anubis$emptyWhileLent(ItemStack stack) {
        return LentSword.leavesHandEmpty(stack) ? ItemStack.EMPTY : stack;
    }
}
