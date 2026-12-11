package rotp.addons.twoh.client.canonfx.real;

import org.joml.Vector3f;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.realm.HeavenRealm;

/**
 * The sky's light where an effect is (CANON-FX.md 12.3): the sun's direction from the celestial angle (the moon's at
 * night), its light and the sky's ambient between the prototype's day and night by the sky's darkening (weather
 * included), scaled by the sky light at the effect, a little warm light from block light, and the realm's own light in
 * Heaven. Linear values, as the shaders take them.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxLight {
    /** The prototype's day and night (realfx.DAY_SKY, NIGHT_SKY) and the realm's (blackhole_mock.REALM_ENV). */
    public static final Sky DAY = new Sky(new Vector3f(0.35F, 0.85F, 0.4F).normalize(), new Vector3f(1.55F, 1.45F, 1.25F),
            new Vector3f(0.30F, 0.36F, 0.46F));
    public static final Sky NIGHT = new Sky(new Vector3f(-0.3F, 0.8F, 0.3F).normalize(), new Vector3f(0.06F, 0.07F, 0.11F),
            new Vector3f(0.035F, 0.04F, 0.07F));
    public static final Sky REALM = new Sky(new Vector3f(0.3F, 0.8F, 0.5F).normalize(), new Vector3f(0.42F, 0.40F, 0.40F),
            new Vector3f(0.50F, 0.45F, 0.58F));
    private static final Vector3f BLOCK_LIGHT = new Vector3f(0.30F, 0.24F, 0.16F);

    /** Toward the light, the light's colour, the sky's ambient (linear). */
    public record Sky(Vector3f sunDir, Vector3f sun, Vector3f ambient) {}

    private RealFxLight() {}

    public static Sky at(ClientLevel level, Vec3 pos, float partial) {
        if (HeavenRealm.isRealm(level)) {
            return REALM;
        }
        double angle = level.getTimeOfDay(partial) * Math.PI * 2.0;
        Vector3f dir = new Vector3f((float) -Math.sin(angle), (float) Math.cos(angle), 0.0F);
        if (dir.y < 0.0F) {
            dir.negate();
        }
        // keep the light a little above the horizon so it never grazes along the ground
        dir.y = Math.max(dir.y, 0.15F);
        dir.normalize();
        float day = Mth.clamp((level.getSkyDarken(partial) - 0.2F) / 0.8F, 0.0F, 1.0F);
        BlockPos at = BlockPos.containing(pos);
        float sky = level.getBrightness(LightLayer.SKY, at) / 15.0F;
        float block = level.getBrightness(LightLayer.BLOCK, at) / 15.0F;
        Vector3f sun = new Vector3f(NIGHT.sun()).lerp(DAY.sun(), day).mul(sky);
        Vector3f ambient = new Vector3f(NIGHT.ambient()).lerp(DAY.ambient(), day).mul(0.35F + 0.65F * sky)
                .add(new Vector3f(BLOCK_LIGHT).mul(block * block));
        return new Sky(dir, sun, ambient);
    }
}
