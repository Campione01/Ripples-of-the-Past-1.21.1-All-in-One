package rotp.addons.ger.state;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;

import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.util.mod.LogOnce;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.kingcrimson.client.epitaph.EpitaphClientSession;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.human.ForcedWalk;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/** What Return to Zero asks King Crimson, and answers it, where that add-on is loaded. */
public final class GerRtzKingCrimson {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String KING_CRIMSON_MOD_ID =
            "rotp_kingcrimson";

    private GerRtzKingCrimson() {}

    static Set<UUID> captureActiveTimeEraseUsers(
            ServerLevel level) {
        if (!ModList.get().isLoaded(KING_CRIMSON_MOD_ID)) {
            return Set.of();
        }
        try {
            return KingCrimsonBridge.capture(level);
        }
        catch (RuntimeException | LinkageError exception) {
            LOGGER.warn(
                    "Could not inspect the public King Crimson "
                            + "Time Erase state before GER rewind",
                    exception);
            return Set.of();
        }
    }

    /** Whether what happens at this moment is only Epitaph's foresight: it plays the future in the level itself. */
    static boolean isForetelling() {
        if (!ModList.get().isLoaded(KING_CRIMSON_MOD_ID)) {
            return false;
        }
        try {
            return KingCrimsonBridge.isForetelling();
        }
        catch (LinkageError exception) {
            LogOnce.warn(LOGGER, "foresight",
                    "Could not ask King Crimson whether Epitaph is foreseeing the future", exception);
            return false;
        }
    }

    /** King Crimson's own answer to a rewind, for this one alone and not for everybody who listens to it. */
    static void endErasesBegunAfter(RewindAppliedEvent rewind) {
        if (!ModList.get().isLoaded(KING_CRIMSON_MOD_ID)) {
            return;
        }
        try {
            KingCrimsonBridge.endErasesBegunAfter(rewind);
        }
        catch (RuntimeException | LinkageError exception) {
            LOGGER.warn("Could not end the Time Erase for which the mark of a Return to Zero had come", exception);
        }
    }

    /** Whether the rewind's event ended one of the erases running before it. */
    static boolean anyTimeEraseEnded(
            ServerLevel level, Set<UUID> activeUsers) {
        if (activeUsers.isEmpty()
                || !ModList.get().isLoaded(KING_CRIMSON_MOD_ID)) {
            return false;
        }
        try {
            return KingCrimsonBridge.anyEnded(level, activeUsers);
        }
        catch (RuntimeException | LinkageError exception) {
            LOGGER.warn(
                    "Could not inspect the public King Crimson "
                            + "Time Erase state after GER rewind",
                    exception);
            return false;
        }
    }

    /**
     * King Crimson's hook for a Requiem holder, when it is loaded: Epitaph
     * tells him of a prediction aimed at him instead of walking him. A
     * creature's erase against him has no hook: Requiem answers no erase,
     * and one within four chunks of him takes Requiem to him (GerInvasion)
     * as a player's does (the owner, 2026-12-06).
     */
    public static void registerKingCrimsonHooks() {
        if (!ModList.get().isLoaded(KING_CRIMSON_MOD_ID)) {
            return;
        }
        try {
            KingCrimsonBridge.register();
        }
        catch (RuntimeException | LinkageError exception) {
            LOGGER.warn(
                    "Could not register GER's answers with King Crimson",
                    exception);
        }
    }

    /** Whether the holder can break a prediction with this press, before checking rewind conditions. */
    public static boolean canBreakEpitaphPrediction(Player player) {
        if (GerZeroingRules.blocked(player.level()) || !ModList.get().isLoaded(KING_CRIMSON_MOD_ID)) {
            return false;
        }
        try {
            return player instanceof ServerPlayer serverPlayer
                    ? KingCrimsonBridge.canBreakPrediction(serverPlayer)
                    : player.level().isClientSide() && player.isLocalPlayer()
                            && KingCrimsonClientBridge.canBreakPrediction();
        }
        catch (LinkageError exception) {
            // The optional add-on may predate the state used to admit a dedicated interrupt.
            return false;
        }
    }

    /**
     * EPITAPH-ARCH 3.7: whether this press of Return to Zero broke a
     * prediction aimed at its user; such a press does nothing else.
     */
    public static boolean breaksEpitaphPrediction(ServerPlayer owner) {
        if (GerZeroingRules.blocked(owner.level()) || !ModList.get().isLoaded(KING_CRIMSON_MOD_ID)) {
            return false;
        }
        try {
            return KingCrimsonBridge.breakPrediction(owner);
        }
        catch (RuntimeException | LinkageError exception) {
            LOGGER.warn(
                    "Could not ask King Crimson's Epitaph at a GER press",
                    exception);
            return false;
        }
    }

    // Keep references to optional King Crimson classes behind the loaded-mod check.
    private static final class KingCrimsonBridge {
        private KingCrimsonBridge() {}

        private static void register() {
            EpitaphPredictions.registerExemption(
                    GoldExperienceRequiemAddon.id("requiem_holder"),
                    GoldExperienceRequiemAddon::isGerUser);
        }

        private static boolean canBreakPrediction(ServerPlayer owner) {
            EpitaphSession own = EpitaphSessions.of(owner);
            return EpitaphSessions.telling(owner) != null
                    || EpitaphSessions.fateWalking(owner) != null
                    || EpitaphClipFates.plays(owner)
                    || own != null && own.mode() == EpitaphMode.MANGA_CLIP;
        }

        private static boolean breakPrediction(ServerPlayer owner) {
            return EpitaphPredictions.breakPrediction(
                    owner, GerRtzRewindService.RETURN_TO_ZERO_SOURCE);
        }

        private static boolean isForetelling() {
            return EpitaphSandbox.depth != 0;
        }

        private static void endErasesBegunAfter(RewindAppliedEvent rewind) {
            KingCrimsonTemporalStateService.endErasesBegunAfter(rewind);
        }

        private static Set<UUID> capture(ServerLevel level) {
            Set<UUID> active = new HashSet<>();
            for (ServerPlayer player : level.players()) {
                if (KingCrimsonTemporalStateService.isErasing(player)) {
                    active.add(player.getUUID());
                }
            }
            return Set.copyOf(active);
        }

        private static boolean anyEnded(
                ServerLevel level, Set<UUID> activeUsers) {
            for (UUID uuid : activeUsers) {
                ServerPlayer player = level.getServer()
                        .getPlayerList()
                        .getPlayer(uuid);
                if (player != null
                        && !KingCrimsonTemporalStateService
                                .isErasing(player)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class KingCrimsonClientBridge {
        private KingCrimsonClientBridge() {}

        private static boolean canBreakPrediction() {
            if (EpitaphClientSession.current() == null) {
                return false;
            }
            return EpitaphClientSession.runsEpitaph()
                    ? !EpitaphClientSession.isOwn()
                    : ForcedWalk.localPlayerWalked;
        }
    }
}
