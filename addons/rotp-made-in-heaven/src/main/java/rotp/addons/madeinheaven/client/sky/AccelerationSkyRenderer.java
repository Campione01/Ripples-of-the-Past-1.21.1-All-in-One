package rotp.addons.madeinheaven.client.sky;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.slf4j.Logger;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientSkyRenderContext;
import rotp.core.api.client.render.ClientSkyRenderer;
import rotp.core.api.client.render.ClientSkyRenderers;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.client.cinematic.CriticalPointClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/**
 * Vanilla's overworld sky while an acceleration's time runs and no shader pack draws (PFB-17), in vanilla's order from
 * LevelRenderer.renderSky with vanilla's own sky, star and dark buffers: the dome in the presented colour, the sunrise
 * fans as the frame shows them (both sides at once, at their mean, once the day blurs), the sun and the moon as the
 * frame's smear (CelestialSmear) in place of vanilla's two quads, which nothing else can hide, and the stars turned
 * over the frame's span in copies of equal share, fading out as they would vanish into their own trails. Every sky an
 * effect draws in vanilla's place comes first.
 */
@OnlyIn(Dist.CLIENT)
final class AccelerationSkyRenderer implements ClientSkyRenderer {
    /** Under every sky an effect draws in vanilla's place: a time erase's, the cinematic's, a realm's. */
    static final int PRIORITY = ClientSkyRenderers.HIGHEST_PRIORITY - 100;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AccelerationSkyRenderer INSTANCE = new AccelerationSkyRenderer();
    @Nullable private static final MethodHandle SKY_BUFFER = buffer("skyBuffer");
    @Nullable private static final MethodHandle STAR_BUFFER = buffer("starBuffer");
    @Nullable private static final MethodHandle DARK_BUFFER = buffer("darkBuffer");
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f POSE = new Matrix4f();
    @Nullable private static VertexBuffer fan;
    private static boolean broken;

    private AccelerationSkyRenderer() {}

    static void register() {
        ClientSkyRenderers.register(MadeInHeavenAddon.id("acceleration_sky"), PRIORITY, query -> provide(query.level()));
    }

    @Nullable
    private static ClientSkyRenderer provide(ClientLevel level) {
        if (broken || SKY_BUFFER == null || STAR_BUFFER == null || DARK_BUFFER == null || !SkyClock.running(level)
                || !vanillaSky(level) || CosmosPackRouter.general() != CosmosPackRoute.NO_SHADERS
                || CriticalPointClient.hidesWorld() || !CelestialSmear.ready()) {
            return null;
        }
        return INSTANCE;
    }

    /** The overworld's own sky, which this one is drawn in place of: no other dimension's, and no modded sky. */
    static boolean vanillaSky(ClientLevel level) {
        return level.effects().getClass() == DimensionSpecialEffects.OverworldEffects.class;
    }

    @Override
    public void render(ClientSkyRenderContext context) {
        ClientLevel level = context.level();
        Camera camera = context.camera();
        float partial = context.partialTick();
        // this sky is the one shown, drawn or hidden by fog: the sky colour and the clouds read only its daylight
        SkyClock.markSkyDrawn();
        context.skyFogSetup().run();
        if (context.foggy() || skyHidden(camera)) {
            return;
        }
        LevelRenderer levelRenderer = Minecraft.getInstance().levelRenderer;
        VertexBuffer sky = buffer(SKY_BUFFER, levelRenderer);
        VertexBuffer stars = buffer(STAR_BUFFER, levelRenderer);
        VertexBuffer dark = buffer(DARK_BUFFER, levelRenderer);
        if (sky == null || stars == null || dark == null) {
            return;
        }
        Matrix4f projection = context.projectionMatrix();
        VIEW.set(context.frustumMatrix());
        ShaderInstance position = GameRenderer.getPositionShader();
        Vec3 colour = level.getSkyColor(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), partial);
        FogRenderer.levelFogColor();
        RenderSystem.depthMask(false);
        float[] deep = AccelerationSkyRules.MEAN_ZENITH;
        float mean = SkyClock.averaging();
        RenderSystem.setShaderColor((float) colour.x * (1.0F + (deep[0] - 1.0F) * mean), (float) colour.y * (1.0F + (deep[1] - 1.0F) * mean),
                (float) colour.z * (1.0F + (deep[2] - 1.0F) * mean), 1.0F);
        sky.bind();
        sky.drawWithShader(VIEW, projection, position);
        VertexBuffer.unbind();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        fan(projection, false, SkyCycle.WEST_ALPHA);
        fan(projection, true, SkyCycle.EAST_ALPHA);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        float clear = 1.0F - level.getRainLevel(partial);
        CelestialSmear.drawSky(VIEW, projection, clear);
        float starlight = level.getStarBrightness(partial) * clear;
        StarTrails.draw(level, VIEW, projection, starlight);

        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        stars(stars, projection, starlight, context.skyFogSetup());
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();

