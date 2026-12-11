package rotp.addons.ger.client.evolution;

import org.joml.Quaternionf;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.core.client.entityrender.stand.StandOpacityPolicy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The evolution's light in the world, drawn after the particles (DESIGN-ger-evo.md 5.2, 5.4, 5.5): the burst and the
 * glow at the wound, the rays turning out of it, the shell's flying tiles and the great star of the flash. Additive
 * pixel sprites at full brightness, turned to the camera.
 */
public final class GerEvolutionWorldFx {
    private static final ResourceLocation[] WOUND = new ResourceLocation[4];
    private static final ResourceLocation RAY = GoldExperienceRequiemAddon.id("textures/evolution/ray.png");
    private static final ResourceLocation STAR = GoldExperienceRequiemAddon.id("textures/evolution/flash_star.png");
    private static final double FAR = 64.0D;

    static {
        for (int i = 0; i < WOUND.length; i++) {
            WOUND[i] = GoldExperienceRequiemAddon.id("textures/evolution/wound_" + i + ".png");
        }
    }

    private GerEvolutionWorldFx() {}

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack.Pose base = event.getPoseStack().last();
        Quaternionf facing = event.getCamera().rotation();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        for (EvolutionView view : GerEvolutionClient.views()) {
            Entity entity = level.getEntity(view.userId);
            if (!(entity instanceof LivingEntity user) || !GerEvolutionClient.seesDetached(user)) {
                continue;
            }
            Vec3 wound = GerEvolutionClient.wound(view, user);
            if (wound.distanceTo(camera) > FAR) {
                continue;
            }
            float t = view.time(partialTick);
            float light = view.fade(partialTick) * StandOpacityPolicy.opacityMultiplierForUser(user);
            if (light <= 0.0F) {
                continue;
            }
            float x = (float) (wound.x - camera.x);
            float y = (float) (wound.y - camera.y);
            float z = (float) (wound.z - camera.z);
            PoseStack.Pose pose = EvolutionDraw.facingCamera(base, x, y, z, facing);
            if (t >= GerEvolutionTimeline.IMPACT && t < GerEvolutionTimeline.SHATTER && !view.shattered) {
                woundLight(buffers, pose, t, light);
            }
            if (t >= GerEvolutionTimeline.FLASH && t < GerEvolutionTimeline.FLASH + 6) {
                float u = (t - GerEvolutionTimeline.FLASH) / 6.0F;
                float half = 1.75F * (1.0F - u);
                int c = Math.round(255 * light);
                EvolutionDraw.sprite(buffers.getBuffer(RenderType.eyes(STAR)), pose, half, u * 0.6F, c, c, c, 255);
                buffers.endBatch(RenderType.eyes(STAR));
            }
        }
        GerEvolutionShards.render(base, camera, partialTick);
    }

    private static void woundLight(MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, float t, float light) {
        float impact = t - GerEvolutionTimeline.IMPACT;
        if (impact < 3.0F) {
            // the burst at the stab: 0.9 blocks across, shrinking to 0.4
            float half = Mth.lerp(impact / 3.0F, 0.45F, 0.2F);
            int c = Math.round(255 * light);
            RenderType type = RenderType.eyes(WOUND[0]);
            EvolutionDraw.sprite(buffers.getBuffer(type), pose, half, 0.0F, c, c, c, 255);
            buffers.endBatch(type);
        }
        float size = t < GerEvolutionTimeline.CRACKS
                ? Mth.lerp(impact / (GerEvolutionTimeline.CRACKS - GerEvolutionTimeline.IMPACT), 0.25F, 0.5F)
                : Mth.lerp((t - GerEvolutionTimeline.CRACKS) / (GerEvolutionTimeline.SHATTER
                        - GerEvolutionTimeline.CRACKS), 0.5F, 0.8F);
        float pulse = 0.85F + 0.15F * Mth.sin(t * 0.7F);
        int c = Math.round(255 * light * pulse);
        RenderType glow = RenderType.eyes(WOUND[((int) (t / 2.0F)) & 3]);
        EvolutionDraw.sprite(buffers.getBuffer(glow), pose, size / 2.0F, 0.0F, c, c, c, 255);
        buffers.endBatch(glow);
        if (t >= GerEvolutionTimeline.IMPACT + 2) {
            float grow = Mth.clamp((t - 30.0F) / 50.0F, 0.0F, 1.0F);
            int rays = 3 + Math.round(3 * grow);
            float length = Mth.lerp(Mth.clamp((t - 30.0F) / 90.0F, 0.0F, 1.0F), 0.6F, 2.0F);
            float turn = t * 2.0F * Mth.DEG_TO_RAD;
            RenderType type = RenderType.eyes(RAY);
            VertexConsumer vertices = buffers.getBuffer(type);
            int c2 = Math.round(255 * light);
            for (int i = 0; i < rays; i++) {
                float angle = turn + i * Mth.TWO_PI / rays;
                // the strip is 8 texels wide; its texels stay square at the longest ray (64 texels over 2 blocks)
                EvolutionDraw.ray(vertices, pose, angle, length, 0.25F, c2, c2, c2);
            }
            buffers.endBatch(type);
        }
    }
}
