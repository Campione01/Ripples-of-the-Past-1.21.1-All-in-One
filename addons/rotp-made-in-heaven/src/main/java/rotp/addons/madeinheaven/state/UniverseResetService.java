package rotp.addons.madeinheaven.state;

import java.util.Collection;
import java.util.UUID;

import rotp.core.api.time.event.UniverseResetExemptionEvent;
import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.ability.UniverseResetAbility;
import rotp.addons.madeinheaven.api.UniverseEvent;
import rotp.addons.madeinheaven.network.UniverseStatePayload;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The universe reset's stage machine (DESIGN A, DECISIONS rounds 1 to 5): the climb's end goes through the gate; a
 * reset plays the cinematic, applies the cut at its white peak (UniverseCut), and the new universe catches up with T0
 * (CatchUpService) until it reaches it (COMPLETE) or its user dies first (SECOND_RESET). Survivors arrive
 * (ArrivalService), the dead spectate and are reborn (RebirthService). A server stopped in the cinematic applies the
 * cut at its next start without the cinematic; one stopped in the catch-up continues it.
 */
public final class UniverseResetService {
    private UniverseResetService() {}

    public static UniverseSavedData data(MinecraftServer server) {
        return UniverseSavedData.get(server);
    }

    /** The climb held its top rate to the end (TimeAccelerationService): the gate decides what follows. */
    public static void onClimbEnd(ServerPlayer owner, TimeAccelerationState climb) {
        StandPower power = StandPower.get(owner);
        if (power == null || !power.isAbilityUnlocked(MadeInHeavenAddon.UNIVERSE_RESET_NAME)) {
            return;
        }
        MinecraftServer server = owner.getServer();
        ServerLevel overworld = server.overworld();
        UniverseSavedData data = data(server);
        if (data.blocksClimb()) {
            return;
        }
        UniverseResetAbility.shout(owner, null);
        long gameTime = overworld.getGameTime();
        if (UniverseGate.decide(server, data) == UniverseGateRules.Outcome.LIMIT_REACHED) {
            data.startCinematic(CinematicKind.EFFECT_ONLY, gameTime);
            announce(server, Component.translatable("rotp_mih.universe.limit_reached", UniverseGate.maxResets(server)));
            syncAll(server);
            NeoForge.EVENT_BUS.post(new UniverseEvent.CinematicStarted(server, CinematicKind.EFFECT_ONLY, gameTime));
            return;
        }
        if (climb.isMergedClimb()) {
            CriticalPointService.begin(owner, data, climb.occurrenceId());
        }
        else {
            data.beginReset(owner.getUUID(), climb.startDayTime(), overworld.getDayTime(), climb.mode(),
                    climb.deadDuringClimb(), gameTime);
            data.resetOrbit.begin(owner, gameTime + UniverseTimeline.CUT_TICK);
            syncAll(server);
            NeoForge.EVENT_BUS.post(new UniverseEvent.CinematicStarted(server, CinematicKind.RESET, gameTime));
        }
    }

    /** Server tick, after the climb's: the cinematic and its cut, the catch-up, the rebirths due. */
    public static void tick(MinecraftServer server) {
        UniverseSavedData data = data(server);
        data.resetOrbit.drain(server);
        CriticalPointService.tick(server, data);
        if (data.cinematicKind() != CinematicKind.NONE) {
            long elapsed = cinematicElapsed(server, data);
            if (data.cinematicKind() == CinematicKind.RESET && data.stage() == UniverseStage.CINEMATIC) {
                data.resetOrbit.tick(server, UniverseTimeline.CUT_TICK - elapsed);
            }
            if (UniverseTimeline.holdsWorld(elapsed)) {
                CinematicHold.hold(server, data, elapsed);
            }
            else {
                CinematicHold.release(server, data);
            }
            if (data.cinematicKind() == CinematicKind.RESET && data.stage() == UniverseStage.CINEMATIC
                    && elapsed >= UniverseTimeline.CUT_TICK) {
                UniverseCut.apply(server, data);
            }
            if (elapsed >= UniverseTimeline.END) {
                data.endCinematic();
                CinematicHold.release(server, data);
                syncAll(server);
            }
        }
        else {
            CinematicHold.release(server, data);
        }
        CatchUpService.tick(server, data);
        RebirthService.tick(server, data);
    }

