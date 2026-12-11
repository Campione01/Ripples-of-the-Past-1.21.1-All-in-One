package rotp.addons.madeinheaven.fate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.state.CinematicKind;
import rotp.addons.madeinheaven.state.UniversePlayerData;
import rotp.addons.madeinheaven.state.UniverseSavedData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

/**
 * The new universe's visions of fate (DESIGN D.2-D.4, lane L7) on King Crimson's FateVisions: Epitaph-grade foresight
 * in gold for every group of survivors, every intervalSeconds, while the catch-up runs and for minutesAfterCompletion
 * after it; one vision begins at most per tick, and only once the running ones have lived their lead, so a short budget
 * stretches the interval instead of shortening a vision. The user is free until the completion (exempt), walked like
 * everyone after it; the reborn and those who joined later get none; a cinematic or a second reset ends them all.
 * Without King Crimson there is no fate.
 */
public final class MihFateService {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final String KING_CRIMSON = "rotp_kingcrimson";
    static final ResourceLocation CINEMATIC = MadeInHeavenAddon.id("universe_cinematic");
    static final ResourceLocation SECOND_RESET = MadeInHeavenAddon.id("universe_second_reset");
    static final ResourceLocation RESET = MadeInHeavenAddon.id("fate_reset");
    // when each survivor's group may be shown its next vision; a survivor not in it is due at once
    private static final Map<UUID, Long> NEXT_DUE = new HashMap<>();
    @Nullable private static UUID exempted;
    private static boolean unavailable;
    private static int begun;

    private MihFateService() {}

    /** Each server tick. */
    public static void tick(MinecraftServer server) {
        if (!available()) {
            return;
        }
        try {
            run(server);
        }
        catch (LinkageError failure) {
            disable(failure);
        }
    }

    /** A cinematic began: the world is held, so every vision ends. */
    public static void onCinematic(MinecraftServer server) {
        endAll(CINEMATIC);
    }

    /** The second reset: every vision is void and fate is never fixed (DESIGN F.3). */
    public static void onSecondReset(MinecraftServer server) {
        NEXT_DUE.clear();
        endAll(SECOND_RESET);
    }

    /** Ends every vision and forgets the schedule and the user's freedom: the server stopped, or a game test ends. */
    public static void reset(MinecraftServer server) {
        endAll(RESET);
        NEXT_DUE.clear();
        if (exempted != null && available()) {
            ServerPlayer user = server.getPlayerList().getPlayer(exempted);
            try {
                if (user != null) {
                    KingCrimsonFate.exempt(user, false);
                }
            }
            catch (LinkageError failure) {
                disable(failure);
            }
        }
        exempted = null;
    }

    /** Every survivor due at once; the user's freedom stays. For a game test that shows two visions within one tick. */
    public static void forgetSchedule() {
        NEXT_DUE.clear();
    }

    /** When this survivor's group is shown its next vision, by the Overworld's game time; -1 before his first. */
    public static long nextVisionAt(UUID player) {
        return NEXT_DUE.getOrDefault(player, -1L);
    }

    /** How many visions this service began since the server started. */
    public static int begun() {
        return begun;
    }

    private static void run(MinecraftServer server) {
        UniverseSavedData data = UniverseSavedData.get(server);
        MadeInHeavenServerConfig.Fate settings = MadeInHeavenServerConfig.fate();
        long now = server.overworld().getGameTime();
        boolean cinematic = data.cinematicKind() != CinematicKind.NONE;
        syncUserFreedom(server, data);
        if (cinematic && KingCrimsonFate.running() > 0) {
            KingCrimsonFate.endAll(CINEMATIC);
        }
        if (!MihFateRules.visionsRun(settings.enabled(), data.stage(), data.catchUpRunning(), cinematic, now,
                data.completedGameTime(), settings.minutesAfterCompletion())) {
            NEXT_DUE.clear();
            return;
        }
        KingCrimsonFate.budget(settings.budgetMillisPerTick());
        if (KingCrimsonFate.anyForeseeing()) {
            return;
        }
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID uuid = player.getUUID();
            if (MihFateRules.eligible(data.isSurvivor(uuid), data.isReborn(uuid) || UniversePlayerData.of(player).reborn(),
                    player.isAlive(), player.isSpectator()) && !data.exemptFromCut(player)
                    && !KingCrimsonFate.inVision(player)) {
                players.add(player);
            }
        }
        if (players.isEmpty()) {
            return;
        }
        List<MihFateRules.Point> points = new ArrayList<>(players.size());
        long[] due = new long[players.size()];
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer player = players.get(i);
            points.add(new MihFateRules.Point(player.level().dimension().location().toString(),
                    player.getX(), player.getY(), player.getZ()));
            due[i] = NEXT_DUE.getOrDefault(player.getUUID(), now);
        }
        List<List<Integer>> groups = MihFateRules.clusters(points, settings.clusterRadius());
        int group = MihFateRules.firstDue(groups, due, now);
        if (group < 0) {
            return;
        }
        List<ServerPlayer> cluster = groups.get(group).stream().map(players::get).toList();
        boolean began = KingCrimsonFate.begin(cluster, settings.clusterRadius(), settings.maxTargets(),
                MihFateRules.slowed(server.getPlayerCount()), MihFateRules.leadTicks(settings.leadSeconds()));
        long next = began ? MihFateRules.nextDue(now, settings.intervalSeconds()) : now + MihFateRules.RETRY_TICKS;
        for (ServerPlayer player : cluster) {
            NEXT_DUE.put(player.getUUID(), next);
        }
        if (began) {
            begun++;
            LOGGER.debug("Made in Heaven's fate: vision {} for {} survivor(s)", begun, cluster.size());
        }
    }

    // DESIGN D.3: free until the completion. King Crimson forgets its exemptions when the server stops, so this is
    // asked again every tick from the saved universe.
    private static void syncUserFreedom(MinecraftServer server, UniverseSavedData data) {
        boolean free = MihFateRules.userExempt(data.stage());
        UUID owner = data.ownerUuid();
        if (exempted != null && (!free || !exempted.equals(owner))) {
            ServerPlayer was = server.getPlayerList().getPlayer(exempted);
            if (was != null) {
                KingCrimsonFate.exempt(was, false);
                exempted = null;
            }
        }
        if (free && owner != null) {
            ServerPlayer user = server.getPlayerList().getPlayer(owner);
            if (user != null) {
                KingCrimsonFate.exempt(user, true);
                exempted = owner;
            }
        }
    }

    private static void endAll(ResourceLocation cause) {
        if (!available()) {
            return;
        }
        try {
            KingCrimsonFate.endAll(cause);
        }
        catch (LinkageError failure) {
            disable(failure);
        }
    }

    private static boolean available() {
        if (unavailable) {
            return false;
        }
        if (!ModList.get().isLoaded(KING_CRIMSON)) {
            unavailable = true;
            LOGGER.info("Made in Heaven's visions of fate need King Crimson, which is not installed: there is no fate.");
            return false;
        }
        return true;
    }

    private static void disable(LinkageError failure) {
        unavailable = true;
        LOGGER.warn("Made in Heaven's visions of fate need King Crimson's FateVisions, which this King Crimson lacks: "
                + "there is no fate.", failure);
    }
}
