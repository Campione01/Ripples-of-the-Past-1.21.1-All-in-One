package rotp.addons.catchtherainbow.util;

import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.interplay.InterplayConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

public final class RainExposure {
    private static final double[][] HORIZONTAL_SAMPLES = {
        {0.0D, 0.0D},
        {0.45D, 0.0D},
        {-0.45D, 0.0D},
        {0.0D, 0.45D},
        {0.0D, -0.45D}
    };

    private RainExposure() {}

    public static boolean isExposedToRain(Entity entity) {
        if (entity == null || entity.level() == null) {
            return false;
        }
        // Local showers do not change the weather. The vanilla shoulder samples
        // below must not extend a narrow field into a neighbouring block.
        if (InterplayConfig.enabled("catch_rain_field")
                && Interplay.fieldAt(entity.level(), entity.blockPosition(), Element.WATER)) {
            return true;
        }
        if (!entity.level().isRaining()) {
            return false;
        }

        AABB bounds = entity.getBoundingBox();
        int topY = Mth.floor(bounds.maxY + 0.25D);
        BlockPos.MutableBlockPos sample =
                new BlockPos.MutableBlockPos();
        for (double[] offset : HORIZONTAL_SAMPLES) {
            sample.set(
                    Mth.floor(entity.getX() + offset[0]),
                    topY,
                    Mth.floor(entity.getZ() + offset[1]));
            if (isRainingAt(entity.level(), sample)) {
                return true;
            }
        }

        sample.set(
                Mth.floor(entity.getX()),
                Mth.floor(bounds.minY),
                Mth.floor(entity.getZ()));
        return isRainingAt(entity.level(), sample);
    }

    private static boolean isRainingAt(Level level, BlockPos sample) {
        return (!(level instanceof ServerLevel server)
                || server.getChunkSource().getChunkNow(sample.getX() >> 4, sample.getZ() >> 4) != null)
                && level.isRainingAt(sample);
    }
}
