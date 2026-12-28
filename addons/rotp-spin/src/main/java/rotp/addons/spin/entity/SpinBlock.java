package rotp.addons.spin.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.spin.cholla.ChollaBlockEntity;
import rotp.addons.spin.cholla.ChollaContent;
import rotp.addons.spin.cholla.ChollaLessons;

public final class SpinBlock {
    private SpinBlock() {
    }

    public static boolean canSpin(boolean isAir, float destroySpeed, boolean fluidEmpty, boolean hasTile) {
        return !isAir && !hasTile && fluidEmpty ? destroySpeed >= 0.0F : false;
    }

    public static boolean canSpin(Level level, BlockPos pos, BlockState state) {
        var tile = level.getBlockEntity(pos);
        boolean hasTile = state.hasBlockEntity() || tile != null;
        if (state.is(ChollaContent.CACTUS.get())) {
            // A struck plant fires its volley even when removed; uprooting it then would also carry those needles away.
            if (!ChollaLessons.canThrow() || !(tile instanceof ChollaBlockEntity plant) || plant.isRemoved()
                    || plant.finishingStrike()) return false;
            hasTile = false;
        }
        return canSpin(state.isAir(), state.getDestroySpeed(level, pos), state.getFluidState().isEmpty(), hasTile);
    }
}
