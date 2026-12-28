package rotp.addons.sbrextras.client.mount;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.sbrextras.ExtrasAddon;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class MountRenderLayer<T extends Mob, M extends EntityModel<T>> extends RenderLayer<T, M> {
    private MountRenderLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        addLayer(event, EntityType.HORSE);
        addLayer(event, EntityType.MULE);
        addLayer(event, EntityType.CAMEL);
        addLayer(event, EntityType.PIG);
    }

    private static <T extends Mob> void addLayer(EntityRenderersEvent.AddLayers event, EntityType<T> type) {
        EntityRenderer<T> renderer = event.getRenderer(type);
        if (renderer instanceof LivingEntityRenderer<T, ?> parent) {
            attach(parent);
        }
    }

    private static <T extends Mob, M extends EntityModel<T>> void attach(LivingEntityRenderer<T, M> parent) {
        parent.addLayer(new MountRenderLayer<>(parent));
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int packedLight, T mount,
            float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
            float netHeadYaw, float headPitch) {
        if (mount.isInvisible()) {
            return;
        }
        pose.pushPose();
        try {
            NeoForge.EVENT_BUS.post(new MountRenderEvent(
                    mount, getParentModel(), pose, buffers, packedLight, partialTick));
        } finally {
            pose.popPose();
        }
    }
}
