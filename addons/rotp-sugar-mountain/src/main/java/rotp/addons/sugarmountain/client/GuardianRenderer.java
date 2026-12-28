package rotp.addons.sugarmountain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.sugarmountain.Guardian;
import rotp.addons.sugarmountain.SugarMountainAddon;

@EventBusSubscriber(modid = SugarMountainAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class GuardianRenderer extends EntityRenderer<Guardian> {
    private static final ResourceLocation TEXTURE = SugarMountainAddon.id("textures/entity/guardian.png");
    private final ModelPart root;
    private final ItemRenderer items;

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(GuardianModel.LAYER, GuardianModel::createLayer);
        event.registerLayerDefinition(PortableSpringModel.LAYER, PortableSpringModel::createLayer);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Guardian.GUARDIAN.get(), GuardianRenderer::new);
        event.registerEntityRenderer(Guardian.PORTABLE_SPRING.get(), PortableSpringRenderer::new);
    }

    private GuardianRenderer(EntityRendererProvider.Context context) {
        super(context);
        root = context.bakeLayer(GuardianModel.LAYER);
        items = context.getItemRenderer();
        shadowRadius = 0.31F;
    }

    @Override
    public ResourceLocation getTextureLocation(Guardian guardian) {
        return TEXTURE;
    }

    @Override
    public void render(Guardian guardian, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
        float age = guardian.tickCount + partial;
        float breath = Mth.sin(age * 0.09F);
        float elapsed = guardian.level().getGameTime() - guardian.presentedAt() + partial;
        float t = guardian.original().isEmpty() ? 0 : Mth.clamp(elapsed / 10.0F, 0.0F, 1.0F);
        float lift = t * t * (3 - 2 * t);
        root.getChild("head").xRot = 0.04F + 0.03F * breath + 0.09F * lift;
        root.getChild("head").zRot = 0.05F * Mth.sin(age * 0.03F);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(-1, -1, 1);
        offer("right", guardian, guardian.original(), lift, breath, pose, buffer, light);
        offer("left", guardian, guardian.treasure(), lift, -breath, pose, buffer, light);
        root.render(pose, buffer.getBuffer(RenderType.entityCutout(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(guardian, yaw, partial, pose, buffer, light);
    }

    private void offer(String side, Guardian guardian, ItemStack item, float lift, float breath,
            PoseStack pose, MultiBufferSource buffer, int light) {
        ModelPart shoulder = root.getChild(side);
        ModelPart forearm = shoulder.getChild("forearm");
        shoulder.xRot = -0.12F - 0.54F * lift + breath * 0.018F;
        forearm.xRot = -0.25F - 0.83F * lift;
        if (item.isEmpty()) {
            return;
        }
        pose.pushPose();
        shoulder.translateAndRotate(pose);
        forearm.translateAndRotate(pose);
        pose.translate(0, 4.5F / 16.0F, 0);
        pose.mulPose(Axis.XP.rotation(-shoulder.xRot - forearm.xRot));
        pose.translate(0, -2.5F / 16.0F, 0);
        pose.scale(-0.55F, -0.55F, 0.55F);
        pose.mulPose(Axis.YP.rotationDegrees(side.equals("right") ? 22.0F : -22.0F));
        items.renderStatic(item, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY,
                pose, buffer, guardian.level(), guardian.getId());
        pose.popPose();
    }
}
