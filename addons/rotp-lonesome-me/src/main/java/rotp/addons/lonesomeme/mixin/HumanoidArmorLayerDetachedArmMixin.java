package rotp.addons.lonesomeme.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.lonesomeme.arm.RopeArmEntity;

@Mixin(HumanoidArmorLayer.class)
abstract class HumanoidArmorLayerDetachedArmMixin {
    // The NeoForge overload still has the wearer in scope when vanilla has reset both sleeves.
    @Inject(method = "renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/LivingEntity;"
            + "Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/model/HumanoidModel;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/HumanoidArmorLayer;"
                    + "setPartVisibility(Lnet/minecraft/client/model/HumanoidModel;Lnet/minecraft/world/entity/EquipmentSlot;)V",
                    shift = At.Shift.AFTER), require = 1)
    private void rotp_lonesomeme$hideDetachedSleeve(PoseStack poseStack, MultiBufferSource buffers, LivingEntity wearer,
            EquipmentSlot slot, int light, HumanoidModel<?> model, float limbSwing, float limbSwingAmount,
            float partialTick, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (slot == EquipmentSlot.CHEST && wearer instanceof AbstractClientPlayer player
                && RopeArmEntity.getArmOf(player) != null) {
            (player.getMainArm() == HumanoidArm.LEFT ? model.leftArm : model.rightArm).visible = false;
        }
    }
}
