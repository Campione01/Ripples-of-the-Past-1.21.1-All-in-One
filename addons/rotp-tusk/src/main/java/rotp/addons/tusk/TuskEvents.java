package rotp.addons.tusk;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.tusk.ability.Act4Nails;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.stand.TuskActStats;
import rotp.addons.tusk.stand.TuskLegacyMigration;
import rotp.addons.tusk.state.TuskEvolutionLedger;
import rotp.addons.tusk.state.TuskOpenSpaceLeaseData;
import rotp.addons.tusk.state.TuskStateSync;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.subsystems.timestop.TimeStopState;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class TuskEvents {
    private TuskEvents() {}

    @SubscribeEvent
    public static void loadEvolutionLedger(ServerStartedEvent event) {
        TuskEvolutionLedger.open(event.getServer());
    }

    @SubscribeEvent
    public static void playerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player instanceof ServerPlayer serverPlayer) {
            TuskLegacyMigration.migrate(serverPlayer);
            TuskActStats.apply(serverPlayer);
        }
        if (TuskAddon.isTuskUser(player) || player.hasData(TuskAddon.TUSK_STATE)) {
            var state = TuskAddon.state(player);
            state.evolution().refresh();
            state.tick();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tickServerSpin(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (!player.hasData(TuskAddon.TUSK_STATE)) {
                continue;
            }
            var stand = Act4Nails.stand(player);
            if (stand != null) {
                stand.expireNailRide(player);
            }
            if (TimeStopState.shouldFreezeOnServer(player)) {
                TuskGoldenSpin.tick(player);
            }
        }
    }

    @SubscribeEvent
    public static void restoreOpenSpace(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            var left = TuskOpenSpaceLeaseData.saved(level);
            if (left != null) {
                left.tick(level);
            }
        }
    }

    @SubscribeEvent
    public static void rewindOpenSpace(RewindAppliedEvent event) {
        var left = TuskOpenSpaceLeaseData.saved(event.getLevel());
        if (left != null) {
            left.rewound(event.getLevel(), event.getRewindPoint(), event.getRegion());
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TuskLegacyMigration.migrate(player);
            TuskActStats.apply(player);
            if (TuskAddon.isTuskUser(player)) {
                var state = TuskAddon.state(player);
                state.evolution().markLegacyOnLogin();
                state.evolution().refresh();
                state.capNailCooldowns();
            }
            TuskStateSync.send(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void clone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TuskActStats.apply(player);
        }
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TuskStateSync.send(player);
        }
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer
                && event.getTarget() instanceof Player subject && TuskAddon.isTuskUser(subject)) {
            TuskStateSync.sendTo(viewer, subject);
        }
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TuskStateSync.send(player);
        }
    }
}
