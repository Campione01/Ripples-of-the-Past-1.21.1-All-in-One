package rotp.addons.twoh;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

/** Lets NeoForge inspect the planned result while the source and its block entity are still live. */
public final class TwohBlockPlaceProbe {
    private static final ThreadLocal<Placement> ACTIVE = new ThreadLocal<>();

    private TwohBlockPlaceProbe() {}

    /**
     * Whether nobody who guards this place objects to the actor's putting that block there; nothing is put there. Server side.
     *
     * @param face the side of the block beside it that it would be put against
     */
    public static boolean allows(LivingEntity actor, BlockPos pos, BlockState result, Direction face) {
        var level = (ServerLevel) actor.level();
        var snapshot = BlockSnapshot.create(level.dimension(), level, pos);
        Placement previous = ACTIVE.get();
        ACTIVE.set(new Placement(snapshot, result, previous));
        try {
            return snapshot.getCurrentState() == result && !EventHooks.onBlockPlace(actor, snapshot, face);
        } finally {
            if (previous == null) {
                ACTIVE.remove();
            } else {
                ACTIVE.set(previous);
            }
        }
    }

    /** The mixin looks up only the snapshots used by currently dispatched form probes on this thread. */
    public static @Nullable BlockState prospectiveState(BlockSnapshot snapshot) {
        for (Placement placement = ACTIVE.get(); placement != null; placement = placement.previous()) {
            if (placement.snapshot() == snapshot) {
                return placement.result();
            }
        }
        return null;
    }

    private record Placement(BlockSnapshot snapshot, BlockState result, @Nullable Placement previous) {}
}
