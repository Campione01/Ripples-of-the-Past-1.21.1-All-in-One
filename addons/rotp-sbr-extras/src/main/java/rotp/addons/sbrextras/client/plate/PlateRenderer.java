package rotp.addons.sbrextras.client.plate;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.plate.NumberPlate;
import rotp.addons.sbrextras.plate.PlateFeature;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PlateRenderer {
    private static final ResourceLocation ATLAS = ExtrasAddon.id("textures/entity/number_plate.png");

    // Half-width, top and longitudinal center relative to the animated body pivot, in model pixels.
    private record Fit(float radius, float top, float center, float length, float drop) {}
    private static final Fit HORSE = new Fit(5.7F, -8.3F, -4.5F, 17F, 10.5F);
    private static final Fit CAMEL = new Fit(8.1F, -12.3F, -5.5F, 17F, 10.5F);
    private static final Fit PIG = new Fit(5.7F, -1.3F, -1.5F, 15F, 8.5F);

    private PlateRenderer() {}

    @SubscribeEvent
    public static void registerItemRenderer(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return PlateItemRenderer.INSTANCE;
            }
        }, PlateFeature.ITEM.get());
    }

    /** The caller has applied the live model's body transform, including the pig's quarter-turn. */
    public static void renderMount(LivingEntity mount, ItemStack stack, PoseStack poses,
            MultiBufferSource buffers, int light, int overlay) {
        Fit fit = mount instanceof Camel ? CAMEL : mount instanceof Pig ? PIG : HORSE;
        // The mule's panniers start at z = -4. Keep the same horse panel ahead of both boxes.
        boolean panniers = mount instanceof Mule mule && mule.hasChest();
        float center = panniers ? -10.5F : fit.center;
        float length = panniers ? 12F : fit.length;
        poses.pushPose();
        try {
            if (mount instanceof Pig) {
                poses.mulPose(Axis.XP.rotationDegrees(-90));
            }
            poses.scale(1 / 16F, 1 / 16F, 1 / 16F);
            poses.translate(0, fit.top, center);
            PlateMesh mesh = new PlateMesh(poses, buffers.getBuffer(RenderType.entityCutout(ATLAS)),
                    light, overlay, NumberPlate.get(stack));
            mesh.bridge(fit.radius, length);
            for (int direction = -1; direction <= 1; direction += 2) {
                poses.pushPose();
                try {
                    poses.mulPose(Axis.YP.rotationDegrees(direction * 90));
                    poses.translate(0, 0, -fit.radius);
                    poses.scale(length / 15F, fit.drop / 11F, 1);
                    mesh.panel(false);
                } finally {
                    poses.popPose();
                }
            }
        } finally {
            poses.popPose();
        }
    }

    private static final class PlateItemRenderer extends BlockEntityWithoutLevelRenderer {
        private static final PlateItemRenderer INSTANCE = new PlateItemRenderer();

        private PlateItemRenderer() {
            super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
        }

        @Override
        public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poses,
                MultiBufferSource buffers, int light, int overlay) {
            poses.pushPose();
            try {
                // Local +Y points down the fabric and -Z faces the reader, as on the mount.
                poses.translate(7.5F / 16, 14F / 16, 8.5F / 16);
                poses.mulPose(Axis.XP.rotationDegrees(180));
                poses.scale(1 / 16F, 1 / 16F, 1 / 16F);
                var vertices = buffers.getBuffer(RenderType.entityCutout(ATLAS));
                new PlateMesh(poses, vertices, light, overlay, NumberPlate.get(stack)).panel(true);
            } finally {
                poses.popPose();
            }
        }
    }
}
