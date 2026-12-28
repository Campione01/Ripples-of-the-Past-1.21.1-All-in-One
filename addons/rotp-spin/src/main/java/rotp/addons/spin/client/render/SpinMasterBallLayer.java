package rotp.addons.spin.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.entity.SpinMasterEntity;

/** The hip mount belongs to the coat. The ball itself uses the same model as the held item. */
@EventBusSubscriber(modid = SpinAddon.MOD_ID, value = Dist.CLIENT)
public final class SpinMasterBallLayer extends RenderLayer<SpinMasterEntity, HumanoidModel<SpinMasterEntity>> {
    private final ItemStack ball = new ItemStack(SpinAddon.STEEL_BALL.get());

    private SpinMasterBallLayer(SpinMasterRenderer renderer) {
        super(renderer);
    }

    @SubscribeEvent
    public static void attach(EntityRenderersEvent.AddLayers event) {
        SpinMasterRenderer renderer = event.getRenderer(SpinAddon.SPIN_MASTER.get());
        renderer.addLayer(new SpinMasterBallLayer(renderer));
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int light, SpinMasterEntity master,
            float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float yaw, float pitch) {
        if (master.isInvisible()) return;
        poses.pushPose();
        try {
            getParentModel().body.translateAndRotate(poses);
            poses.translate(-2.9F / 16, 9.25F / 16, -3.65F / 16);
            // The held model has a four-unit diameter. Seat the rear half of a 2.75-unit ball in the carrier.
            poses.scale(0.6875F, -0.6875F, -0.6875F);
            poses.translate(-0.5F, -0.5F, -0.5F);
            IClientItemExtensions.of(ball).getCustomRenderer().renderByItem(ball, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    poses, buffers, light, LivingEntityRenderer.getOverlayCoords(master, 0));
        } finally {
            poses.popPose();
        }
    }
}
