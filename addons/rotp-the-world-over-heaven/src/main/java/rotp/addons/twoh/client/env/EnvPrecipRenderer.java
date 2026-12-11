package rotp.addons.twoh.client.env;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;

/**
 * The classic precipitation by place (ADDENDUM-52 section 3; the prototype's classic_precip), instead of vanilla's
 * renderSnowAndRain while a weather rule is near: vanilla's columns, geometry, textures, scrolling and light, each column
 * showing its own rule's weather (rain, snow, or none for a clear rule; at the rule's presence) or the world's (its rain
 * level, the biome's kind); a rule's columns drawn on past vanilla's square out to 32 blocks (a disc), fainter with
 * distance, taller and fading upward, and the world's own within 4 blocks outside a rule's wall, so the border reads
 * from both sides. Back to front. A thunder rule's columns are fully lit while it flashes, seen from outside it. With
 * the realistic version only the world's columns are drawn here.
 */
@OnlyIn(Dist.CLIENT)
public final class EnvPrecipRenderer {
    private static final ResourceLocation RAIN = ResourceLocation.withDefaultNamespace("textures/environment/rain.png");
    private static final ResourceLocation SNOW = ResourceLocation.withDefaultNamespace("textures/environment/snow.png");

    /** One column to draw: where, rain or snow, its level, near (vanilla's square) or far, flashing, its distance. */
    record Column(int x, int z, boolean snow, float level, boolean near, boolean flash, float dist) {}

    private EnvPrecipRenderer() {}

    /** Draws the precipitation when a weather rule is near (true: vanilla's is not drawn). */
    public static boolean render(ClientLevel level, int ticks, LightTexture lightTexture, float partial, double camX,
                                 double camY, double camZ) {
        if (!EnvClient.precipitationNear(camX, camZ)) {
            return false;
        }
        boolean worldCustom = level.effects().renderSnowAndRain(level, ticks, partial, lightTexture, camX, camY, camZ);
        float worldRain = worldCustom ? 0.0F : EnvClient.world(level, partial).rain();
        int l = Minecraft.useFancyGraphics() ? 10 : 5;
        List<Column> cols = columns(level, camX, camY, camZ, l, worldRain, partial);
        if (cols.isEmpty()) {
            return true;
        }
        cols.sort((a, b) -> Float.compare(b.dist(), a.dist()));
        draw(level, ticks, lightTexture, partial, camX, camY, camZ, l, cols);
        return true;
    }

    static List<Column> columns(ClientLevel level, double camX, double camY, double camZ, int l, float worldRain,
                                float partial) {
        int i = Mth.floor(camX);
        int k = Mth.floor(camZ);
        long now = level.getGameTime();
        EnvZone mine = EnvClient.blend().target(EnvZone.Kind.WEATHER);
        // the realistic version draws the rules' own rain and snow (RealEnv); the world's stays vanilla's
        boolean real = RealFx.draws(RealFx.Item.ENV);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        List<Column> out = new ArrayList<>();
        EnvLook.columns(i, k, l, camX, camZ, (x, z) -> EnvClient.column(x, z) != null, EnvClient::nearWall, (x, z, near) -> {
            if (x == i && z == k) {
                return;
            }
            double dx = x + 0.5 - camX;
            double dz = z + 0.5 - camZ;
            float dist = (float) Math.sqrt(dx * dx + dz * dz);
            EnvClient.Tracked t = EnvClient.column(x, z);
            if (t != null) {
                EnvZone.Precip p = t.zone().weather().precip;
                if (p != null && !real) {
                    boolean flash = !t.zone().equals(mine) && EnvClient.flashing(t.zone(), now);
                    out.add(new Column(x, z, p == EnvZone.Precip.SNOW, t.presence(partial), near, flash, dist));
                }
                return;
            }
            if (worldRain <= 0.0F) {
                return;
            }
            pos.set(x, camY, z);
            Biome biome = level.getBiome(pos).value();
            if (!biome.hasPrecipitation()) {
                return;
            }
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            pos.set(x, Math.max(Mth.floor(camY) - l, ground), z);
            Biome.Precipitation p = biome.getPrecipitationAt(pos);
            if (p != Biome.Precipitation.NONE) {
                out.add(new Column(x, z, p == Biome.Precipitation.SNOW, worldRain, near, false, dist));
            }
        });
        return out;
    }

