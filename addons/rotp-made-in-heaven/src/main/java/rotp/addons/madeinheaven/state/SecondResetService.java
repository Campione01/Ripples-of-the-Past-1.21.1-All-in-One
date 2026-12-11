package rotp.addons.madeinheaven.state;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.api.UniverseEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The user's death before T0 (owner, rounds 1 and 4): the date stops where the catch-up had brought it, every
 * vision is void, the user loses his Stand entirely, the dead are reborn, and there is no further new universe (the
 * epoch stays). The archive is kept for administrators.
 */
public final class SecondResetService {
    static final StandPowerTransitions.TransitionContext TRANSITION =
            new StandPowerTransitions.TransitionContext(MadeInHeavenAddon.id("second_reset"), null);

    private SecondResetService() {}

    static void apply(MinecraftServer server, UniverseSavedData data, @Nullable ServerPlayer owner) {
        UUID ownerUuid = data.ownerUuid();
        data.secondReset();
        CatchUpService.endSession(server);
        data.startCinematic(CinematicKind.SECOND_RESET, server.overworld().getGameTime());
        ServerPlayer user = owner != null ? owner
                : ownerUuid != null ? server.getPlayerList().getPlayer(ownerUuid) : null;
        if (user != null) {
            stripStand(user, data);
        }
        RebirthService.rebirthDue(server, data);
        data.keepArchive();
        UniverseHistoryBarrier.mark(server, UniverseHistoryBarrier.Point.SECOND_RESET);
        UniverseResetService.announce(server, Component.translatable("rotp_mih.universe.second_reset"));
        UniverseResetService.syncAll(server);
        NeoForge.EVENT_BUS.post(new UniverseEvent.CinematicStarted(server, CinematicKind.SECOND_RESET,
                data.cinematicStart()));
        if (ownerUuid != null) {
            NeoForge.EVENT_BUS.post(new UniverseEvent.SecondReset(server, ownerUuid));
        }
    }

    /** The user loses his Stand with all its progress; a respawn or a login checks again. */
    static void stripStand(ServerPlayer user, UniverseSavedData data) {
        UniversePlayerData universe = UniversePlayerData.of(user);
        boolean exempt = data.stage() == UniverseStage.CINEMATIC && !data.cutDone()
                ? data.exemptFromPendingCut(user)
                : data.exemptFromCut(user);
        if (exempt) {
            universe.setStandStripPending(false);
            return;
        }
        universe.setStandStripPending(true);
        StandPower power = StandPower.get(user);
        if (power == null || !power.hasPower()
                || StandPowerTransitions.fullReset(power, TRANSITION).applied()) {
            universe.setStandStripPending(false);
        }
    }
}
