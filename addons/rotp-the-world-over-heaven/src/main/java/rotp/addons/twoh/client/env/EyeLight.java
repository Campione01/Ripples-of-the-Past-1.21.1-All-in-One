package rotp.addons.twoh.client.env;

import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import rotp.core.client.NightVisionView;

/**
 * The light-map inputs of this frame read from the game, as LightTexture reads them: the level's sky darkening and
 * flash, the dimension's ambient light and its own adjustment, the local player's Darkness, night vision and the
 * conduit's water vision, the boss fog and the brightness setting. {@link #at} gives the cell at a point (the screen
 * dark fog lights its smoke with the cell at the eye).
 */
@OnlyIn(Dist.CLIENT)
public final class EyeLight {
    private EyeLight() {}

    /** Darkness's two terms (LightTexture.getDarknessGamma and calculateDarknessScale, both x darknessEffectScale). */
    public static float[] darkness(LocalPlayer player, float partial, float setting) {
        MobEffectInstance d = player.getEffect(MobEffects.DARKNESS);
        float gamma = d == null ? 0.0F : d.getBlendFactor(player, partial) * setting;
        float pulse = Math.max(0.0F, (float) Math.cos((player.tickCount - partial) * Math.PI * 0.025) * 0.45F * gamma) * setting;
        return new float[] {gamma, pulse};
    }

    public static LightmapCell.Inputs inputs(Minecraft mc, ClientLevel level, LocalPlayer player, float partial) {
        float setting = mc.options.darknessEffectScale().get().floatValue();
        float[] dark = darkness(player, partial, setting);
        float nv;
        if (player.hasEffect(MobEffects.NIGHT_VISION) || NightVisionView.seesInTheDark(player)) {
            nv = GameRenderer.getNightVisionScale(player, partial);
        } else {
            float water = player.getWaterVision();
            nv = water > 0.0F && player.hasEffect(MobEffects.CONDUIT_POWER) ? water : 0.0F;
        }
        LightmapCell.Adjust adjust = (skyDarken, flicker, skyBrightness, blockLevel, skyLevel, rgb) -> {
            Vector3f v = new Vector3f(rgb[0], rgb[1], rgb[2]);
            level.effects().adjustLightmapColors(level, partial, skyDarken, flicker, skyBrightness, blockLevel, skyLevel, v);
            rgb[0] = v.x();
            rgb[1] = v.y();
            rgb[2] = v.z();
        };
        return new LightmapCell.Inputs(level.getSkyDarken(1.0F), level.getSkyFlashTime() > 0,
                level.dimensionType().ambientLight(), 0.0F, dark[0], dark[1], nv, level.effects().forceBrightLightmap(),
                mc.gameRenderer.getDarkenWorldAmount(partial), mc.options.gamma().get().floatValue(), adjust);
    }

    /** The light-map colour at a world point (its block's raw sky and block light). */
    public static float[] at(Minecraft mc, ClientLevel level, LocalPlayer player, Vec3 point, float partial) {
        BlockPos pos = BlockPos.containing(point);
        int sky = level.getBrightness(LightLayer.SKY, pos);
        int block = level.getBrightness(LightLayer.BLOCK, pos);
        return LightmapCell.cell(inputs(mc, level, player, partial), sky, block, new float[3]);
    }
}