        RenderSystem.setShaderColor(0.0F, 0.0F, 0.0F, 1.0F);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && eyeHeight(player, partial) - level.getLevelData().getHorizonHeight(level) < 0.0D) {
            POSE.set(VIEW).translate(0.0F, 12.0F, 0.0F);
            dark.bind();
            dark.drawWithShader(POSE, projection, position);
            VertexBuffer.unbind();
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.depthMask(true);
    }

    // One side's sunrise fan as the frame shows it: vanilla's fan, its colour and alpha the frame's means.
    private static void fan(Matrix4f projection, boolean east, int alphaCurve) {
        float alpha = SkyClock.shown(alphaCurve);
        if (!(alpha > 1.0F / 512.0F)) {
            return;
        }
        float red = Math.min(1.0F, SkyClock.shown(alphaCurve + 1) / alpha);
        float green = Math.min(1.0F, SkyClock.shown(alphaCurve + 2) / alpha);
        RenderSystem.setShaderColor(red, green, SkyCycle.SUNRISE_BLUE, Math.min(1.0F, alpha));
        POSE.set(VIEW).rotateX(Mth.HALF_PI).rotateZ(east ? Mth.PI : 0.0F).rotateZ(Mth.HALF_PI)
                .scale(1.0F, 1.0F, Math.min(1.0F, alpha));
        VertexBuffer mesh = fanMesh();
        mesh.bind();
        mesh.drawWithShader(POSE, projection, GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();
    }

    // The stars turned back over the frame's turn of the sky, each copy an equal share of their light.
    private static void stars(VertexBuffer stars, Matrix4f projection, float brightness, Runnable skyFogSetup) {
        if (!(brightness > 0.0F)) {
            return;
        }
        double end = SkyClock.dayTime();
        double turns = SkyCycle.turns(end);
        float degrees = (float) (Math.max(0.0D, turns - SkyCycle.turns(end - SkyClock.span())) * 360.0D);
        int copies = AccelerationSkyRules.starCopies(degrees);
        // as fast as they can still be seen as points; StarTrails draws them from there on
        float share = AccelerationSkyRules.starShare(degrees)
                * (StarTrails.ready() ? 1.0F - AccelerationSkyRules.starTrailShare(AccelerationSkyRules.tailHz(SkyClock.tail())) : 1.0F);
        if (!(share > 0.0F)) {
            return;
        }
        ShaderInstance shader = stars.getFormat() == DefaultVertexFormat.POSITION_COLOR
                ? GameRenderer.getPositionColorShader() : GameRenderer.getPositionShader();
        float now = (float) ((turns - Math.floor(turns)) * Math.PI * 2.0D);
        float back = (float) Math.toRadians(degrees);
        RenderSystem.setShaderColor(brightness, brightness, brightness, brightness * share);
        FogRenderer.setupNoFog();
        stars.bind();
        for (int copy = 0; copy < copies; copy++) {
            float angle = copies == 1 ? now : now - back * copy / (copies - 1);
            POSE.set(VIEW).rotateY(-Mth.HALF_PI).rotateX(angle);
            stars.drawWithShader(POSE, projection, shader);
        }
        VertexBuffer.unbind();
        skyFogSetup.run();
    }

    private static VertexBuffer fanMesh() {
        VertexBuffer mesh = fan;
        if (mesh == null) {
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,
                    DefaultVertexFormat.POSITION_COLOR);
            builder.addVertex(0.0F, 100.0F, 0.0F).setColor(1.0F, 1.0F, 1.0F, 1.0F);
            for (int j = 0; j <= 16; j++) {
                float angle = j * Mth.TWO_PI / 16.0F;
                float sin = Mth.sin(angle);
                float cos = Mth.cos(angle);
                builder.addVertex(sin * 120.0F, cos * 120.0F, -cos * 40.0F).setColor(1.0F, 1.0F, 1.0F, 0.0F);
            }
            mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
            mesh.bind();
            mesh.upload(builder.buildOrThrow());
            VertexBuffer.unbind();
            fan = mesh;
        }
        return mesh;
    }

    /** The camera sees no sky: it is in lava or powder snow, or blinded (LevelRenderer.doesMobEffectBlockSky). */
    static boolean skyHidden(Camera camera) {
        FogType fog = camera.getFluidInCamera();
        return fog == FogType.POWDER_SNOW || fog == FogType.LAVA || blindedSky(camera);
    }

    // LevelRenderer.doesMobEffectBlockSky
    private static boolean blindedSky(Camera camera) {
        return camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
    }

    private static double eyeHeight(LocalPlayer player, float partial) {
        return Mth.lerp(partial, player.yo, player.getY()) + player.getEyeHeight();
    }

    @Nullable
    private static VertexBuffer buffer(@Nullable MethodHandle handle, LevelRenderer levelRenderer) {
        if (handle == null || broken) {
            return null;
        }
        try {
            return (VertexBuffer) handle.invokeExact(levelRenderer);
        }
        catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) {
                throw error;
            }
            // from the next frame on vanilla's sky is drawn instead
            broken = true;
            LOGGER.warn("Vanilla's sky buffers could not be read; the accelerating sky keeps vanilla's.", failure);
            return null;
        }
    }

    // Vanilla's sky buffers are private; read once by name, as NeoForge runs with Mojang's names.
    @Nullable
    private static MethodHandle buffer(String name) {
        try {
            Field field = ObfuscationReflectionHelper.findField(LevelRenderer.class, name);
            return MethodHandles.lookup().unreflectGetter(field);
        }
        catch (RuntimeException | ReflectiveOperationException | LinkageError absent) {
            LOGGER.warn("Vanilla's sky buffer {} is not there; the accelerating sky keeps vanilla's.", name, absent);
            return null;
        }
    }

    /** On leaving a world: the fan's mesh goes. */
    static void release() {
        RenderSystem.assertOnRenderThread();
        if (fan != null) {
            fan.close();
            fan = null;
        }
    }
}
