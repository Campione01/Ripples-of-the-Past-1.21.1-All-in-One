package rotp.addons.madeinheaven.client.sky;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;

import rotp.core.api.client.render.ClientSkyPresentation;
import rotp.core.api.client.render.ClientSkyPresentationProviders;
import rotp.core.api.client.render.ClientSkyRenderers;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.TimeAccelerationState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The accelerating universe's sky (DESIGN B.1 S0) on every client where the acceleration's time runs, through the
 * core's sky presentation: the sky's colour, its light and its stars follow AccelerationSkyRules, so a shader pack that
 * reads the presented time keeps its own sun. Without shaders the sun also leaves a band of light along its path, drawn
 * over vanilla's sky and under the world; a sky drawn in place of vanilla's (a time erase's, the cinematic's) gets none.
 * The merged climb has its ring of light instead (ClimbRing), also under a shader pack.
 */
@OnlyIn(Dist.CLIENT)
public final class AccelerationSky {
    // Just under the cinematic's days and a time erase's own presentation, which come first while they run.
    static final int PRIORITY = ClientSkyPresentationProviders.HIGHEST_PRIORITY - 3;
    private static final float RADIUS = 100.0F;
    private static final float HALF_WIDTH = 7.0F;
    private static final float BAND_ALPHA = 0.55F;
    private static final float DEGREES_PER_SEGMENT = 3.0F;
    private static float speed;
    private static long lastDayTime = Long.MIN_VALUE;

    private AccelerationSky() {}

    /** At client construction. */
    public static void register() {
        ClientSkyPresentationProviders.register(MadeInHeavenAddon.id("acceleration_sky"), PRIORITY,
                query -> presentation(query.level()));
    }

    @Nullable
    private static ClientSkyPresentation presentation(ClientLevel level) {
        float strength = strength(level);
        if (strength <= 0.0F) {
            return null;
        }
        float darkening = darkening(level);
        return new ClientSkyPresentation() {
            @Override
            public float skyDarken(float original, float partialTick) {
                return AccelerationSkyRules.skyDarken(original, strength, darkening);
            }

            @Override
            public float starBrightness(float original, float partialTick) {
                return AccelerationSkyRules.starBrightness(original, strength, darkening);
            }

            @Override
            public Vec3 skyColor(Vec3 original, Vec3 cameraPosition, float partialTick) {
                return new Vec3(
                        AccelerationSkyRules.skyChannel((float) original.x, AccelerationSkyRules.RED, strength, darkening),
                        AccelerationSkyRules.skyChannel((float) original.y, AccelerationSkyRules.GREEN, strength, darkening),
                        AccelerationSkyRules.skyChannel((float) original.z, AccelerationSkyRules.BLUE, strength, darkening));
            }
        };
    }

    private static boolean accelerating(ClientLevel level, TimeAccelerationState state) {
        return state.active() && state.covers(level);
    }

    static float strength(ClientLevel level) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(level);
        return AccelerationSkyRules.strength(accelerating(level, state), state.phase());
    }

    private static float darkening(ClientLevel level) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(level);
        return AccelerationSkyRules.darkening(accelerating(level, state), state.phase());
    }

    /** The day time the sky runs per tick, as this client has seen it lately. */
    static float speed() {
        return speed;
    }

    private static void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            speed = 0.0F;
            lastDayTime = Long.MIN_VALUE;
            return;
        }
        long dayTime = level.getDayTime();
        speed = lastDayTime == Long.MIN_VALUE ? 0.0F : AccelerationSkyRules.smoothSpeed(speed, dayTime - lastDayTime);
        lastDayTime = dayTime;
    }

    private static void renderBand(RenderLevelStageEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        // The merged climb draws its ring instead, with or without shaders: never both.
        if (ClimbRing.replacesBand(level)) {
            ClimbRing.renderSky(event, level);
            return;
        }
        if (level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL
                || CosmosPackRouter.general() != CosmosPackRoute.NO_SHADERS || ClientSkyRenderers.suppressesClouds(level)) {
            return;
        }
        float strength = strength(level);
        float degrees = AccelerationSkyRules.bandDegrees(speed);
        if (strength <= 0.0F || degrees < 1.0F) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float light = BAND_ALPHA * (1.0F - level.getRainLevel(partial));
        PoseStack pose = new PoseStack();
        pose.mulPose(event.getModelViewMatrix());
        // where vanilla's sky puts the sun: the band is the arc it ran just now
        pose.mulPose(Axis.YP.rotationDegrees(-90.0F));
        pose.mulPose(Axis.XP.rotationDegrees(level.getTimeOfDay(partial) * 360.0F));
        Matrix4f matrix = pose.last().pose();
        int segments = Math.max(4, (int) Math.ceil(degrees / DEGREES_PER_SEGMENT));
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (int segment = 0; segment < segments; segment++) {
                float from = segment / (float) segments;
                float to = (segment + 1) / (float) segments;
                double a = Math.toRadians(from * degrees);
                double b = Math.toRadians(to * degrees);
                float alphaA = light * AccelerationSkyRules.bandAlpha(from, strength);
                float alphaB = light * AccelerationSkyRules.bandAlpha(to, strength);
                vertex(builder, matrix, -HALF_WIDTH, a, alphaA);
                vertex(builder, matrix, HALF_WIDTH, a, alphaA);
                vertex(builder, matrix, HALF_WIDTH, b, alphaB);
                vertex(builder, matrix, -HALF_WIDTH, b, alphaB);
            }
            BufferUploader.drawWithShader(builder.buildOrThrow());
        }
        finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    // A point of the sun's path the given angle behind it, in the sky's turned frame where the sun stands at +y.
    private static void vertex(BufferBuilder builder, Matrix4f matrix, float x, double behind, float alpha) {
        builder.addVertex(matrix, x, (float) (RADIUS * Math.cos(behind)), (float) (-RADIUS * Math.sin(behind)))
                .setColor(1.0F, 0.93F, 0.75F, alpha);
    }

    @EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class Events {
        private Events() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            tick();
        }

        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
                renderBand(event);
            }
            else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                ClimbRing.renderOverPack(event);
            }
        }
    }
}