    private static void draw(ClientLevel level, int ticks, LightTexture lightTexture, float partial, double camX, double camY,
                             double camZ, int l, List<Column> cols) {
        lightTexture.turnOnLightLayer();
        int i = Mth.floor(camX);
        int j = Mth.floor(camY);
        int k = Mth.floor(camZ);
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = null;
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        RenderSystem.setShader(GameRenderer::getParticleShader);
        int bound = -1;
        float f1 = ticks + partial;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Column c : cols) {
            int x = c.x();
            int z = c.z();
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            int j2 = Math.max(j - l, ground);
            int k2 = Math.max(j + l, ground);
            if (!c.near()) {
                k2 = Math.max(EnvLook.farTop(j, l, c.dist()), ground);
            }
            if (j2 == k2) {
                continue;
            }
            int l2 = Math.max(ground, j);
            int ox = x - i;
            int oz = z - k;
            float len = Mth.sqrt(ox * ox + oz * oz);
            double d0 = -oz / len * 0.5;
            double d1 = ox / len * 0.5;
            RandomSource random = RandomSource.create(x * x * 3121 + x * 45238971 ^ z * z * 418711 + z * 13761);
            int want = c.snow() ? 1 : 0;
            if (bound != want) {
                if (bound >= 0) {
                    BufferUploader.drawWithShader(buffer.buildOrThrow());
                }
                bound = want;
                RenderSystem.setShaderTexture(0, c.snow() ? SNOW : RAIN);
                buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            }
            pos.set(x, l2, z);
            int light = c.flash() ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(level, pos);
            float alpha;
            float top;
            if (c.near()) {
                alpha = c.snow() ? EnvLook.nearSnow(c.dist(), l, c.level()) : EnvLook.nearRain(c.dist(), l, c.level());
                top = alpha;
            } else {
                alpha = EnvLook.far(c.snow(), c.dist(), l, c.level());
                top = 0.0F;
            }
            float u0;
            float u1;
            float vTop;
            float vBottom;
            int uv2u;
            int uv2v;
            if (!c.snow()) {
                int i3 = ticks & 131071;
                int j3 = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 & 0xFF;
                float f2 = 3.0F + random.nextFloat();
                float f3 = -((float) (i3 + j3) + partial) / 32.0F * f2;
                float f4 = f3 % 32.0F;
                u0 = 0.0F;
                u1 = 1.0F;
                vTop = j2 * 0.25F + f4;
                vBottom = k2 * 0.25F + f4;
                uv2u = light & 65535;
                uv2v = light >> 16 & 65535;
            } else {
                float f8 = -((float) (ticks & 511) + partial) / 512.0F;
                float f9 = (float) (random.nextDouble() + f1 * 0.01 * (float) random.nextGaussian());
                float f10 = (float) (random.nextDouble() + (double) (f1 * (float) random.nextGaussian()) * 0.001);
                u0 = f9;
                u1 = 1.0F + f9;
                vTop = j2 * 0.25F + f8 + f10;
                vBottom = k2 * 0.25F + f8 + f10;
                uv2u = ((light & 65535) * 3 + 240) / 4;
                uv2v = ((light >> 16 & 65535) * 3 + 240) / 4;
            }
            float xa = (float) (x - camX - d0 + 0.5);
            float za = (float) (z - camZ - d1 + 0.5);
            float xb = (float) (x - camX + d0 + 0.5);
            float zb = (float) (z - camZ + d1 + 0.5);
            float yt = (float) (k2 - camY);
            float yb = (float) (j2 - camY);
            buffer.addVertex(xa, yt, za).setUv(u0, vTop).setColor(1.0F, 1.0F, 1.0F, top).setUv2(uv2u, uv2v);
            buffer.addVertex(xb, yt, zb).setUv(u1, vTop).setColor(1.0F, 1.0F, 1.0F, top).setUv2(uv2u, uv2v);
            buffer.addVertex(xb, yb, zb).setUv(u1, vBottom).setColor(1.0F, 1.0F, 1.0F, alpha).setUv2(uv2u, uv2v);
            buffer.addVertex(xa, yb, za).setUv(u0, vBottom).setColor(1.0F, 1.0F, 1.0F, alpha).setUv2(uv2u, uv2v);
        }
        if (bound >= 0) {
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        }
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        lightTexture.turnOffLightLayer();
    }
}
