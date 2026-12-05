package rotp.core.mixin.client.render;

import com.mojang.blaze3d.vertex.PoseStack;

import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import rotp.core.client.render.PlayerFormRenderer;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererFormNameTagMixin extends EntityRenderer<LivingEntity>
        implements PlayerFormRenderer.NameTagRenderer {
    protected LivingEntityRendererFormNameTagMixin(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void jojo_ripples$renderFormNameTag(Player player, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        // Use EntityRenderer's name event and PlayerRenderer's virtual visibility and drawing methods.
        super.render(player, player.getYRot(), partialTick, poseStack, buffer, packedLight);
    }
}
