package rotp.addons.twoh.client.realm;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.env.EnvHeaven;

/**
 * The realm's dimension effects, {@code rotp_twoh:heaven} (REALM-FX.md 4.3.4, 7): no clouds, no weather, a deep violet
 * fog colour, and the light tinted cold violet with warm highlights, brightening with the endings. The sky itself is the
 * core sky registry's ({@link HeavenSkyRenderer}); this type has none of its own, so nothing vanilla shows when the
 * registry is not asked.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenRealmEffects extends DimensionSpecialEffects {
    private static final Vec3 FOG = new Vec3(0.075, 0.043, 0.125);
    private static float lightBoost;

    HeavenRealmEffects() {
        super(Float.NaN, false, SkyType.NONE, false, false);
    }

    /** Once a frame: how much the endings light everyone up. */
    static void setLightBoost(float boost) {
        lightBoost = boost;
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
        return FOG;
    }

    @Override
    public boolean isFoggyAt(int x, int z) {
        return false;
    }

    @Override
    public float[] getSunriseColor(float timeOfDay, float partialTicks) {
        return null;
    }

    @Override
    public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poseStack,
                                double camX, double camY, double camZ, Matrix4f modelViewMatrix,
                                Matrix4f projectionMatrix) {
        return true;
    }

    @Override
    public boolean renderSnowAndRain(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture, double camX,
                                     double camY, double camZ) {
        return true;
    }

    @Override
    public boolean tickRain(ClientLevel level, int ticks, Camera camera) {
        return true;
    }

    @Override
    public void adjustLightmapColors(ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker,
                                     float skyLight, int pixelX, int pixelY, Vector3f colors) {
        // cold violet in the shade, the warm floor light kept in the highlights
        float lum = (colors.x() + colors.y() + colors.z()) / 3.0F;
        float warm = HeavenRealmTimeline.smooth((lum - 0.45F) / 0.5F);
        float r = colors.x() * (0.90F + 0.10F * warm);
        float g = colors.y() * (0.86F + 0.10F * warm);
        float b = colors.z() * (1.0F - 0.06F * warm);
        // the night lit toward starlight in a Heaven's arena, decided by place and local time alone (sky light or not)
        float night = EnvHeaven.night();
        if (night > 0.0F) {
            float[] rgb = {r, g, b};
            EnvHeaven.nightLift(night, level.dimensionType().ambientLight(), pixelY, rgb);
            r = rgb[0];
            g = rgb[1];
            b = rgb[2];
        }
        float boost = lightBoost;
        if (boost > 0.0F) {
            r += (1.0F - r) * 0.65F * boost;
            g += (0.97F - g) * 0.65F * boost;
            b += (0.92F - b) * 0.65F * boost;
        }
        colors.set(Math.min(r, 1.0F), Math.min(g, 1.0F), Math.min(b, 1.0F));
    }
}
