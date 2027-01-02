package rotp.addons.twoh.overwrite;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.net.IndividualTimePayload;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy.Params;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy.Target;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The nominal rate and lifetime belong to the overwrite ledger. The core applies their effect on time. */
public final class IndividualTimeOverwrite {
    private static final Map<MinecraftServer, Map<UUID, Entity>> LOADED = new IdentityHashMap<>();
    private static boolean coreClockRegistered;

    private IndividualTimeOverwrite() {}

    static void register(IEventBus bus) {
        if (!coreClockRegistered) coreClockRegistered = registerCoreClock();
        bus.addListener(IndividualTimeOverwrite::tick);
        bus.addListener(IndividualTimeOverwrite::track);
        bus.addListener((ServerStoppedEvent event) -> LOADED.remove(event.getServer()));
    }

    private static boolean registerCoreClock() {
        try {
            EntityTimeRates.registerPersonalClock(IndividualTimePolicy.ID, IndividualTimeOverwrite::nominalRate);
            return true;
        } catch (NoClassDefFoundError | NoSuchMethodError oldCore) {
            return false;
        } catch (RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("Could not register the individual time clock", failure);
            return false;
        }
    }

    public static boolean available() {
        return coreClockRegistered;
    }

    /** NaN means there is no individual override. Only the server can read the authoritative record. */
    public static float nominalRate(Entity entity) {
        if (!(entity.level() instanceof ServerLevel)) return Float.NaN;
        StateRecord record = state(entity);
        return record != null && TwohConfig.enabled() && valid(entity, record) ? (float) record.magnitude() : Float.NaN;
    }

    private static boolean valid(Entity target, StateRecord record) {
        if (!OverwriteStates.active(target, record)) return false;
        if (record.realm() != null) return TwohRealm.isInSession(target, record.realm().session());
        int playerLimit = TwohConfig.playerStateAutoEndSeconds();
        return !(target instanceof ServerPlayer player && record.hostile() && playerLimit > 0
                && OverwriteStates.gameTime(player.serverLevel()) - record.createdGameTime() >= 20L * playerLimit);
    }

    public static @Nullable StateRecord state(Entity target) {
        var records = OverwriteStates.records(target);
        if (records.isEmpty()) return null;
        for (StateRecord record : records) {
            if (record.handler() == Handler.INDIVIDUAL_TIME) return record;
        }
        return null;
    }

    /** The rate the ledger holds the target's own clock at: its record's, else 1. */
    public static double currentRate(Entity target) {
        StateRecord record = state(target);
        return record == null ? 1 : record.magnitude();
    }

    /** Whether the rate it has ends with an arena: the same can be written on it again to last. */
    public static boolean endsWithArena(Entity target) {
        StateRecord record = state(target);
        return record != null && record.realm() != null;
    }

    private static Params parameters(ServerPlayer author, Entity target, double rate) {
        Target kind = author == target ? Target.SELF : target instanceof Player ? Target.PLAYER : Target.ENTITY;
        return new Params(kind, rate);
    }

    public static Code policy(ServerPlayer author, Entity target, double rate) {
        if (!IndividualTimePolicy.validRate(rate) || author == target && rate == 0) return Code.WRONG_TARGET;
        var parameters = parameters(author, target, rate);
        if (!IndividualTimePolicy.permits(IndividualTimePolicy.limits(author), parameters)) {
            return Code.CORPSE_PART_REQUIRED;
        }
        if (rate > TwohConfig.value(TwohConfig.TIME_FLOW_MAX_ACCELERATION)) return Code.LIMIT_REACHED;
        if (target instanceof StandEntity || carriesProtectedCargo(target)) return Code.SPECIAL;
        if (target instanceof LivingEntity living && BossLikeEntities.is(living)
                && !TwohConfig.allowBossCommands()) return Code.PROTECTED;
        if (HostileWrites.hasWholeCorpse(author, target)) return Code.PROTECTED;
        double current = currentRate(target);
        if (rate < current && !HostileWrites.allowed(author, target)) return Code.PVP_OFF;
        if (current == rate && !endsWithArena(target)) return Code.ALREADY_EXISTS;
        return OverwriteStates.canWrite(author, target, IndividualTimePolicy.ID, Handler.INDIVIDUAL_TIME, "")
                ? Code.OK : Code.LIMIT_REACHED;
    }

