package rotp.addons.madeinheaven.state;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.api.UniverseEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.UniverseResetExemptionEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The cut (DESIGN A.1 step 3): one server tick, at the Big Bang's white peak, in this order. (a) The record: the
 * old universe's day time and weather, the dead's player data archived. (b) The new universe's dawn, day time 0, clear
 * skies. (c) A new epoch and sky seed. (d) Survivors, in every dimension, arrive at their bed or respawn point. (e) The
 * dead spectate. (f) The rest of the new universe (re-rolls) through UniverseEvent.Cut, and the projectiles in flight
 * are gone (the manga keeps every other non-living thing). (g) Cut done; the catch-up waits for the cinematic's end.
 * Each step is safe to run again, so recovery may repeat a cut that an error broke off.
 */
final class UniverseCut {
    private UniverseCut() {}

    static void apply(MinecraftServer server, UniverseSavedData data) {
        if (data.cutDone() || data.stage() != UniverseStage.CINEMATIC) {
            return;
        }
        data.resetOrbit.prepare(server);
        ServerLevel overworld = server.overworld();
        CompoundTag started = data.cutStarted() ? data.archive() : null;
        int epoch = started != null ? started.getInt("Epoch") : data.epoch() + 1;
        long gameTime = started != null ? started.getLong("GameTime") : overworld.getGameTime();
        long wallClock = started != null ? started.getLong("WallClock") : System.currentTimeMillis();
        TimeImmunities.Rewinder rewinder = UniverseSavedData.rewinder(data.ownerUuid());
        for (UUID uuid : List.copyOf(data.deadPending())) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            boolean exempt = player != null
                    ? TimeImmunities.exemptFromRewind(player, gameTime, rewinder)
                    : TimeImmunities.exemptFromRewind(overworld, uuid, gameTime, rewinder);
            if (exempt) {
                data.excludeFromReset(uuid);
            }
        }

        // (a)
        if (!data.cutStarted()) {
            data.startCut(record(overworld, data, epoch, gameTime, wallClock));
            UniverseArchive.writeRecord(server, epoch, data.archive());
            Set<UUID> online = new HashSet<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                online.add(player.getUUID());
                if (data.deadPending().contains(player.getUUID())) {
                    UniverseArchive.archivePlayer(server, epoch, player);
                }
            }
            for (UUID dead : data.deadPending()) {
                if (!online.contains(dead)) {
                    UniverseArchive.archiveOfflinePlayer(server, epoch, dead);
                }
            }
        }

        // (b)
        overworld.setDayTime(0L);
        overworld.setWeatherParameters(ServerLevel.RAIN_DELAY.sample(overworld.getRandom()), 0, false, false);
        TimeAccelerationService.broadcastDayTimeEverywhere(server);

        // (c)
        if (data.epoch() < epoch) {
            data.advanceEpoch(skySeed(overworld.getSeed(), epoch), gameTime, wallClock);
        }

        // (d) and (e)
        Set<UUID> online = new HashSet<>();
        UUID ownerId = data.ownerUuid();
        ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            UUID uuid = player.getUUID();
            online.add(uuid);
            if (data.exemptFromCut(player)) {
                UniverseResetService.retirePlayerReset(player, data);
                UniverseResetExemptionEvent.post(player, MadeInHeavenAddon.id(MadeInHeavenAddon.UNIVERSE_RESET_NAME),
                        epoch, gameTime, ownerId, owner != null ? owner.getName() : null);
                continue;
            }
            UniversePlayerData universe = UniversePlayerData.of(player);
            if (universe.clearRebornBefore(data.epoch())) {
                player.syncData(MadeInHeavenAddon.UNIVERSE_PLAYER.get());
            }
            if (data.deadPending().contains(uuid)) {
                RebirthService.spectate(player);
                universe.seeEpoch(data.epoch());
            }
            else {
                ArrivalService.arrive(player, data);
            }
        }
        for (UUID known : UniverseArchive.knownPlayers(server)) {
            if (!online.contains(known) && !data.deadPending().contains(known) && !data.isSurvivor(known)
                    && !TimeImmunities.exemptFromRewind(overworld, known, gameTime, rewinder)) {
                data.addPendingArrival(known);
            }
        }

        // (f)
        discardFlyingProjectiles(server, data);
        NeoForge.EVENT_BUS.post(new UniverseEvent.Cut(server, data.epoch(), data.skySeed()));
        data.resetOrbit.finish(server, data.resetCount());

        // (g)
        data.finishCut();
        UniverseHistoryBarrier.mark(server, UniverseHistoryBarrier.Point.CUT);
        UniverseResetService.syncAll(server);
        if (data.ownerDiedBeforeCut()) {
            SecondResetService.apply(server, data, null);
        }
    }

    private static CompoundTag record(ServerLevel overworld, UniverseSavedData data, int epoch, long gameTime,
            long wallClock) {
        ServerLevelData weather = overworld.getServer().getWorldData().overworldData();
        CompoundTag record = new CompoundTag();
        record.putInt("Epoch", epoch);
        record.putInt("PreviousEpoch", data.epoch());
        record.putLong("T0", data.t0());
        record.putLong("PreResetDayTime", data.preResetDayTime());
        record.putLong("DayTimeAtCut", overworld.getDayTime());
        record.putLong("GameTime", gameTime);
        record.putLong("WallClock", wallClock);
        record.putInt("ClearWeatherTime", weather.getClearWeatherTime());
        record.putInt("RainTime", weather.getRainTime());
        record.putInt("ThunderTime", weather.getThunderTime());
        record.putBoolean("Raining", weather.isRaining());
        record.putBoolean("Thundering", weather.isThundering());
        if (data.ownerUuid() != null) {
            record.putUUID("Owner", data.ownerUuid());
        }
        return record;
    }

    /** One star field per universe, the same on every client: from the world's seed and the epoch. */
    static long skySeed(long worldSeed, int epoch) {
        long seed = worldSeed ^ (0x9E3779B97F4A7C15L * epoch);
        seed = (seed ^ (seed >>> 30)) * 0xBF58476D1CE4E5B9L;
        seed = (seed ^ (seed >>> 27)) * 0x94D049BB133111EBL;
        seed ^= seed >>> 31;
        return seed == 0L ? 1L : seed;
    }

    private static void discardFlyingProjectiles(MinecraftServer server, UniverseSavedData data) {
        for (ServerLevel level : server.getAllLevels()) {
            List<Entity> entities = new ArrayList<>();
            level.getAllEntities().forEach(entities::add);
            for (Entity entity : entities) {
                if (entity instanceof Projectile && entity.getDeltaMovement().lengthSqr() > 1.0E-4D
                        && !data.exemptFromCut(entity)) {
                    entity.discard();
                }
            }
        }
    }
}