    static long cinematicElapsed(MinecraftServer server, UniverseSavedData data) {
        return server.overworld().getGameTime() - data.cinematicStart();
    }

    /** T0 reached: fate is fixed for everyone, the dead are reborn, the archive goes. */
    static void complete(MinecraftServer server, UniverseSavedData data) {
        boolean running = data.catchUpRunning();
        ServerLevel overworld = server.overworld();
        data.complete(overworld.getGameTime(), System.currentTimeMillis());
        CatchUpService.endSession(server);
        if (running && overworld.getDayTime() != data.t0()) {
            overworld.setDayTime(data.t0());
            TimeAccelerationService.broadcastDayTimeEverywhere(server);
        }
        RebirthService.rebirthDue(server, data);
        if (data.archiveEpoch() >= 0) {
            UniverseArchive.delete(server, data.archiveEpoch());
        }
        data.dropArchive();
        UniverseHistoryBarrier.mark(server, UniverseHistoryBarrier.Point.COMPLETION);
        announce(server, Component.translatable("rotp_mih.universe.complete"));
        syncAll(server);
        NeoForge.EVENT_BUS.post(new UniverseEvent.Completed(server));
    }

    /** A server start: what a stop in the middle left. */
    public static void onServerStarted(MinecraftServer server) {
        UniverseSavedData data = data(server);
        data.criticalLastTick = server.getTickCount();
        data.holdingWorld = false;
        if (data.stage() == UniverseStage.CINEMATIC && !data.cutDone()) {
            // the cut that was due, without the cinematic
            data.endCinematic();
            UniverseCut.apply(server, data);
        }
        // a pending catch-up starts on the first tick; a running one waits five seconds for its owner,
        // counted from the first player on the server
        data.endCinematic();
    }

    public static void onHostIdChanged(ServerPlayer host, UUID formerId) {
        data(host.getServer()).deadGoesOnAs(formerId, host.getUUID());
    }

    public static void onPlayerLogin(ServerPlayer player) {
        ResetOrbit.release(player);
        MinecraftServer server = player.getServer();
        UniverseSavedData data = data(server);
        CriticalPointService.onPlayerLogin(player, data);
        syncTo(player);
        if (data.cutDone() && data.exemptFromCut(player)) {
            retirePlayerReset(player, data);
            return;
        }
        UUID uuid = player.getUUID();
        UniversePlayerData universe = UniversePlayerData.of(player);
        if (universe.clearRebornBefore(data.epoch())) {
            player.syncData(MadeInHeavenAddon.UNIVERSE_PLAYER.get());
        }
        if (data.cutDone() && data.epoch() > 0) {
            if (data.pendingArrival().contains(uuid)) {
                ArrivalService.arrive(player, data);
            }
            else if (data.deadPending().contains(uuid) && data.stage() == UniverseStage.CATCH_UP) {
                RebirthService.spectate(player);
            }
        }
        if (!data.deadPending().contains(uuid) && !data.pendingArrival().contains(uuid)) {
            // a player new to this world, or one the cut already placed
            universe.seeEpoch(data.epoch());
        }
        if (universe.standStripPending()) {
            SecondResetService.stripStand(player, data);
        }
    }

    public static void onPlayerRespawn(ServerPlayer player) {
        UniverseSavedData data = data(player.getServer());
        CriticalPointService.syncTo(player, data);
        if (data.cutDone() && data.exemptFromCut(player)) {
            retirePlayerReset(player, data);
            return;
        }
        UniversePlayerData universe = UniversePlayerData.of(player);
        if (data.stage() == UniverseStage.CATCH_UP && data.cutDone()
                && data.deadPending().contains(player.getUUID())) {
            RebirthService.spectate(player);
        }
        if (universe.standStripPending()) {
            SecondResetService.stripStand(player, data);
        }
    }

