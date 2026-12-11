package rotp.addons.lonesomeme.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.lonesomeme.client.PlayerPartsRenderer;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererTravelNameTagMixin extends EntityRenderer<LivingEntity>
        implements PlayerPartsRenderer.NameTagRenderer {
    protected LivingEntityRendererTravelNameTagMixin(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void rotp_lonesomeme$renderTravelNameTag(AbstractClientPlayer player, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int light) {
        // Let the original renderer post the name event and apply its visibility and scoreboard rules.
        super.render(player, player.getYRot(), partialTick, poseStack, buffers, light);
    }
}
