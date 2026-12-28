package rotp.addons.novemberrain.client.rainfx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.rainfx.RainColumns;
import rotp.addons.novemberrain.rainfx.RainFxScope;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ObserverWorldRenderPolicies;
import rotp.core.api.client.render.ObserverWorldRenderPolicyProvider;
import rotp.core.client.ClientTimeStopHandler;

/**
 * The zone rain in the weather pass (VANILLA and STREAKS scopes): called by the HEAD hook of
 * LevelRenderer.renderSnowAndRain, it draws every due zone's columns as vanilla draws its rain (same texture, shader,
 * vertex format and state), so a shader pack's weather program styles them. A check after the weather pass notices when
 * the hook did not run and hands the zones to the drip path for two seconds at a time.
 */
@EventBusSubscriber(modid = NovemberRainAddon.MOD_ID, value = Dist.CLIENT)
public final class ZoneRainRenderer {
    private static final ResourceLocation RAIN = ResourceLocation.withDefaultNamespace("textures/environment/rain.png");
    private static final double FADE_START = 48.0D;
    private static final int SUPPRESS_TICKS = 40;
    private static boolean hookRan;
    private static long suppressedUntil = Long.MIN_VALUE;

    private ZoneRainRenderer() {}

    /** The HEAD hook's body. Render thread. */
    public static void draw(LightTexture lightTexture, float partialTick, double camX, double camY, double camZ) {
        hookRan = true;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || !ZoneRainState.hasZones() || suppressed(level)) {
            return;
        }
        float partial = ClientTimeStopHandler.getConstantWorldPartialTick(partialTick);
        Frustum frustum = minecraft.levelRenderer.getFrustum();
        int ticks = minecraft.levelRenderer.getTicks();
        BufferBuilder builder = null;
        for (ZoneRainState.Zone zone : ZoneRainState.zones()) {
            if (zone.scope() == RainFxScope.OWN && !ScopeProbe.drawsThisFrame(zone)) continue;
            boolean probe = ScopeProbe.drawsThisFrame(zone);
            // the probe's frames without the columns must show the scene alone, whatever the scope
            if (!probe && ScopeProbe.probing(zone)) continue;
            if (!probe && !zone.active() || zone.columns().isEmpty() || !frustum.isVisible(zone.box())) {
                continue;
            }
            double sx = zone.x(partial);
            double sz = zone.z(partial);
            // the range the columns are rebuilt in: from far above or below they would be drawn stale
            double dy = zone.y() - camY;
            double dist = Math.sqrt((sx - camX) * (sx - camX) + dy * dy + (sz - camZ) * (sz - camZ));
            if (dist > ZoneRainState.FX_RANGE) {
                continue;
            }
            if (builder == null) {
                lightTexture.turnOnLightLayer();
                RenderSystem.disableCull();
                RenderSystem.enableBlend();
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask(depthWrite());
                RenderSystem.setShader(GameRenderer::getParticleShader);
                RenderSystem.setShaderTexture(0, RAIN);
                builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            }
            float alphaScale = probe ? 1.0F : alpha(zone) * far(dist);
            boolean full = probe || zone.scope() == RainFxScope.STREAKS;
            quads(builder, zone, sx, sz, camX, camY, camZ, ticks, partial, alphaScale, full);
        }
        if (builder == null) {
            return;
        }
        MeshData mesh = builder.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        lightTexture.turnOffLightLayer();
    }

    /** Vanilla's rule (Fabulous writes weather depth), or the pack's when it asks for rain in the depth buffer. */
    private static boolean depthWrite() {
        return Minecraft.useShaderTransparency() || ClientRenderCompatibility.shaderWeatherDepthWrite();
    }

    /** STREAKS raises each shape to its ceiling; VANILLA keeps the shape's fade, its per-column floor is in quads. */
    private static float alpha(ZoneRainState.Zone zone) {
        float intensity = zone.shape().intensity();
        if (intensity <= 0.0F) {
            return zone.shown();
        }
        float fade = zone.shown() / intensity;
        return zone.scope() == RainFxScope.STREAKS ? RainColumns.boostedAlpha(zone.shape()) * fade : fade;
    }


    /** 1 up to 48 blocks, then down to 0 at 64. */
    static float far(double dist) {
        return (float) Math.max(0.0D, Math.min(1.0D, (ZoneRainState.FX_RANGE - dist) / (ZoneRainState.FX_RANGE - FADE_START)));
    }

    private static void quads(BufferBuilder builder, ZoneRainState.Zone zone, double sx, double sz, double camX, double camY,
            double camZ, int ticks, float partial, float alphaScale, boolean full) {
        float speed = zone.shape().speed();
        float intensity = zone.shape().intensity();
        boolean probe = ScopeProbe.drawsThisFrame(zone);
        // a slanted drop column leans its top away from its landing
        float leanX = zone.dropColumn() ? (float) zone.slantX() : 0.0F;
        float leanZ = zone.dropColumn() ? (float) zone.slantZ() : 0.0F;
        for (ZoneRainState.DrawColumn c : zone.columns()) {
            if (probe && c.wall()) {
                continue;
            }
            double cx = sx + c.dx();
            double cz = sz + c.dz();
            double half = c.width() * 0.5D;
            double ax;
            double az;
            double ox = cx - camX;
            double oz = cz - camZ;
            double len = Math.sqrt(ox * ox + oz * oz);
            if (c.wall()) {
                ax = Math.cos(c.tangent()) * half;
                az = Math.sin(c.tangent()) * half;
            }
            else {
                // vanilla's rainSizeX/Z: across the line from the camera to the column
                ax = len < 1.0E-4D ? half : -oz / len * half;
                az = len < 1.0E-4D ? 0.0D : ox / len * half;
            }
            float rand = (c.hash() >>> 8) / 16777216.0F;
            float scroll = -((float) ((ticks & 131071) + (c.hash() & 0xFF)) + partial) / 32.0F * (3.0F + rand) * speed % 32.0F;
            float a = Math.min(1.0F, alphaScale * (full ? 1.0F : RainColumns.vanillaColumnAlpha(intensity, c.w())));
            float u1 = (c.width() < 1.0F ? c.width() : 1.0F) * (full ? RainColumns.streakRepeat(len) : 1.0F);
            float x0 = (float) (cx - ax - camX);
            float z0 = (float) (cz - az - camZ);
            float x1 = (float) (cx + ax - camX);
            float z1 = (float) (cz + az - camZ);
            float top = (float) (c.top() - camY);
            float bottom = (float) (c.bottom() - camY);
            float vTop = (float) c.bottom() * 0.25F + scroll;
            float vBottom = (float) c.top() * 0.25F + scroll;
            builder.addVertex(x0 + leanX, top, z0 + leanZ).setUv(0.0F, vTop).setColor(1.0F, 1.0F, 1.0F, a).setLight(c.light());
            builder.addVertex(x1 + leanX, top, z1 + leanZ).setUv(u1, vTop).setColor(1.0F, 1.0F, 1.0F, a).setLight(c.light());
            builder.addVertex(x1, bottom, z1).setUv(u1, vBottom).setColor(1.0F, 1.0F, 1.0F, a).setLight(c.light());
            builder.addVertex(x0, bottom, z0).setUv(0.0F, vBottom).setColor(1.0F, 1.0F, 1.0F, a).setLight(c.light());
        }
    }

    /** True while the hook was found not running: zones use the drip path. */
    static boolean suppressed(ClientLevel level) {
        return level.getGameTime() < suppressedUntil;
    }

    /** Each world has its own clock: a suppression measured on the last one means nothing in the next. */
    static void forget() {
        hookRan = false;
        suppressedUntil = Long.MIN_VALUE;
    }

    /** After the weather pass: zones were due and in view, yet the hook did not run (a pack's weather=false, another mod). */
    @SubscribeEvent
    public static void afterWeather(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        boolean ran = hookRan;
        hookRan = false;
        ClientLevel level = Minecraft.getInstance().level;
        if (ran || level == null || ObserverWorldRenderPolicies.suppresses(ObserverWorldRenderPolicyProvider.Pass.WEATHER)
                || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        for (ZoneRainState.Zone zone : ZoneRainState.zones()) {
            if (zone.scope() != RainFxScope.OWN && zone.active() && !zone.columns().isEmpty()
                    && event.getFrustum().isVisible(zone.box())) {
                suppressedUntil = level.getGameTime() + SUPPRESS_TICKS;
                return;
            }
        }
    }
}