    /**
     * A player or a mob keeps what it carries whatever its clock does. A dropped stack, a frame, a projectile or a cart ages
     * with its clock, and a faster one lets a protected stack despawn: those stay out of reach while they carry one.
     */
    private static boolean carriesProtectedCargo(Entity target) {
        return !(target instanceof Player || target instanceof Mob) && StandProof.carriesProtected(target);
    }

    public static Code check(ServerPlayer author, Entity target, double rate) {
        if (!available() || !TwohConfig.enabled()) return Code.DISABLED;
        if (!target.isAlive() || target.level() != author.serverLevel()) return Code.TARGET_LOST;
        return policy(author, target, rate);
    }

    public static boolean write(ServerPlayer author, Entity target, double rate, long paid, @Nullable UUID realm) {
        if (check(author, target, rate) != Code.OK) return false;
        boolean resisted = resisted(author, target, rate);
        boolean written = writeState(author, target, rate, paid, durationTicks(author, target, rate), realm);
        if (written && resisted) CorpseMiracles.showResistance(author, (LivingEntity) target);
        return written;
    }

    /** How many ticks a rate he may write here lasts on the target; 0 until restored. */
    public static long durationTicks(ServerPlayer author, Entity target, double rate) {
        long ticks = IndividualTimePolicy.durationTicks(IndividualTimePolicy.limits(author), parameters(author, target, rate));
        return resisted(author, target, rate) ? CorpseMiracles.resistedDuration(ticks) : ticks;
    }

    private static boolean resisted(ServerPlayer author, Entity target, double rate) {
        return target instanceof LivingEntity living && rate < currentRate(target) && CorpseMiracles.resists(author, living);
    }

    static boolean writeState(ServerPlayer author, Entity target, double rate, long paid, long duration, @Nullable UUID realm) {
        // The flag only decides whether the record auto-ends at the player limit, back to x1: a record of rate < 1 that ends helps the victim.
        return OverwriteStates.writeEntity(author, target, IndividualTimePolicy.ID, Handler.INDIVIDUAL_TIME, "",
                rate, paid, rate < 1, List.of(), duration, 0, realm);
    }

    /** It has come, or was put back to another moment: also a record that is gone since clients were told of it is news to them. */
    static void joined(Entity target) {
        if (state(target) != null || isLoaded(target)) changed(target);
    }

    private static boolean isLoaded(Entity target) {
        var loaded = LOADED.get(target.getServer());
        return loaded != null && loaded.get(target.getUUID()) == target;
    }

    static void left(Entity target, ServerLevel level) {
        var loaded = LOADED.get(level.getServer());
        if (loaded == null) return;
        loaded.remove(target.getUUID(), target);
        if (loaded.isEmpty()) LOADED.remove(level.getServer());
    }

    static void changed(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        var record = state(entity);
        if (record == null) {
            left(entity, level);
        } else {
            LOADED.computeIfAbsent(level.getServer(), key -> new LinkedHashMap<>()).put(entity.getUUID(), entity);
        }
        var payload = payload(entity, record != null && valid(entity, record) ? record : null);
        for (ServerPlayer viewer : level.getChunkSource().chunkMap.getPlayersWatching(entity)) {
            if (viewer != entity) send(viewer, payload);
        }
        if (entity instanceof ServerPlayer player) send(player, payload);
    }

    private static void tick(ServerTickEvent.Post event) {
        var loaded = LOADED.get(event.getServer());
        if (loaded == null) return;
        for (Entity target : List.copyOf(loaded.values())) {
            if (target.isAlive()) OverwriteStates.followPutBack(target);
            StateRecord record = state(target);
            if (record != null && !valid(target, record)) OverwriteStates.restore(target, record.id());
        }
    }

    private static void track(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)) return;
        var target = event.getTarget();
        var record = state(target);
        if (record != null && valid(target, record)) send(viewer, payload(target, record));
    }

    private static IndividualTimePayload payload(Entity target, @Nullable StateRecord record) {
        return record == null ? IndividualTimePayload.cleared(target.getId(), target.getUUID())
                : IndividualTimePayload.active(target.getId(), target.getUUID(), (float) record.magnitude(),
                        record.expiresGameTime());
    }

    private static void send(ServerPlayer viewer, IndividualTimePayload payload) {
        if (viewer.connection != null && viewer.connection.hasChannel(IndividualTimePayload.TYPE)) {
            PacketDistributor.sendToPlayer(viewer, payload);
        }
    }
}
