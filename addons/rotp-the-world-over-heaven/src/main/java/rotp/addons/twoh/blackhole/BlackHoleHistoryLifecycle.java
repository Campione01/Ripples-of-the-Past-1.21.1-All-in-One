package rotp.addons.twoh.blackhole;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;

/**
 * What a turn back of time does to an open black hole: that of anybody else nothing, this Stand's own rewind of a place
 * ends the holes that reach into it. The zeroing of a return to zero comes by an event of its own.
 */
final class BlackHoleHistoryLifecycle {
    private BlackHoleHistoryLifecycle() {}

    static void register(Supplier<List<BlackHoleRuntime.ActiveHole>> holes, Consumer<BlackHoleRuntime.ActiveHole> end) {
        TimeImmunities.register(TheWorldOverHeavenAddon.id("black_hole"), (entity, question, point) ->
                question == TimeImmunities.Question.EXEMPT_FROM_REWIND && entity instanceof BlackHoleEntity
                        && TwohConfig.timeImmunity());
        NeoForge.EVENT_BUS.addListener((RewindAppliedEvent event) -> {
            if (!event.getSource().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID)) {
                return;
            }
            for (var state : holes.get()) {
                double diameter = state.range() * 2;
                if (state.level == event.getLevel() && event.getRegion().intersects(
                        AABB.ofSize(state.hole.position(), diameter, diameter, diameter))) {
                    end.accept(state);
                }
            }
        });
    }
}
