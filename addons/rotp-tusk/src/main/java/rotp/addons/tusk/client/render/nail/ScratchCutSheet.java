package rotp.addons.tusk.client.render.nail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.entity.NailAirBladeEntity;

/** The ACT1 nail scratch: four expanding wave sheets along the ground (0.8.0 ScratchCutSheet). */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class ScratchCutSheet {
    private static final ResourceLocation TEXTURE = TuskAddon.id("textures/particle/scratch_cut_wave.png");
    private static final float[] DURATION = {5.0F, 6.25F, 7.0F, 5.75F};
    private static final float[] REACH = {1.0F, 0.86F, 0.95F, 0.78F};
    private static final float[] HEIGHT = {4.4F, 3.4F, 4.9F, 3.8F};
    private static final float[] FADE_START = {0.72F, 0.66F, 0.79F, 0.7F};

    private ScratchCutSheet() {}

    public static RenderType layer() {
        return RenderType.entityTranslucentEmissive(TEXTURE);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        VertexConsumer consumer = null;
        for (NailAirBladeEntity sheet : TuskSceneIndex.sheets()) {
            if (!TuskSceneIndex.live(sheet) || !sheet.visualOnly()
                    || sheet.position().distanceToSqr(camera) > 9216.0) {
                continue;
            }
            if (consumer == null) {
                consumer = buffers.getBuffer(layer());
            }
            Vec3 offset = sheet.position().subtract(camera);
            PoseStack stack = event.getPoseStack();
            stack.pushPose();
            stack.translate(offset.x, offset.y, offset.z);
            NailAirBladeRenderer.scratchPlane(stack, sheet.scratchYaw());
            draw(stack, consumer, sheet.scratchLength(), sheet.tickCount + partial);
            stack.popPose();
        }
        if (consumer != null) {
            buffers.endBatch(layer());
        }
    }

    public static int waveCount() {
        return DURATION.length;
    }

    public static float progress(int wave, float age) {
        return age / DURATION[wave];
    }

    public static float waveHeight(int wave, float age) {
        return 0.35F + (HEIGHT[wave] - 0.35F) * progress(wave, age);
    }

    public static float waveWidth(int wave, float age) {
        return 0.25F + (HEIGHT[wave] * 0.5F - 0.25F) * progress(wave, age);
    }

    public static float offset(float length, int wave, float age) {
        return length * REACH[wave] * progress(wave, age) - waveWidth(wave, age) * 0.84F;
    }

    /** Each wave is the pixel-art sheet texture stretched over columns; its fade steps in quarters. */
    public static void draw(PoseStack stack, VertexConsumer consumer, float length, float age) {
        PoseStack.Pose pose = stack.last();
        for (int wave = 0; wave < waveCount(); wave++) {
            float progress = progress(wave, age);
            if (progress < 0.0F || progress >= 1.0F) {
                continue;
            }
            float width = waveWidth(wave, age);
            float height = waveHeight(wave, age);
            float offset = offset(length, wave, age);
            float fade = PixelFx.stepAlpha(0.8F * (1.0F - smooth((progress - FADE_START[wave]) / (1.0F - FADE_START[wave]))));
            int columns = Math.max(24, (int) (length * 12.0F));
            for (int i = 0; i < columns; i++) {
                float a = Math.max(length * i / columns, offset);
                float b = Math.min(length * (i + 1.0F) / columns, offset + width);
                if (b <= a) {
                    continue;
                }
                float u0 = (a - offset) / width;
                float u1 = (b - offset) / width;
                vertex(pose, consumer, a, 0.0F, u0, 1.0F, fade);
                vertex(pose, consumer, b, 0.0F, u1, 1.0F, fade);
                vertex(pose, consumer, b, height, u1, 0.0F, fade);
                vertex(pose, consumer, a, height, u0, 0.0F, fade);
            }
        }
    }

    private static float smooth(float value) {
        float v = Mth.clamp(value, 0.0F, 1.0F);
        return v * v * (3.0F - 2.0F * v);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer consumer, float x, float y, float u, float v,
            float alpha) {
        consumer.addVertex(pose, x, y, 0.0F).setColor(1.0F, 1.0F, 1.0F, alpha).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0.0F, 0.0F, 1.0F);
    }
}
