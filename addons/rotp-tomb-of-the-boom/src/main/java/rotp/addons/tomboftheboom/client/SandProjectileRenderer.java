package rotp.addons.tomboftheboom.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.tomboftheboom.SandProjectile;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.util.functions.MathUtil;

@EventBusSubscriber(modid = TombOfTheBoomAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SandProjectileRenderer extends EntityRenderer<SandProjectile> {
    private final SandShard shard = new SandShard();

    public SandProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SandProjectile.TYPE.get(), SandProjectileRenderer::new);
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        BlademailLayer.addLayers(event);
    }

    @Override
    public void render(SandProjectile entity, float yaw, float partialTick, PoseStack poses,
            MultiBufferSource buffers, int light) {
        Vec3 velocity = entity.getDeltaMovement();
        poses.pushPose();
        // Follow the current velocity even after another Stand has bent the trajectory.
        poses.mulPose(Axis.YP.rotationDegrees(-MathUtil.yRotDegFromVec(velocity)));
        poses.mulPose(Axis.XP.rotationDegrees(MathUtil.xRotDegFromVec(velocity)));
        poses.translate(0.0, 0.0, -0.25);
        shard.render(poses, buffers.getBuffer(SandShard.MATERIAL), light, entity.isBloodLaced());
        poses.popPose();
        super.render(entity, yaw, partialTick, poses, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(SandProjectile entity) {
        return SandShard.TEXTURE;
    }
}
