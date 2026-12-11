package rotp.addons.scarymonsters.mixin.client;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.client.tool.DinosaurGlint;
import rotp.addons.scarymonsters.client.tool.TeethOverlays;

@Mixin(ItemRenderer.class)
abstract class ItemRendererGlintMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Z"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II"
            + "Lnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;hasFoil()Z"), require = 3)
    private boolean scaryMonsters$dinosaurFoil(ItemStack stack, Operation<Boolean> original) {
        return DinosaurGlint.foil(stack, original.call(stack));
    }

    // At draw time, so override models (a drawn bow) and other mods' baked models are covered as they are drawn.
    @WrapOperation(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Z"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II"
            + "Lnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/model/BakedModel;"
                    + "getRenderPasses(Lnet/minecraft/world/item/ItemStack;Z)Ljava/util/List;"))
    private List<BakedModel> scaryMonsters$teethPass(BakedModel model, ItemStack stack, boolean fabulous,
            Operation<List<BakedModel>> original) {
        return TeethOverlays.withTeeth(original.call(model, stack, fabulous), stack);
    }

    // The teeth pass's UVs are its own texture's, not the block atlas's: its glint is sampled where the item's sprite is.
    @WrapOperation(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Z"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II"
            + "Lnet/minecraft/client/resources/model/BakedModel;)V",
            at = {
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;getFoilBufferDirect("
                            + "Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;ZZ)"
                            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;"),
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;getFoilBuffer("
                            + "Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;ZZ)"
                            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;")},
            require = 2)
    private VertexConsumer scaryMonsters$teethGlint(MultiBufferSource source, RenderType type, boolean item, boolean glint,
            Operation<VertexConsumer> original) {
        return TeethOverlays.foilBuffer(source, type, item, glint, original);
    }

    @WrapOperation(method = {
            "getFoilBuffer(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;ZZ)"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;",
            "getFoilBufferDirect(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;ZZ)"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;",
            "getArmorFoilBuffer(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;Z)"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;",
            "getCompassFoilBuffer(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"},
            at = {
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;glint()Lnet/minecraft/client/renderer/RenderType;"),
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;glintTranslucent()Lnet/minecraft/client/renderer/RenderType;"),
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;entityGlint()Lnet/minecraft/client/renderer/RenderType;"),
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;entityGlintDirect()Lnet/minecraft/client/renderer/RenderType;"),
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;armorEntityGlint()Lnet/minecraft/client/renderer/RenderType;")},
            require = 7)
    private static RenderType scaryMonsters$dinosaurGlint(Operation<RenderType> original) {
        return DinosaurGlint.swap(original.call());
    }
}
