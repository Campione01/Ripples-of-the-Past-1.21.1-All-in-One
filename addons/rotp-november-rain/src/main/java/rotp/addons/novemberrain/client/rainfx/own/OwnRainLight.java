package rotp.addons.novemberrain.client.rainfx.own;

import org.joml.Vector3f;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;

/**
 * The sky's light at a zone for the own rain's shading: the sun's direction from the celestial angle (the moon's at
 * night, kept a little above the horizon), the sun's and the sky's colours between day and night by the sky's darkening,
 * scaled by the sky light there, plus warm block light. Linear values.
 */
final class OwnRainLight {
    private static final Vector3f DAY_SUN = new Vector3f(1.55F, 1.45F, 1.25F);
    private static final Vector3f DAY_SKY = new Vector3f(0.30F, 0.36F, 0.46F);
    private static final Vector3f NIGHT_SUN = new Vector3f(0.06F, 0.07F, 0.11F);
    private static final Vector3f NIGHT_SKY = new Vector3f(0.035F, 0.04F, 0.07F);
    private static final Vector3f BLOCK_LIGHT = new Vector3f(0.30F, 0.24F, 0.16F);

    /** Toward the light, the light's colour, the sky's ambient. */
    record Sky(Vector3f sunDir, Vector3f sun, Vector3f ambient) {}

    private OwnRainLight() {}

    static Sky at(ClientLevel level, double x, double y, double z, float partial) {
        double angle = level.getTimeOfDay(partial) * Math.PI * 2.0D;
        Vector3f dir = new Vector3f((float) -Math.sin(angle), (float) Math.cos(angle), 0.0F);
        if (dir.y < 0.0F) {
            dir.negate();
        }
        dir.y = Math.max(dir.y, 0.15F);
        dir.normalize();
        float day = Mth.clamp((level.getSkyDarken(partial) - 0.2F) / 0.8F, 0.0F, 1.0F);
        BlockPos at = BlockPos.containing(x, y, z);
        float sky = level.getBrightness(LightLayer.SKY, at) / 15.0F;
        float block = level.getBrightness(LightLayer.BLOCK, at) / 15.0F;
        Vector3f sun = new Vector3f(NIGHT_SUN).lerp(DAY_SUN, day).mul(sky);
        Vector3f ambient = new Vector3f(NIGHT_SKY).lerp(DAY_SKY, day).mul(0.35F + 0.65F * sky)
                .add(new Vector3f(BLOCK_LIGHT).mul(block * block));
        return new Sky(dir, sun, ambient);
    }
}
