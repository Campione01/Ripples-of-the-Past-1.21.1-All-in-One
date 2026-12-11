package rotp.addons.twoh.overwrite.race;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.stand.ZeroingEvent;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class RacePhaseTwoEvents {
    private RacePhaseTwoEvents() {}

    public static void register() {
        RaceArchives.registerForHistory();
        RaceWeaknesses.registerForHistory();
        RaceVanillaWeaknesses.register();
    }

    @SubscribeEvent
    public static void onZeroing(ZeroingEvent event) {
        var user = event.getUser();
        if (event.isAutomatic() || !user.isAlive() || user.level() != event.getLevel()
                || StandOverwrites.isZeroingSealed(user)) return;
        restoreOwnedWrites(user, event.getLevel());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClone(PlayerEvent.Clone event) {
        LivingEntity player = event.getEntity();
        if (!event.isWasDeath() || !(player.level() instanceof ServerLevel level) || RaceRewindSlots.inProgress(level.getServer())
                || !TwohConfig.value(TwohConfig.OVERWRITE_ENDS_ON_DEATH)) return;
        restoreOwnedWrites(player, level);
    }

    private static void restoreOwnedWrites(LivingEntity target, ServerLevel level) {
        // The current racial training is still present before the original slot is put back.
        for (Operation operation : Operation.values()) {
            RaceRecords.find(target, operation).ifPresent(row -> RaceOverwrites.endRecord(target, operation, row));
        }
        RaceWeaknesses.restoreSystem(target, level);
        RaceChange.restoreSystem(target);
    }
}
