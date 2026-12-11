package rotp.addons.twoh.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import rotp.addons.twoh.TwohConfig;
import rotp.core.util.functions.JojoModUtil;

/** The break permission check shared by silent erasures. */
public final class EraseProbe {
    public enum Mode { BREAK_EVENT, PERMISSION_ONLY }

    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

    private EraseProbe() {}

    public static boolean isProbing() {
        return Boolean.TRUE.equals(ACTIVE.get());
    }

    public static boolean allows(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer actor) {
        if (!canDestroy(level, pos, state, actor)) {
            return false;
        }
        return TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE) == Mode.PERMISSION_ONLY
                || postBreakEvent(level, pos, state, actor);
    }

    public static boolean allowsWithBreakEvent(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer actor) {
        return canDestroy(level, pos, state, actor) && postBreakEvent(level, pos, state, actor);
    }

    private static boolean canDestroy(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer actor) {
        return actor.mayBuild() && JojoModUtil.canEntityDestroy(level, pos, state, actor);
    }

    private static boolean postBreakEvent(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer actor) {
        boolean alreadyProbing = isProbing();
        ACTIVE.set(true);
        try {
            return !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, actor)).isCanceled();
        }
        finally {
            if (!alreadyProbing) {
                ACTIVE.remove();
            }
        }
    }
}
