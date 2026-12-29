package rotp.addons.twoh.worldrules;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LightEngine;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment.Weather;
import rotp.core.api.world.FinishedChunks;

public final class WorldRuleDaylightHooks {
    private WorldRuleDaylightHooks() {}

    public static boolean sleepDaytime(Player player, BlockPos bed, boolean vanilla) {
        if (!(player.level() instanceof ServerLevel level)) return vanilla;
        Long time = WorldRuleEnvironment.localTime(level, bed, player);
        return time == null ? vanilla : isDay(skyDarken(level, time, WorldRuleEnvironment.weather(level, bed, player)));
    }

    public static boolean isDay(int skyDarken) {
        return skyDarken < 4;
    }

    public static int skyDarken(Level level, long time, @Nullable Weather weather) {
        // Apply the vanilla celestial curve to the explicit time, including in a fixed-time dimension.
        double fraction = Mth.frac(Math.floorMod(time, 24000L) / 24000.0 - 0.25);
        double eased = 0.5 - Math.cos(fraction * Math.PI) / 2.0;
        float angle = (float) (fraction * 2.0 + eased) / 3.0F;
        double daylight = 0.5 + 2.0 * Mth.clamp((double) Mth.cos(angle * (float) (Math.PI * 2)), -0.25, 0.25);
        float rain = weather == null ? level.getRainLevel(1.0F) : weather.isRain() ? 1.0F : 0.0F;
        float thunder = weather == null ? level.getThunderLevel(1.0F) : weather == Weather.THUNDER ? 1.0F : 0.0F;
        return (int) ((1.0 - daylight * (1.0 - rain * 5.0F / 16.0) * (1.0 - thunder * 5.0F / 16.0)) * 11.0);
    }

    public static float sunburnBrightness(LivingEntity entity, int skyDarken, float vanilla) {
        Level level = entity.level();
        ServerLevel server = level instanceof ServerLevel local && hasVirtualSun(local) ? local : null;
        if (server == null && skyDarken == level.getSkyDarken()) return vanilla;
        if (!FinishedChunks.isReady(level, entity.blockPosition())) return 0.0F;
        BlockPos eye = BlockPos.containing(entity.getX(), entity.getEyeY(), entity.getZ());
        int raw = level.getMaxLocalRawBrightness(eye, skyDarken);
        if (server != null && hasOpenSunburnColumn(server, eye)) {
            raw = Math.max(raw, 15 - skyDarken);
        }
        float light = raw / 15.0F;
        float brightness = light / (4.0F - 3.0F * light);
        return Mth.lerp(level.dimensionType().ambientLight(), brightness, 1.0F);
    }

    public static boolean hasVirtualSun(ServerLevel level) {
        return hasRealmSky(level) && !level.dimensionType().hasSkyLight();
    }

    public static boolean hasRealmSky(ServerLevel level) {
        return level.dimension().equals(TwohRealm.DIMENSION) && !level.dimensionType().hasCeiling();
    }

    public static boolean hasOpenSunburnColumn(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        if (chunk == null || pos.getY() < level.getMinBuildHeight()) return false;
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
        if (pos.getY() > top) return true;

        // Apply vanilla vertical sky occlusion, including transparent blocks, to this loaded column.
        var lowerPos = new BlockPos.MutableBlockPos(pos.getX(), top, pos.getZ());
        var upperPos = new BlockPos.MutableBlockPos(pos.getX(), top + 1, pos.getZ());
        var upper = chunk.getBlockState(upperPos);
        for (int y = top; y >= pos.getY(); y--) {
            var lower = chunk.getBlockState(lowerPos);
            if (LightEngine.getLightBlockInto(chunk, upper, upperPos, lower, lowerPos,
                    Direction.DOWN, lower.getLightBlock(chunk, lowerPos)) > 0) return false;
            upper = lower;
            upperPos.setY(y);
            lowerPos.setY(y - 1);
        }
        return true;
    }
}