    /** Drop pending work and release a spectator mode previously applied by this reset. */
    static void retirePlayerReset(ServerPlayer player, UniverseSavedData data) {
        data.excludeFromReset(player.getUUID());
        UniversePlayerData universe = UniversePlayerData.of(player);
        universe.setStandStripPending(false);
        if (universe.spectating()) {
            GameType previousMode = universe.previousGameMode();
            universe.stopSpectating();
            if (player.isSpectator() && previousMode != null) {
                player.setGameMode(previousMode);
            }
        }
        // UniverseCut publishes for the players already present at the cut.
        UUID owner = data.ownerUuid();
        long rewindPoint = data.lastResetGameTime();
        if (data.cutDone() && rewindPoint >= 0 && !player.getUUID().equals(owner) && data.exemptFromCut(player)) {
            ServerPlayer initiator = owner == null ? null : player.server.getPlayerList().getPlayer(owner);
            UniverseResetExemptionEvent.post(player, MadeInHeavenAddon.id(MadeInHeavenAddon.UNIVERSE_RESET_NAME),
                    data.epoch(), rewindPoint, owner, initiator == null ? null : initiator.getDisplayName());
        }
    }

    /** Before the session's own cleanup (MadeInHeavenGameEvents.onLivingDeath). */
    public static void onPlayerDeath(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        UniverseSavedData data = data(server);
        UUID uuid = player.getUUID();
        if (uuid.equals(data.ownerUuid()) && data.stage().underWay()) {
            if (data.cutDone()) {
                SecondResetService.apply(server, data, player);
            }
            else {
                // the universe has already ended: its cut goes on, then the second reset
                data.markOwnerDiedBeforeCut();
                SecondResetService.stripStand(player, data);
            }
            return;
        }
        if (data.stage() == UniverseStage.CINEMATIC && !data.cutDone()) {
            if (!data.exemptFromPendingCut(player)) {
                data.addDead(uuid);
            }
        }
        else {
            TimeAccelerationService.recordDeath(player);
        }
    }

    /**
     * dead.keepItems: ordinary drops from a death during the climb or before the cut are held until rebirth or
     * until the climb ends without a reset. Returns true if any stack was held. Stand-proof drops stay in the world.
     */
    public static boolean holdDrops(ServerPlayer player, Collection<ItemEntity> drops) {
        if (!MadeInHeavenServerConfig.universe().deadKeepItems() || drops.isEmpty()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        UniverseSavedData data = data(server);
        UUID uuid = player.getUUID();
        TimeAccelerationState climb = MadeInHeavenAddon.accelerationState(server.overworld());
        boolean dead = data.stage() == UniverseStage.CINEMATIC && !data.cutDone()
                ? data.deadPending().contains(uuid) && !data.exemptFromPendingCut(player)
                : climb.deadDuringClimb().contains(uuid);
        if (!dead) {
            return false;
        }
        ListTag items = new ListTag();
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            if (!stack.isEmpty() && !stack.is(MadeInHeavenAddon.STAND_PROOF)) {
                items.add(stack.save(player.registryAccess()));
            }
        }
        if (items.isEmpty()) {
            return false;
        }
        data.holdItems(uuid, items);
        return true;
    }

    /** Whether a player may be hurt now: not while the cinematic holds the world. */
    public static boolean shieldsFromDamage(ServerPlayer player) {
        return CinematicHold.holds(player.getServer()) && !player.isSpectator()
                && !data(player.getServer()).exemptFromCinematic(player);
    }

    public static void syncTo(ServerPlayer player) {
        UniverseSavedData data = data(player.getServer());
        PacketDistributor.sendToPlayer(player, UniverseStatePayload.from(data));
        CriticalPointService.syncTo(player, data);
    }

    public static void syncAll(MinecraftServer server) {
        UniverseStatePayload payload = UniverseStatePayload.from(data(server));
        // This snapshot belongs to one server-wide session. Encode one packet for all recipients.
        server.getPlayerList().broadcastAll(new ClientboundCustomPayloadPacket(payload));
    }

    /** A line in every player's chat. */
    static void announce(MinecraftServer server, Component message) {
        server.getPlayerList().broadcastSystemMessage(message, false);
    }
}
