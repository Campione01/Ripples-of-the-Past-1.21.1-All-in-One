package rotp.addons.d4c.mixin.client;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;

import org.spongepowered.asm.mixin.Mixin;

import rotp.addons.d4c.mummy.D4CMummyEquipment;

import net.minecraft.client.model.SkullModelBase;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.core.Direction;

/** A head a mummified vessel wears (CustomHeadLayer draws skulls without the item renderer) keeps its own texture. */
@Mixin(SkullBlockRenderer.class)
abstract class SkullBlockRendererMummyMixin {
    @WrapMethod(method = "renderSkull(Lnet/minecraft/core/Direction;FFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/model/SkullModelBase;"
            + "Lnet/minecraft/client/renderer/RenderType;)V")
    private static void rotpD4c$equipment(@Nullable Direction direction, float yRot, float mouth, PoseStack pose,
            MultiBufferSource buffer, int light, SkullModelBase model, RenderType type, Operation<Void> original) {
        D4CMummyEquipment.around(() -> original.call(direction, yRot, mouth, pose, buffer, light, model, type));
    }
}
