package rotp.addons.twoh.client.env;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.client.ParticleStatus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The rain's splashes and sound by place (ADDENDUM-52 section 3), instead of vanilla's tickRain while a weather rule is
 * near: vanilla's sampling around the camera, a splash only where the column rains (a rain or thunder rule's columns at
 * its presence, the world's where it rains), and vanilla's rain sound from the last splash.
 */
@OnlyIn(Dist.CLIENT)
public final class EnvRainTicker {
    private static int rainSoundTime;

    private EnvRainTicker() {}

    /** True when it handled the tick (vanilla's is not run). */
    public static boolean tick(ClientLevel level, int ticks, Camera camera) {
        if (!EnvClient.precipitationNear(camera.getPosition().x, camera.getPosition().z)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean worldCustom = level.effects().tickRain(level, ticks, camera);
        float worldRain = worldCustom ? 0.0F : EnvClient.world(level, 1.0F).rain();
        float most = worldRain;
        for (EnvClient.Tracked t : EnvClient.of(EnvZone.Kind.WEATHER)) {
            if (t.zone().weather().precip == EnvZone.Precip.RAIN
                    && t.zone().depthIn(camera.getPosition().x, camera.getPosition().z) > -11.0) {
                most = Math.max(most, t.presence(1.0F));
            }
        }
        float f = most / (Minecraft.useFancyGraphics() ? 1.0F : 2.0F);
        if (f <= 0.0F) {
            return true;
        }
        RandomSource random = RandomSource.create((long) ticks * 312987231L);
        BlockPos at = BlockPos.containing(camera.getPosition());
        BlockPos last = null;
        ParticleStatus status = mc.options.particles().get();
        int n = (int) (100.0F * f * f) / (status == ParticleStatus.DECREASED ? 2 : 1);
        for (int s = 0; s < n; s++) {
            int dx = random.nextInt(21) - 10;
            int dz = random.nextInt(21) - 10;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at.offset(dx, 0, dz));
            if (top.getY() <= level.getMinBuildHeight() || top.getY() > at.getY() + 10 || top.getY() < at.getY() - 10) {
                continue;
            }
            float here = rainHere(level, top, worldRain);
            if (here <= 0.0F || random.nextFloat() * most >= here) {
                continue;
            }
            last = top.below();
            if (status == ParticleStatus.MINIMAL) {
                break;
            }
            double u = random.nextDouble();
            double v = random.nextDouble();
            BlockState state = level.getBlockState(last);
            FluidState fluid = level.getFluidState(last);
            VoxelShape shape = state.getCollisionShape(level, last);
            double y = Math.max(shape.max(Direction.Axis.Y, u, v), fluid.getHeight(level, last));
            ParticleOptions kind = !fluid.is(FluidTags.LAVA) && !state.is(Blocks.MAGMA_BLOCK) && !CampfireBlock.isLitCampfire(state)
                    ? ParticleTypes.RAIN : ParticleTypes.SMOKE;
            level.addParticle(kind, last.getX() + u, last.getY() + y, last.getZ() + v, 0.0, 0.0, 0.0);
        }
        if (last != null && random.nextInt(3) < rainSoundTime++) {
            rainSoundTime = 0;
            if (last.getY() > at.getY() + 1
                    && level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at).getY() > Mth.floor((float) at.getY())) {
                level.playLocalSound(last, SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.WEATHER, 0.1F, 0.5F, false);
            } else {
                level.playLocalSound(last, SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, 0.2F, 1.0F, false);
            }
        }
        return true;
    }

    /** The rain on this column's top (0: none): its rule's, or the world's where its biome rains. */
    private static float rainHere(ClientLevel level, BlockPos top, float worldRain) {
        EnvClient.Tracked t = EnvClient.column(top.getX(), top.getZ());
        if (t != null) {
            return t.zone().weather().precip == EnvZone.Precip.RAIN ? t.presence(1.0F) : 0.0F;
        }
        if (worldRain <= 0.0F) {
            return 0.0F;
        }
        Biome biome = level.getBiome(top).value();
        return biome.getPrecipitationAt(top) == Biome.Precipitation.RAIN ? worldRain : 0.0F;
    }
}
