package rotp.addons.scarymonsters.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.client.tool.DinosaurGlint;
import rotp.addons.scarymonsters.client.tool.TeethOverlays;

@Mixin(HumanoidArmorLayer.class)
abstract class HumanoidArmorGlintMixin {
    // The hasFoil test sits after the armour layers and the trim and before the glint: the teeth go there, under it.
    @WrapOperation(method = "renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;I"
            + "Lnet/minecraft/client/model/HumanoidModel;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;hasFoil()Z"))
    private boolean scaryMonsters$dinosaurArmour(ItemStack stack, Operation<Boolean> original,
            @Local(argsOnly = true) PoseStack poseStack, @Local(argsOnly = true) MultiBufferSource buffer,
            @Local(argsOnly = true) LivingEntity entity, @Local(argsOnly = true) EquipmentSlot slot,
            @Local(argsOnly = true) int light, @Local(argsOnly = true) HumanoidModel<?> model) {
        TeethOverlays.armour(stack, poseStack, buffer, entity, slot, light, model);
        return DinosaurGlint.foil(stack, original.call(stack));
    }

    @WrapOperation(method = "renderGlint(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I"
            + "Lnet/minecraft/client/model/Model;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;armorEntityGlint()Lnet/minecraft/client/renderer/RenderType;"))
    private RenderType scaryMonsters$dinosaurGlint(Operation<RenderType> original) {
        return DinosaurGlint.swap(original.call());
    }
}
