package rotp.addons.twoh.realm;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import org.slf4j.Logger;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohCorpsePower;
import rotp.addons.twoh.TwohOvertimePricing;
import rotp.addons.twoh.TwohOvertimePreferences;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohRealm.Settings;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.net.RealmFxPayload.CopyFrame;
import rotp.addons.twoh.net.RealmFxPayload.CopyPhase;
import rotp.addons.twoh.net.RealmFxPayload.EndKind;
import rotp.addons.twoh.overwrite.HungThings;
import rotp.addons.twoh.overwrite.PositionRestrictions;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.VesselContents;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.slots.Cells;
import rotp.addons.twoh.overwrite.undo.WriteLog;
import rotp.addons.twoh.overwrite.undo.WriteUndo;
import rotp.addons.twoh.realm.RealmRecovery.Arena;
import rotp.addons.twoh.realm.RealmRecovery.ReturnPoint;
import rotp.addons.twoh.realm.mixin.RealmEntitySectionsMixin;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.customobjects.entity_projectile.ClackersEntity;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Transient session state. RealmRecovery keeps return points across restarts. */
public final class RealmService {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int CAST_TICKS = 26;
    public static final int END_TICKS = 42;
    private static final int RETURN_PREP_GRACE_TICKS = 20;
    /** The maximum duration of a ticketed return attempt. */
    static final int RETURN_LOAD_LIMIT_TICKS = 100;
    private static final int OPERATOR_PREP_TICKS = 200;
    private static final int COPY_PREP_TICKS = 100;
    private static final int FLOOR_Y = 65;
    private static final int SECOND = 20;
    /**
     * From the centre of one place to the next, in blocks. Neither this nor {@link #CELLS_PER_ROW} may ever change: where the arenas of
     * an existing save lie is worked out from them.
     */
    static final int CELL_SIZE = 1024;
    static final int CELLS_PER_ROW = 28_000;
    private static final TicketType<UUID> ARENA_TICKET = TicketType.create("rotp_twoh_realm", UUID::compareTo);
    private static final Map<MinecraftServer, State> STATES = new IdentityHashMap<>();

    private RealmService() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(RealmService::registerCommands);
        bus.addListener(RealmService::tick);
        bus.addListener(RealmService::onStopAdded);
        bus.addListener(RealmService::holdInside);
        bus.addListener(RealmService::onTravel);
        bus.addListener(RealmService::onJoin);
        bus.addListener(EventPriority.LOWEST, EntityJoinLevelEvent.class, RealmService::onCopyOccupantJoin);
        bus.addListener(RealmService::onCopyOccupantLeave);
        // Core vessel recovery can move a released player back to the vessel's old dimension.
        bus.addListener(EventPriority.LOWEST, PlayerEvent.PlayerLoggedInEvent.class, RealmService::onLogin);
        bus.addListener(RealmService::onLogout);
        bus.addListener(RealmService::onStartTracking);
        bus.addListener(RealmService::onRespawn);
        bus.addListener(RealmService::onChangedDimension);
        bus.addListener(RealmService::onStopping);
        bus.addListener((ServerStoppedEvent event) -> {
            STATES.remove(event.getServer());
            RealmRealityCopy.forgetServer(event.getServer());
        });
        bus.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, RealmService::onDamage);
        bus.addListener(EventPriority.LOWEST, LivingDeathEvent.class, RealmService::onDeath);
        RealmCopyProtection.register(bus);
        RealmRewind.register();
    }

    public static boolean toggle(ServerPlayer caster) {
        return toggle(caster, null, false);
    }

    static boolean toggle(ServerPlayer caster, RealmAbility ability, boolean copyReality) {
        if (TimeStopRestrictions.isHeldByAbsoluteStop(caster)) return false;
        State state = state(caster.server);
        Session active = state.casters.get(caster.getUUID());
        if (active != null) {
            if (active.ending != null) return false;
            end(state, active, EndKind.EARLY, true);
            return true;
        }
        ServerLevel realm = caster.server.getLevel(TwohRealm.DIMENSION);
        if (!TwohConfig.enabled() || !caster.isAlive() || caster.isSpectator() || inRealm(caster)
                || realm == null || !TheWorldOverHeavenAddon.isTwoh(caster)
                || state.casts.containsKey(caster.getUUID()) || state.operatorSends.containsKey(caster.getUUID())) {
            return false;
        }
        StandPower power = StandPower.get(caster);
        StandEntity stand = power.getSummonedStandEntity();
        Long cooldown = state.cooldowns.get(caster.getUUID());
        if (stand == null || !stand.isAlive() || (cooldown != null && cooldown > clock(state))
                || power.isAbilityOnCooldown(TwohRealm.ABILITY_NAME)) {
            return false;
        }
        var radius = RealmRadius.snapshot(caster);
        Settings settings = TwohRealm.settings().withRadius(RealmRadius.resolve(radius.preferredRadius(), radius.maxRadius()));
        boolean evolved = radius.absorbedParts() > 0;
        boolean copyRequiresCorpse = copyReality && !evolved;
        copyReality &= evolved;
        BlockPos sourceCenter = caster.blockPosition();
        UUID copyId = copyReality ? UUID.randomUUID() : null;
        RealmRealityCopy.Shape copyShape = copyReality ? selectCopyShape(caster.serverLevel(), sourceCenter,
                realm, Mth.floor(settings.arenaRadius()), copyId.getLeastSignificantBits()) : null;
        if (copyReality && copyShape == null) {
            caster.sendSystemMessage(Component.translatableWithFallback("rotp_twoh.realm.copy_protection_missing",
                    "The Dark Dimension couldn't open: reality cannot be copied right now."));
            LOGGER.warn("Reality Copy preparation rejected: protection_missing source={} at={} destination={}",
                    caster.level().dimension().location(), sourceCenter, realm.dimension().location());
            return false;
        }
        long paid = TwohSoulEnergy.scaledCost(settings.castSouls());
        if (!TwohSoulEnergy.trySpend(caster, paid)) {
            caster.sendSystemMessage(Component.translatable("rotp_twoh.realm.no_souls"));
            return false;
        }
        if (copyRequiresCorpse) {
            caster.displayClientMessage(Component.translatable("rotp_twoh.realm.copy_requires_absorbed_corpse"), true);
        }
        Vec3 centre = allocateCentre(state);
        if (centre == null) {
            TwohSoulEnergy.add(caster, paid);
            return false;
        }
        var reserved = new Arena(copyId == null ? UUID.randomUUID() : copyId, caster.getUUID(), centre,
                settings.arenaRadius(), ReturnPoint.of(caster), Optional.ofNullable(copyShape));
        state.recovery.saveArena(reserved);
        var preview = candidates(caster, realm, settings, Set.of());
        var pose = ability == null || copyShape != null ? null : ability.beginPose(caster, stand);
        Cast cast = new Cast(caster, caster.serverLevel(), caster.position(), stand, pose, settings,
                clock(state), paid, preview, evolved);
        cast.reservedArena = reserved;
        if (copyShape != null) {
            cast.copyJob = new RealmRealityCopy.Job(cast.origin, realm, sourceCenter,
                    BlockPos.containing(reserved.centre()), copyShape, reserved.id());
            cast.copyAbility = ability;
            cast.preparingCopy = true;
        } else {
            ticket(realm, reserved, true);
        }
        state.casts.put(caster.getUUID(), cast);
        if (!cast.preparingCopy) publishCast(cast);
        return true;
    }

    private static void publishCast(Cast cast) {
        RealmCues.gather(cast.caster);
        int[] targets = cast.preview.stream().map(cast.origin::getEntity).filter(Objects::nonNull)
                .mapToInt(Entity::getId).toArray();
        cast.castCue = RealmFxPayload.cast(cast.caster.getId(), cast.origin.getGameTime(),
                CAST_TICKS, (float) cast.settings.pullRadius(), targets, cast.evolved);
        RealmFx.trackingCaster(cast.caster, cast.castCue);
        if (cast.copyJob != null) publishCopy(cast, CopyPhase.START);
    }

    private static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)
                || !(event.getTarget() instanceof ServerPlayer caster)
                || viewer == caster || viewer.serverLevel() != caster.serverLevel() || !caster.isAlive()) return;
        State state = STATES.get(caster.server);
        Cast cast = state == null ? null : state.casts.get(caster.getUUID());
        if (cast == null || cast.origin != viewer.serverLevel()) return;
        RealmFxPayload cue = cast.castCue;
        if (cue != null && cast.origin.getGameTime() - cue.startGameTime() < cue.leadInTicks()) {
            RealmFx.send(viewer, cue);
        }
    }

    private static RealmRealityCopy.Shape selectCopyShape(ServerLevel origin, BlockPos source,
            ServerLevel realm, int arenaRadius, long edgeSeed) {
        if (!(realm instanceof RealmCopyProtection.Installed)) return null;
        var settings = TwohRealm.realityCopySettings();
        return RealmRealityCopy.shape(origin, source, realm, FLOOR_Y, arenaRadius, settings,
                edgeSeed == 0 ? 1 : edgeSeed);
    }

    public static Optional<CopyFrame> realityCopyProgress(ServerPlayer caster) {
        State state = STATES.get(caster.server);
        if (state == null) return Optional.empty();
        Cast forming = state.casts.get(caster.getUUID());
        if (forming != null && forming.copyJob != null) {
            return Optional.of(forming.copyJob.frame(forming.reservedArena.id(),
                    forming.copyJob.remaining() == 0 ? CopyPhase.COMPLETE
                            : forming.copyJob.processed == 0 ? CopyPhase.START : CopyPhase.PROGRESS, -1));
        }
        Session session = state.casters.get(caster.getUUID());
        return session == null || session.cast.copyJob == null ? Optional.empty()
                : Optional.of(copyFrame(session));
    }

    private static void publishCopy(Cast cast, CopyPhase phase) {
        RealmFx.trackingCaster(cast.caster, RealmFxPayload.realityCopy(cast.caster.getId(),
                cast.copyJob.frame(cast.reservedArena.id(), phase, -1)));
    }

    private static CopyFrame copyFrame(Session session) {
        return session.cast.copyJob.frame(session.arena.id(), session.copyPhase, 0);
    }

    private static void publishCopy(Session session) {
        RealmFx.participants(audience(session), RealmFxPayload.realityCopy(session.cast.caster.getId(),
                copyFrame(session)));
    }

    /** Immediate transfer when the planned arrivals are already FULL. The operator command can wait by ticket. */
    public static boolean send(List<ServerPlayer> targets, int seconds) {
        OperatorSend request = prepareOperatorSend(targets, seconds);
        if (request == null) return false;
        Cast cast = request.cast();
        State state = state(cast.caster.server);
        ServerLevel realm = state.server.getLevel(TwohRealm.DIMENSION);
        Vec3 centre = centreForSlot(state.recovery.nextArenaSlot());
        var guests = operatorGuests(request);
        return centre != null && arrivalsReady(cast, realm, guests, centre, false)
                && open(state, cast, realm, guests, request.freeTicks());
    }

    static List<ArrivalSite> immediateArrivals(List<ServerPlayer> targets, int seconds) {
        OperatorSend request = prepareOperatorSend(targets, seconds);
        if (request == null) return List.of();
        Cast cast = request.cast();
        State state = state(cast.caster.server);
        ServerLevel realm = state.server.getLevel(TwohRealm.DIMENSION);
        Vec3 centre = centreForSlot(state.recovery.nextArenaSlot());
        if (centre == null) return List.of();

        Vec3 origin = cast.caster.position();
        var arrivals = new ArrayList<ArrivalSite>();
        arrivals.add(new ArrivalSite(realm, centre));
        for (ServerPlayer guest : operatorGuests(request)) {
            arrivals.add(new ArrivalSite(realm, proposedArrival(cast, guest, origin, centre)));
        }
        return arrivals;
    }

    @Nullable
    private static OperatorSend prepareOperatorSend(List<ServerPlayer> targets, int seconds) {
        if (targets.isEmpty() || seconds < 0 || seconds > 3600) return null;
        ServerPlayer caster = targets.getFirst();
        State state = state(caster.server);
        ServerLevel realm = caster.server.getLevel(TwohRealm.DIMENSION);
        var id = caster.getUUID();
        if (realm == null || !caster.isAlive() || inRealm(caster) || state.casts.containsKey(id)
                || state.casters.containsKey(id) || state.operatorSends.containsKey(id)) {
            return null;
        }
        Settings settings = TwohRealm.settings().withRadius(RealmRadius.resolve(caster));
        Cast cast = new Cast(caster, caster.serverLevel(), caster.position(), null, null, settings,
                clock(state), 0, List.of(), RealmEvolution.absorbedParts(caster) > 0);
        return new OperatorSend(cast, List.copyOf(targets.subList(1, targets.size())),
                seconds == 0 ? freeTicks(caster, settings) : seconds * SECOND, state.server.getTickCount());
    }

    private static List<ServerPlayer> operatorGuests(OperatorSend request) {
        var cast = request.cast();
        double radius = cast.settings.arenaRadius();
        return request.guests().stream().distinct()
                .filter(target -> target != cast.caster && target.serverLevel() == cast.origin && target.isAlive()
                        && !target.isRemoved() && target.distanceToSqr(cast.caster) <= radius * radius)
                .limit(cast.settings.maxPulled()).toList();
    }

    private static boolean queueOperatorSend(List<ServerPlayer> targets, int seconds) {
        OperatorSend request = prepareOperatorSend(targets, seconds);
        if (request == null) return false;
        Cast cast = request.cast();
        State state = state(cast.caster.server);
        ServerLevel realm = state.server.getLevel(TwohRealm.DIMENSION);
        Vec3 centre = allocateCentre(state);
        if (centre == null) return false;
        var arena = new Arena(UUID.randomUUID(), cast.caster.getUUID(), centre, cast.settings.arenaRadius(),
                ReturnPoint.of(cast.caster));
        cast.reservedArena = arena;
        // Let the vanilla chunk scheduler work while players stay in their source level.
        ticket(realm, arena, true);
        state.operatorSends.put(cast.caster.getUUID(), request);
        return true;
    }

    private static void tickOperatorSends(State state, ServerLevel realm) {
        for (var request : List.copyOf(state.operatorSends.values())) {
            Cast cast = request.cast();
            ServerPlayer caster = cast.caster;
            if (caster.isRemoved() || !caster.isAlive() || caster.serverLevel() != cast.origin
                    || caster.connection == null || !caster.connection.isAcceptingMessages()) {
                cancelOperatorSend(state, caster);
                continue;
            }
            int elapsed = state.server.getTickCount() - request.queuedAtTick();
            if (elapsed == 0) continue;
            var centre = cast.reservedArena.centre();
            var origin = caster.position();
            var guests = operatorGuests(request);
            if (!arrivalsReady(cast, realm, guests, centre, false) || !RealmArrivalChunks.ready(realm, centre)
                    || guests.stream().anyMatch(player ->
                            !RealmArrivalChunks.ready(realm, proposedArrival(cast, player, origin, centre)))) {
                if (elapsed >= OPERATOR_PREP_TICKS) {
                    cancelOperatorSend(state, caster);
                    operatorSendFailed(caster);
                }
                continue;
            }

            state.operatorSends.remove(caster.getUUID());
            cast.originAtPress = origin;
            if (!open(state, cast, realm, guests, request.freeTicks())) {
                ticket(realm, cast.reservedArena, false);
                state.recovery.removeArena(cast.reservedArena.id());
                operatorSendFailed(caster);
            }
            break;
        }
    }

    private static boolean cancelOperatorSend(State state, ServerPlayer caster) {
        OperatorSend pending = state.operatorSends.remove(caster.getUUID());
        if (pending == null) return false;
        ServerLevel realm = state.server.getLevel(TwohRealm.DIMENSION);
        if (realm != null) ticket(realm, pending.cast().reservedArena, false);
        return true;
    }

    private static void operatorSendFailed(ServerPlayer player) {
        player.sendSystemMessage(Component.translatableWithFallback("rotp_twoh.realm.send_unavailable",
                "The Dark Dimension is not ready yet."));
    }

    public static boolean back(ServerPlayer target) {
        State state = state(target.server);
        if (cancelOperatorSend(state, target)) return true;
        PendingReturn pending = state.pendingReturns.get(target.getUUID());
        if (pending != null && pending.home == null) state.pendingReturns.remove(target.getUUID());
        Session session = state.casters.get(target.getUUID());
        if (session != null) {
            end(state, session, EndKind.ABRUPT, false);
            return true;
        }
        Seat seat = state.guests.get(target.getUUID());
        return seat != null ? returnWhenLoaded(state, target, seat.session.arena.id(), seat.point, seat)
                : inRealm(target) && recoverPlayer(state, target);
    }

    public static Optional<UUID> ownSessionId(ServerPlayer caster) {
        return Optional.ofNullable(ownSession(caster)).map(session -> session.arena.id());
    }

    public static boolean isCasterRealmTransfer(ServerPlayer caster) {
        State state = STATES.get(caster.server);
        return state != null && state.moving.contains(caster.getUUID()) && state.casters.containsKey(caster.getUUID());
    }

    public static boolean canAdmitSummonedTrace(ServerPlayer caster, LivingEntity target, Vec3 destination) {
        State state = STATES.get(caster.server);
        Session session = ownSession(caster);
        return session != null && session.ending == null && target.level() != session.realm && target.isAlive()
                && !target.isSpectator() && !(target instanceof ArmorStand || target instanceof StandEntity)
                && !state.guests.containsKey(target.getUUID()) && !state.casters.containsKey(target.getUUID())
                && (!(target instanceof ServerPlayer player) || session.cast.settings.allowPlayers() && !player.isCreative())
                && inside(session.arena, destination);
    }

    @Nullable
    public static Entity admitSummonedTrace(ServerPlayer caster, LivingEntity target, Vec3 destination) {
        if (!canAdmitSummonedTrace(caster, target, destination)) {
            return null;
        }
        State state = state(caster.server);
        Session session = ownSession(caster);
        UUID targetId = target.getUUID();
        TraceArrival waiting = session.traceArrivals.get(targetId);
        if (!RealmArrivalChunks.loaded(session.realm, destination, target)) {
            if (waiting == null || waiting.target != target || waiting.source != target.level()
                    || waiting.chunks.expired() || !waiting.chunks.covers(session.realm, destination)) {
                if (waiting != null) waiting.chunks.close();
                session.traceArrivals.put(targetId, new TraceArrival(target, target.level(),
                        RealmArrivalChunks.hold(session.realm, destination)));
            }
            // The overwrite must return its moved entity synchronously. A cold attempt is refunded and can be retried.
            return null;
        }
        if (waiting != null) {
            session.traceArrivals.remove(targetId);
            waiting.chunks.close();
        }
        ReturnPoint point = ReturnPoint.of(target);
        state.recovery.setReturn(target, session.arena.id(), point);
        Entity arrived = move(state, target, session.realm, destination, point.yaw(), point.pitch());
        if (arrived == null || arrived.level() != session.realm || !arrived.isAddedToLevel()) {
            state.recovery.clearReturn(target, session.arena.id());
            return null;
        }
        var seat = new Seat(session, arrived, point);
        session.members.put(arrived.getUUID(), seat);
        state.guests.put(arrived.getUUID(), seat);
        if (arrived instanceof ServerPlayer player) {
            int freeSeconds = (int) Math.ceilDiv(Math.max(0, session.opened + session.freeTicks - clock(state)), SECOND);
            RealmFx.send(player, sessionCue(session, freeSeconds));
            if (session.paidSeconds > 0) {
                RealmFx.send(player, RealmFxPayload.overtime(session.realm.getGameTime()));
            }
        }
        return arrived;
    }

    public static double ownArenaRadius(ServerPlayer caster) {
        Session session = ownSession(caster);
        return session == null ? 0 : session.arena.radius();
    }

    public static Optional<TwohRealm.ArenaGeometry> ownArena(ServerPlayer caster) {
        Session session = ownSession(caster);
        return session == null ? Optional.empty()
                : Optional.of(new TwohRealm.ArenaGeometry(session.arena.centre(), session.arena.radius()));
    }

    private static Session ownSession(ServerPlayer caster) {
        State state = STATES.get(caster.server);
        Session session = state == null ? null : state.casters.get(caster.getUUID());
        return session != null && caster.isAlive() && inRealm(caster) && inside(session.arena, caster.position())
                ? session : null;
    }

    public static boolean isInsideOwnRealm(ServerPlayer caster, Entity target) {
        Session session = ownSession(caster);
        return session != null && target.isAlive() && target.level() == caster.level()
                && inside(session.arena, target.position());
    }

    /** From the call for its end until everybody is home, {@link #END_TICKS} later. */
    public static boolean isOwnRealmClosing(ServerPlayer caster) {
        Session session = ownSession(caster);
        return session != null && session.ending != null;
    }

    public static boolean isInSession(Entity entity, UUID id) {
        if (!(entity.level() instanceof ServerLevel level) || !inRealm(entity) || !entity.isAlive()) return false;
        State state = STATES.get(level.getServer());
        Session session = state == null ? null : state.sessions.get(id);
        return session != null && inside(session.arena, entity.position());
    }

    public static boolean isSessionLive(MinecraftServer server, UUID id) {
        State state = STATES.get(server);
        return state != null && state.sessions.containsKey(id);
    }

    public static Optional<TwohRealm.ArenaGeometry> geometry(MinecraftServer server, UUID id) {
        return Optional.ofNullable(session(server, id))
                .map(active -> new TwohRealm.ArenaGeometry(active.arena.centre(), active.arena.radius()));
    }

    public static Optional<RealmEnvironment> environment(MinecraftServer server, UUID id) {
        return Optional.ofNullable(session(server, id)).map(active -> active.environment);
    }

    public static Optional<TwohRealm.ArenaGeometry> ruleGeometry(ServerLevel level, UUID id) {
        Session active = session(level.getServer(), id);
        if (active == null || active.realm != level) return Optional.empty();
        return Optional.of(new TwohRealm.ArenaGeometry(active.arena.centre(), active.arena.radius()));
    }

    public static boolean containsRulePosition(ServerLevel level, BlockPos pos, UUID id) {
        Session active = session(level.getServer(), id);
        return active != null && active.realm == level && containsColumn(active.arena, Vec3.atCenterOf(pos));
    }

    private static Session session(MinecraftServer server, UUID id) {
        State state = STATES.get(server);
        return state == null ? null : state.sessions.get(id);
    }

    /** True while a live session holds this place of the realm. */
    public static boolean isOpen(ServerLevel level, Vec3 at) {
        return arenaOwnerAt(level, at) != null;
    }

    /** Whether this block is of an arena that is open, or of one whose ground is just being copied. Server side. */
    static boolean isGroundInUse(ServerLevel realm, BlockPos pos) {
        State state = STATES.get(realm.getServer());
        if (state == null) return false;
        Vec3 at = Vec3.atCenterOf(pos);
        for (Session session : state.sessions.values()) {
            if (containsColumn(session.arena, at)) return true;
        }
        for (Cast cast : state.casts.values()) {
            if (cast.copyJob != null && !cast.preparingCopy && containsColumn(cast.reservedArena, at)) return true;
        }
        return false;
    }

    /**
     * Whether this being or thing is alive in an arena that is open, or was in there at this moment and is gone since, so that a rewind
     * to it would bring it back in. Server side.
     *
     * @param level      where it is or was, which may be its home while it is in there
     * @param momentTick game time in ticks
     */
    static boolean isKeptByArena(ServerLevel level, UUID id, long momentTick) {
        State state = STATES.get(level.getServer());
        ServerLevel realm = state == null || state.sessions.isEmpty() ? null : state.server.getLevel(TwohRealm.DIMENSION);
        if (realm == null) return false;
        Entity inside = realm.getEntity(id);
        if (inside != null && inside.isAlive()) return isOpen(realm, inside.position());
        return level == realm && state.sessions.values().stream().anyMatch(session -> session.opened <= momentTick);
    }

    /** The arena here has ended and given everybody back: nothing left in it is ever reached again. */
    public static boolean isSpent(ServerLevel level, Vec3 at) {
        return level.dimension().equals(TwohRealm.DIMENSION) && arenaAt(level, at) == null;
    }

    /** Whether this goes home as it is when its arena closes. Of all else that does not end with the arena only items do. Server side. */
    public static boolean isEvacuated(Entity entity) {
        return !(entity instanceof StandEntity) && (entity instanceof ItemEntity || entity instanceof ExperienceOrb
                || entity instanceof LivingEntity || WriteLog.madeToLast(entity.getServer(), entity.getUUID()));
    }

    /** Where whoever stands here goes once the arena closes: to his own entrance, else to its caster's. */
    @Nullable
    public static ReturnPoint wayOut(ServerLevel level, Vec3 at, @Nullable Entity entity) {
        Arena arena = level.dimension().equals(TwohRealm.DIMENSION) ? arenaAt(level, at) : null;
        if (arena == null) return null;
        return Optional.ofNullable(entity).flatMap(guest -> state(level.getServer()).recovery.returnFor(guest, arena.id()))
                .orElse(arena.casterReturn());
    }

    /**
     * The same for a being that is a thing by now. A player's own entrance is known only while he is online. The entrance of any other
     * being is still known when its arena is gone. Server side.
     */
    @Nullable
    public static ReturnPoint wayOut(ServerLevel level, Vec3 at, UUID being) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(being);
        if (player != null) return wayOut(level, at, player);
        if (!level.dimension().equals(TwohRealm.DIMENSION)) return null;
        RealmRecovery recovery = state(level.getServer()).recovery;
        Arena arena = arenaAt(level, at);
        if (arena == null) return recovery.returnFor(being).map(RealmRecovery.ParticipantReturn::point).orElse(null);
        return recovery.returnFor(being, arena.id()).orElse(arena.casterReturn());
    }

    /** The place a way out leads to now; without one, or into a world that is gone, it is the world spawn. */
    public static ArrivalSite home(MinecraftServer server, @Nullable ReturnPoint wayOut) {
        return returnSite(state(server), wayOut);
    }

    /** Loads a home that nobody is near to, without waiting for it. */
    public static void warm(ArrivalSite home) {
        RealmArrivalChunks.hold(home.level, home.position);
    }

    /** An undo has brought him home, so the way out he had is used up. */
    public static void cameHome(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level) || inRealm(entity)) return;
        RealmRecovery recovery = state(level.getServer()).recovery;
        recovery.returnFor(entity).ifPresent(old -> recovery.clearReturn(entity, old.sessionId()));
    }

    /** The arena that has this place, open or not yet given back; null when there is none. */
    @Nullable
    static Arena arenaAt(ServerLevel level, Vec3 at) {
        for (Arena arena : state(level.getServer()).recovery.arenas()) {
            if (containsColumn(arena, at)) return arena;
        }
        return null;
    }

    static UUID arenaOwnerAt(ServerLevel level, Vec3 at) {
        State state = STATES.get(level.getServer());
        if (state == null || !level.dimension().equals(TwohRealm.DIMENSION)) return null;
        for (Session session : state.sessions.values()) {
            if (containsColumn(session.arena, at)) return session.arena.caster();
        }
        return null;
    }

    public static boolean blink(ServerPlayer caster, Entity performer, LivingEntity target, Vec3 to) {
        Session session = ownSession(caster);
        if (session == null || !TwohRealm.settings().homeField() || !TwohRealm.settings().instantStep()
                || !isInsideOwnRealm(caster, target) || !(performer instanceof StandEntity stand)
                || stand.getUser() != caster || stand.level() != caster.level() || !inside(session.arena, to)
                || !caster.level().getWorldBorder().isWithinBounds(BlockPos.containing(to))
                || !caster.level().noCollision(stand, stand.getBoundingBox().move(to.subtract(stand.position())))) {
            return false;
        }
        Vec3 from = stand.position();
        stand.teleportTo(to.x, to.y, to.z);
        stand.lookAtPos(target.getEyePosition(), true);
        stand.resetManualOffset();
        stand.setDeltaMovement(Vec3.ZERO);
        RealmFx.participants(audience(session), RealmFxPayload.blink(stand.getId(), from, to, target.getId()));
        return true;
    }

    public static boolean onReturnToZero(ServerPlayer requiem) {
        var power = StandPower.get(requiem);
        return power != null && power.getPowerType() != null && power.getMoveset().abilities.values().stream()
                .anyMatch(ability -> ZeroingSpectatorAccess.isZeroingAbility(power, ability))
                && escapeOnSuccessfulZeroing(requiem);
    }

    /** Called by the dispatcher of a successful Return to Zero after its own checks/payment. */
    public static boolean escapeOnSuccessfulZeroing(ServerPlayer requiem) {
        return escapeFormingRealm(requiem).isPresent();
    }

    public static Optional<UUID> escapeFormingRealm(ServerPlayer requiem) {
        State state = STATES.get(requiem.server);
        if (state == null || inRealm(requiem)) return Optional.empty();
        UUID firstCaster = null;
        long now = clock(state);
        for (Cast cast : state.casts.values()) {
            // Copy preparation precedes the cast cue. Loading the landing site cannot extend the cue.
            long elapsed = now - cast.started;
            if (cast.origin == requiem.level() && cast.castCue != null && elapsed >= 0 && elapsed < CAST_TICKS
                    && ZeroingContest.mayStop(requiem, cast.caster.getUUID(), () -> true)
                    && cast.preview.remove(requiem.getUUID())) {
                cast.excluded.add(requiem.getUUID());
                countered(cast.caster);
                if (firstCaster == null) firstCaster = cast.caster.getUUID();
            }
        }
        return Optional.ofNullable(firstCaster);
    }

    public static long overtimeCost(int second, int base, int stepSeconds) {
        return TwohOvertimePricing.rate(base, stepSeconds, second);
    }


    private static void onStopAdded(TimeStopLifecycleEvent.Added event) {
        if (!event.getInstance().absolute()) return;
        State state = STATES.get(event.getLevel().getServer());
        if (state == null) return;
        for (Cast cast : List.copyOf(state.casts.values())) {
            if (cast.origin == event.getLevel() && TimeStopRestrictions.isHeldByAbsoluteStop(cast.caster)) {
                cancel(state, cast);
            }
        }
    }

    private static void tick(ServerTickEvent.Post event) {
        State state = state(event.getServer());
        state.transfers.tick(state.server.getTickCount());
        ServerLevel realm = state.server.getLevel(TwohRealm.DIMENSION);
        if (realm == null) {
            drainPendingReturns(state);
            return;
        }
        RealmRealityCopy.finishReplacements(realm);
        drainJoined(state);
        drainPendingReturns(state);
        state.pendingCopyOccupants.values().removeIf(entity -> entity.level() != realm || entity.isRemoved()
                || (!(entity instanceof ServerPlayer) && realm.getEntity(entity.getUUID()) != null));
        RealmCopyBudget copyBudget = new RealmCopyBudget(TwohRealm.realityCopySettings());
        List<Cast> copyWork = new ArrayList<>();
        long now = clock(state);
        tickOperatorSends(state, realm);
        state.cooldowns.values().removeIf(until -> until <= now);
        for (Cast cast : List.copyOf(state.casts.values())) {
            StandPower power = StandPower.get(cast.caster);
            boolean lostPose = cast.pose != null && LivingComponentAction.getComponent(cast.stand).getAction() != cast.pose;
            if (!cast.caster.isAlive() || cast.caster.level() != cast.origin
                    || TimeStopRestrictions.isHeldByAbsoluteStop(cast.caster)
                    || power == null || power.getSummonedStandEntity() != cast.stand || !cast.stand.isAlive()
                    || lostPose && now - cast.started < CAST_TICKS) {
                cancel(state, cast);
                continue;
            }
            if (cast.preparingCopy) {
                if (!cast.copyJob.chunksReady()) {
                    if (now - cast.started >= COPY_PREP_TICKS) {
                        reportCopyTimeout(cast, now - cast.started);
                        cancel(state, cast);
                    }
                    continue;
                }
                ticket(realm, cast.reservedArena, true);
                cast.copyJob.releaseDestination();
                cast.preparingCopy = false;
                cast.started = now;
                cast.pose = cast.copyAbility == null ? null : cast.copyAbility.beginPose(cast.caster, cast.stand);
                publishCast(cast);
            }
            if (cast.copyJob != null && cast.copyJob.remaining() > 0) {
                copyWork.add(cast);
            }
        }
        for (Session session : List.copyOf(state.sessions.values())) {
            tickSession(state, session, now);
        }
        if (!copyWork.isEmpty()) {
            int startingJob = Math.floorMod(state.copyTurn++, copyWork.size());
            for (int i = 0; i < copyWork.size(); i++) {
                var slice = copyBudget.slice(copyWork.size() - i);
                if (slice == null) break;
                Cast cast = copyWork.get((startingJob + i) % copyWork.size());
                int completed = stepCopy(state, cast, slice);
                copyBudget.charge(slice, completed);
                if (cast.copyJob.remaining() == 0) {
                    cast.copyCompletedAt = now;
                    releaseCopySource(cast);
                    publishCopy(cast, CopyPhase.COMPLETE);
                } else if (completed > 0) {
                    publishCopy(cast, CopyPhase.PROGRESS);
                }
            }
        }
        for (Cast cast : List.copyOf(state.casts.values())) {
            if (cast.preparingCopy || now - cast.started < CAST_TICKS
                    || cast.copyJob != null && (cast.copyJob.remaining() > 0 || now == cast.copyCompletedAt)) continue;
            List<LivingEntity> pulled = candidates(cast.caster, realm, cast.settings, cast.excluded);
            if (!arrivalsReady(cast, realm, pulled, cast.reservedArena.centre(), true)) {
                if (cast.arrivalWait < 0) cast.arrivalWait = now;
                if (now - cast.arrivalWait >= COPY_PREP_TICKS) cancel(state, cast);
                continue;
            }
            if (open(state, cast, realm, pulled, freeTicks(cast.caster, cast.settings))) {
                state.casts.remove(cast.caster.getUUID());
                clearPose(cast);
            } else {
                cancel(state, cast);
            }
        }
        recoverArenas(state, realm, copyBudget);
        forgetEnded(state);
    }

    private static int stepCopy(State state, Cast cast, RealmCopyBudget.Slice slice) {
        var job = cast.copyJob;
        if (job.geometryDone()) return job.lightingStep(slice.cells(), slice.deadline());
        List<Entity> occupants = extraCopyOccupants(state, cast);
        return job.groundDone() ? job.buildingStep(slice.cells(), slice.deadline(), occupants)
                : job.groundStep(slice.cells(), slice.deadline(), occupants);
    }

    private static boolean arrivalsReady(Cast cast, ServerLevel realm, List<? extends LivingEntity> pulled,
            Vec3 centre, boolean waitForSending) {
        Vec3 origin = cast.caster.position();
        Vec3 casterDestination = proposedArrival(cast, cast.caster, origin, centre);
        if (!arrivalReady(realm, casterDestination, cast.caster, waitForSending)) return false;
        for (LivingEntity entity : pulled) {
            Vec3 destination = proposedArrival(cast, entity, origin, centre);
            if (!arrivalReady(realm, destination, entity, waitForSending)) return false;
        }
        return true;
    }

    private static boolean arrivalReady(ServerLevel realm, Vec3 destination, LivingEntity entity,
            boolean waitForSending) {
        return RealmArrivalChunks.loaded(realm, destination, entity)
                && (!waitForSending || !(entity instanceof ServerPlayer player)
                    || !RealmSeamlessTransfer.supported(player) || RealmArrivalChunks.ready(realm, destination));
    }


    private static List<Entity> extraCopyOccupants(State state, Cast cast) {
        List<Entity> occupants = new ArrayList<>();
        ServerLevel realm = cast.copyJob.realm;
        if (state.pendingCopyOccupants.isEmpty() && realm.players().isEmpty()) return occupants;
        BlockPos center = cast.copyJob.arenaCenter;
        int radius = cast.copyJob.shape.radius();
        AABB footprint = new AABB(center.getX() - radius, cast.copyJob.realm.getMinBuildHeight(),
                center.getZ() - radius, center.getX() + radius + 1, cast.copyJob.realm.getMaxBuildHeight(),
                center.getZ() + radius + 1).inflate(1, 0, 1);
        for (Entity entity : state.pendingCopyOccupants.values()) {
            if (footprint.intersects(entity.getBoundingBox())) addCopyOccupant(realm, entity, occupants);
        }
        for (ServerPlayer player : realm.players()) {
            if (footprint.intersects(player.getBoundingBox())) addCopyOccupant(realm, player, occupants);
        }
        return occupants;
    }

    private static void addCopyOccupant(ServerLevel level, Entity entity, List<Entity> occupants) {
        if (entity.level() == level && !entity.isRemoved() && !entity.isSpectator()
                && (entity instanceof ServerPlayer || level.getEntity(entity.getUUID()) == null)
                && !occupants.contains(entity)) occupants.add(entity);
    }

    private static List<LivingEntity> candidates(ServerPlayer caster, ServerLevel realm, Settings settings,
            Set<UUID> excluded) {
        double radius = settings.pullRadius();
        return caster.serverLevel().getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(radius),
                entity -> entity != caster && entity.isAlive() && !excluded.contains(entity.getUUID())
                        && !(entity instanceof ArmorStand || entity instanceof StandEntity)
                        && (!(entity instanceof ServerPlayer player)
                                || settings.allowPlayers() && !player.isCreative() && !player.isSpectator())
                        && entity.canChangeDimensions(entity.level(), realm) && caster.distanceToSqr(entity) <= radius * radius)
                .stream().sorted(Comparator.comparingDouble(caster::distanceToSqr)).limit(settings.maxPulled()).toList();
    }

    private static int freeTicks(ServerPlayer caster, Settings settings) {
        return Math.max(SECOND, TwohCorpsePower.of(caster).realmFreeTicks() + (settings.seconds() - 45) * SECOND);
    }

    private static boolean open(State state, Cast cast, ServerLevel realm, List<? extends LivingEntity> pulled,
            int freeTicks) {
        Arena arena = cast.reservedArena;
        if (arena == null) {
            Vec3 freeCentre = allocateCentre(state);
            if (freeCentre == null) return false;
            arena = new Arena(UUID.randomUUID(), cast.caster.getUUID(), freeCentre, cast.settings.arenaRadius(),
                    ReturnPoint.of(cast.caster));
            ticket(realm, arena, true);
            state.recovery.saveArena(arena);
        } else {
            arena = new Arena(arena.id(), arena.caster(), arena.centre(), arena.radius(),
                    ReturnPoint.of(cast.caster), arena.realityCopy());
            state.recovery.saveArena(arena);
        }
        Vec3 centre = arena.centre();
        state.recovery.setReturn(cast.caster, arena.id(), arena.casterReturn());
        Session session = new Session(cast, arena, realm, clock(state), freeTicks);
        state.sessions.put(arena.id(), session);
        state.casters.put(cast.caster.getUUID(), session);
        Vec3 origin = cast.caster.position();
        Vec3 anchor = centre;
        if (cast.copyJob == null) {
            // As a group, lift everybody enough to keep the lowest member above the realm floor.
            double lowest = origin.y;
            for (LivingEntity entity : pulled) lowest = Math.min(lowest, entity.getY());
            anchor = centre.add(0, origin.y - lowest, 0);
        }
        Vec3 casterArrival = arrival(session, cast.caster, proposedArrival(cast, cast.caster, origin, anchor));
        if (casterArrival == null
                || move(state, cast.caster, realm, casterArrival, cast.caster.getYRot(), cast.caster.getXRot()) == null) {
            state.recovery.clearReturn(cast.caster, arena.id());
            forget(state, session);
            if (cast.reservedArena == null) {
                ticket(realm, arena, false);
                state.recovery.removeArena(arena.id());
            }
            return false;
        }
        for (LivingEntity entity : pulled) {
            ReturnPoint point = ReturnPoint.of(entity);
            Vec3 arrival = arrival(session, entity, proposedArrival(cast, entity, origin, anchor));
            if (arrival == null) continue;
            state.recovery.setReturn(entity, arena.id(), point);
            Entity arrived = move(state, entity, realm, arrival, point.yaw(), point.pitch());
            if (arrived != null) {
                var seat = new Seat(session, arrived, point);
                session.members.put(arrived.getUUID(), seat);
                state.guests.put(arrived.getUUID(), seat);
            } else {
                state.recovery.clearReturn(entity, arena.id());
            }
        }
        TwohRealm.worldRuleHooks().opened(cast.caster, arena.id());
        TwohRealm.integration().opened(state.server, arena.id(), cast.caster, centre, arena.radius());
        RealmFx.participants(audience(session), sessionCue(session, (freeTicks + SECOND - 1) / SECOND));
        if (cast.copyJob != null) {
            session.copyPhase = CopyPhase.COMPLETE;
            publishCopy(session);
        }
        syncRift(session);
        return true;
    }

    private static RealmFxPayload sessionCue(Session session, int freeSeconds) {
        Cast cast = session.cast;
        Vec3 centre = session.arena.centre();
        return RealmFxPayload.session(centre.x, centre.z, (float) session.arena.radius(), FLOOR_Y,
                cast.caster.getId(), session.realm.getGameTime(), freeSeconds,
                TwohRealm.integration().ruleIndices(cast.caster.server, session.arena.id()),
                homeFlags(cast.settings, cast.caster), cast.evolved);
    }

    private static Vec3 proposedArrival(Cast cast, LivingEntity entity, Vec3 origin, Vec3 anchor) {
        if (cast.copyJob != null) {
            return Vec3.atLowerCornerOf(cast.copyJob.arenaCenter)
                    .add(entity.position().subtract(Vec3.atLowerCornerOf(cast.copyJob.sourceCenter)));
        }
        return anchor.add(entity.position().subtract(origin));
    }

    private static Vec3 arrival(Session session, LivingEntity entity, Vec3 proposed) {
        if (session.cast.copyJob == null) return proposed;
        double floor = FLOOR_Y - session.cast.copyJob.shape.depth();
        if (proposed.y < floor) proposed = new Vec3(proposed.x, floor, proposed.z);
        for (int lift = 0; proposed.y + lift + entity.getBbHeight() < session.realm.getMaxBuildHeight(); lift++) {
            Vec3 position = proposed.add(0, lift, 0);
            if (inside(session.arena, position) && session.realm.noCollision(entity,
                    entity.getBoundingBox().move(position.subtract(entity.position())))) return position;
        }
        return null;
    }

    private static Vec3 allocateCentre(State state) {
        return centreForSlot(state.recovery.allocateArenaSlot());
    }

    /** Null beyond the last place. */
    @Nullable
    static Vec3 centreForSlot(long slot) {
        // The sequence survives restarts so a new session never reuses a modified cell. RealmGround goes by the same grid.
        long row = slot / CELLS_PER_ROW;
        return row >= CELLS_PER_ROW ? null : new Vec3((slot % CELLS_PER_ROW) * CELL_SIZE + 8.5, FLOOR_Y,
                row * CELL_SIZE + 8.5);
    }

    private static void tickSession(State state, Session session, long now) {
        session.traceArrivals.values().removeIf(arrival -> {
            if (arrival.target.isAlive() && !arrival.target.isRemoved() && arrival.target.level() == arrival.source
                    && !arrival.chunks.expired()) return false;
            arrival.chunks.close();
            return true;
        });
        ServerPlayer caster = session.cast.caster;
        boolean gone = session.abort || !caster.isAlive() || caster.isRemoved() || caster.level() != session.realm
                || !inside(session.arena, caster.position())
                || (session.cast.requiresTwoh && !TheWorldOverHeavenAddon.isTwoh(caster));
        if (gone) {
            end(state, session, EndKind.ABRUPT, false);
            if (!state.sessions.containsKey(session.arena.id())) return;
        } else {
            RealmHomeField.tick(caster);
            if (now % SECOND == 0) syncRift(session);
        }
        if (session.ending != null) {
            // nobody goes home before the homes are loaded by ticket (H1-D25); the seamless send then gets its grace
            long late = now - session.returnsAt;
            boolean loaded = homesLoaded(state, session);
            if (late >= 0 && (loaded && (session.ending == EndKind.ABRUPT || late >= RETURN_PREP_GRACE_TICKS
                    || returnsReady(state, session)) || late >= RETURN_LOAD_LIMIT_TICKS)) {
                finish(state, session);
            }
            return;
        }
        long elapsed = now - session.opened;
        if (elapsed == 10) {
            RealmCues.voice(caster, "realm", false, 0, audience(session), List.of(), null);
        }
        if (elapsed < session.freeTicks) return;
        Settings settings = session.cast.settings;
        if (!TwohOvertimePreferences.get(caster).autoRealmOvertime()
                || elapsed - session.freeTicks >= settings.overtimeMaxSeconds() * (long) SECOND) {
            end(state, session, EndKind.EARLY, false);
            return;
        }
        int second = (int) ((elapsed - session.freeTicks) / SECOND);
        if (second != session.paidSeconds) return;
        long cost = TwohSoulEnergy.scaledCost(overtimeCost(second, settings.overtimeBase(), settings.overtimeDoublingSeconds()));
        if (!TwohSoulEnergy.trySpend(caster, cost)) {
            end(state, session, EndKind.EXHAUSTED, false);
            return;
        }
        if (session.paidSeconds++ == 0) {
            RealmFx.participants(audience(session), RealmFxPayload.overtime(session.realm.getGameTime()));
        }
    }

    private static long prorate(long payment, long ticks, int total) {
        return payment / total * ticks + payment % total * ticks / total;
    }

    private static void cancel(State state, Cast cast) {
        if (state.casts.remove(cast.caster.getUUID(), cast)) {
            if (cast.reservedArena != null) {
                releaseCopySource(cast);
                if (cast.preparingCopy) {
                    cast.copyJob.releaseDestination();
                    state.recovery.removeArena(cast.reservedArena.id());
                } else if (cast.copyJob != null || !giveUpUnused(state, cast.reservedArena)) {
                    state.stale.put(cast.reservedArena.id(), cast.reservedArena);
                }
                if (cast.copyJob != null) publishCopy(cast, CopyPhase.CANCEL);
            }
            clearPose(cast);
            TwohSoulEnergy.add(cast.caster, cast.paid);
            if (!TimeStopRestrictions.isHeldByAbsoluteStop(cast.caster)) cooldown(state, cast.caster, 60);
            RealmFx.trackingCaster(cast.caster, RealmFxPayload.cancel(cast.caster.getId()));
        }
    }

    /**
     * The arena of a cast that never opened, in a place where nothing has ever been: there is nothing to recover, and its chunks are not
     * to be loaded for that.
     *
     * @return false when somebody or something has got in there all the same
     */
    private static boolean giveUpUnused(State state, Arena arena) {
        ServerLevel realm = state.server.getLevel(TwohRealm.DIMENSION);
        if (realm == null || !arenaEntities(realm, arena).isEmpty()) return false;
        ticket(realm, arena, false);
        state.recovery.removeArena(arena.id());
        return true;
    }

    private static void releaseCopySource(Cast cast) {
        if (cast.copyJob != null) cast.copyJob.releaseSource();
    }

    private static void reportCopyTimeout(Cast cast, long elapsed) {
        var job = cast.copyJob;
        var source = job.missingSourceChunks();
        var destination = job.missingDestinationChunks();
        cast.caster.sendSystemMessage(Component.translatableWithFallback("rotp_twoh.realm.copy_preparation_timeout",
                "The terrain around you wasn't ready; the Dark Dimension did not open."));
        LOGGER.warn("Reality Copy prep_timeout session={} elapsed={} radius={} ticket=rotp_twoh_copy_preparation level=33 "
                        + "source={} at={} {} destination={} at={} {}",
                cast.reservedArena.id(), elapsed, job.shape.radius(), job.sourceLevel.dimension().location(), job.sourceCenter,
                source, job.realm.dimension().location(), job.arenaCenter, destination);
    }

    private static void clearPose(Cast cast) {
        if (cast.pose == null) return;
        var component = LivingComponentAction.getComponent(cast.stand);
        if (component.getAction() == cast.pose) {
            component.setAction(null, cast.caster, SyncType.TRACKING_AND_SELF);
        }
    }

    private static void end(State state, Session session, EndKind kind, boolean voluntary) {
        end(state, session, kind, voluntary, false);
    }

    /** Prepare homes by ticket. Closing the session can hand cold homes to individual return attempts. */
    private static void end(State state, Session session, EndKind kind, boolean voluntary, boolean immediate) {
        if (session.ending != null && kind != EndKind.ABRUPT) return;
        if (session.ending == EndKind.ABRUPT) {
            if (immediate) finish(state, session);
            return;
        }
        session.ending = kind;
        session.traceArrivals.values().forEach(arrival -> arrival.chunks.close());
        session.traceArrivals.clear();
        long now = clock(state);
        int delay = kind == EndKind.ABRUPT ? 0 : END_TICKS;
        session.returnsAt = now + delay;
        if (!state.stopping) prepareReturns(state, session);
        if (voluntary && now - session.opened < session.freeTicks) {
            TwohSoulEnergy.add(session.cast.caster, prorate(session.cast.paid,
                    session.freeTicks - (now - session.opened), session.freeTicks));
        }
        List<ServerPlayer> players = audience(session);
        RealmFx.participants(players, RealmFxPayload.end(kind, session.realm.getGameTime(), delay));
        if (kind == EndKind.ABRUPT) {
            if (immediate || homesLoaded(state, session)) finish(state, session);
        } else {
            var points = new ArrayList<ReturnPoint>();
            points.add(session.arena.casterReturn());
            session.members.values().forEach(seat -> points.add(seat.point));
            RealmCues.voice(session.cast.caster, kind == EndKind.EARLY ? "realm_close" : "realm_collapse",
                    true, 0, players, points, session.arena.casterReturn());
        }
    }

    private static void prepareReturns(State state, Session session) {
        var points = new ArrayList<ReturnPoint>();
        points.add(session.arena.casterReturn());
        session.members.values().forEach(seat -> points.add(seat.point));
        for (ReturnPoint point : points) {
            ArrivalSite site = returnSite(state, point);
            var key = new ReturnChunk(site.level, new ChunkPos(BlockPos.containing(site.position)));
            session.returnChunks.computeIfAbsent(key, ignored -> RealmArrivalChunks.hold(site.level, site.position));
        }
    }

    private static boolean returnsReady(State state, Session session) {
        if (!playerReturnReady(state, session.cast.caster, session.arena.casterReturn())) return false;
        for (Seat seat : session.members.values()) {
            if (seat.entity instanceof ServerPlayer player && player.isAlive() && player.serverLevel() == session.realm
                    && !playerReturnReady(state, player, seat.point)) return false;
        }
        return true;
    }

    /** The home of everyone still to go back (the caster, the members) is loaded chunks (H1-D25). */
    private static boolean homesLoaded(State state, Session session) {
        ServerPlayer caster = session.cast.caster;
        if (caster.isAlive() && inRealm(caster) && !homeLoaded(state, session.arena.casterReturn(), caster)) {
            return false;
        }
        for (Seat seat : session.members.values()) {
            if (seat.entity.isAlive() && inRealm(seat.entity) && !homeLoaded(state, seat.point, seat.entity)) return false;
        }
        return true;
    }

    private static boolean homeLoaded(State state, ReturnPoint point, Entity returner) {
        ArrivalSite site = returnSite(state, point);
        return RealmArrivalChunks.loaded(site.level, site.position, returner);
    }

    /** True when the entity went home or has a ticketed return pending. */
    private static boolean returnWhenLoaded(State state, Entity entity, @Nullable UUID session,
            @Nullable ReturnPoint point, @Nullable Seat seat) {
        UUID id = entity.getUUID();
        PendingReturn previous = state.pendingReturns.get(id);
        if (previous != null) {
            if (previous.entity == entity) return true;
            cancelPendingReturn(state, id);
        }
        ArrivalSite site = returnSite(state, point);
        if (RealmArrivalChunks.loaded(site.level, site.position, entity)) {
            return seat != null ? returnGuest(state, seat, entity) : returnEntity(state, entity, session, point);
        }
        if (state.stopping) return false;
        state.pendingReturns.put(id, new PendingReturn(entity, session, point, seat,
                RealmArrivalChunks.hold(site.level, site.position), clock(state)));
        return true;
    }

    private static void drainPendingReturns(State state) {
        if (state.pendingReturns.isEmpty()) return;
        long now = clock(state);
        for (PendingReturn pending : List.copyOf(state.pendingReturns.values())) {
            Entity entity = pending.entity;
            UUID id = entity.getUUID();
            if (!entity.isAlive() || entity.isRemoved() || !inRealm(entity)) {
                cancelPendingReturn(state, id);
                continue;
            }
            var seat = pending.seat;
            boolean seatClosed = seat != null && !state.sessions.containsKey(seat.session.arena.id());
            if (seat != null && !seatClosed && state.guests.get(id) != seat) {
                cancelPendingReturn(state, id);
                continue;
            }

            ArrivalSite site = returnSite(state, pending.point);
            if (!RealmArrivalChunks.loaded(site.level, site.position, entity)) {
                if (pending.home == null) continue;
                if (now - pending.since >= RETURN_LOAD_LIMIT_TICKS) {
                    pending.home.close();
                    // Keep watching the exact home without holding a lease. Back can request a new bounded wait.
                    state.pendingReturns.put(id, new PendingReturn(entity, pending.session, pending.point, seat,
                            null, pending.since));
                } else if (!pending.home.covers(site.level, site.position)) {
                    pending.home.close();
                    state.pendingReturns.put(id, new PendingReturn(entity, pending.session, pending.point, seat,
                            RealmArrivalChunks.hold(site.level, site.position), pending.since));
                }
                continue;
            }

            state.pendingReturns.remove(id, pending);
            try {
                if (seat == null || seatClosed) returnEntity(state, entity, pending.session, pending.point);
                else returnGuest(state, seat, entity);
            } finally {
                if (pending.home != null) pending.home.close();
            }
        }
    }

    /** Test hook: the player's queued return is a full load limit old, and its real drain runs at once. */
    static void expirePendingReturnForTests(ServerPlayer player) {
        State state = STATES.get(player.server);
        UUID id = player.getUUID();
        PendingReturn pending = state.pendingReturns.get(id);
        state.pendingReturns.put(id, new PendingReturn(pending.entity, pending.session, pending.point, pending.seat,
                pending.home, pending.since - RETURN_LOAD_LIMIT_TICKS));
        drainPendingReturns(state);
    }

    /** Test hook: where the next cast or send reserves its arena. */
    static Vec3 nextArenaCentre(MinecraftServer server) {
        return centreForSlot(state(server).recovery.nextArenaSlot());
    }

    private static void cancelPendingReturn(State state, UUID id) {
        PendingReturn pending = state.pendingReturns.remove(id);
        if (pending != null && pending.home != null) pending.home.close();
    }

    private static boolean playerReturnReady(State state, ServerPlayer player, ReturnPoint point) {
        if (!RealmSeamlessTransfer.supported(player)) return true;
        ArrivalSite site = returnSite(state, point);
        return RealmArrivalChunks.ready(site.level, site.position);
    }

    private static void finish(State state, Session session) {
        if (!state.sessions.containsKey(session.arena.id())) return;
        releaseCopySource(session.cast);
        TwohRealm.worldRuleHooks().closed(state.server, session.arena.id());
        restoreRealmConversions(state, session.arena.id());
        boolean undone = WriteUndo.endRealm(state.server, session.arena.id());
        TwohRealm.integration().closing(state.server, session.arena.id());
        // One could still be hidden under what is not undone yet. The recovery gives them back then.
        if (undone) RealmSetBlocks.comeHome(session.realm, session.arena);
        // Whoever is home has no entrance any more.
        Map<UUID, ReturnPoint> entrances = new LinkedHashMap<>();
        session.members.forEach((guest, seat) -> entrances.put(guest, seat.point));
        for (Seat seat : List.copyOf(session.members.values())) {
            if (seat.entity.isAlive() && inRealm(seat.entity)) {
                returnWhenLoaded(state, seat.entity, session.arena.id(), seat.point, seat);
            }
        }
        if (session.cast.caster.isAlive() && inRealm(session.cast.caster)) {
            returnWhenLoaded(state, session.cast.caster, session.arena.id(), session.arena.casterReturn(), null);
        }
        evacuateArea(state, session.realm, session.arena);
        session.returnChunks.values().forEach(RealmArrivalChunks::close);
        session.returnChunks.clear();
        closeRift(session);
        cooldown(state, session.cast.caster, 600);
        groundGone(state, session.arena, entrances);
        forget(state, session);
        // Retain the recovery entry until pending entity sections have loaded.
        state.stale.put(session.arena.id(), session.arena);
        state.ended.put(session.arena.id(), new Ended(session.arena, session.opened, Ended.NOT_YET));
    }

    private static void groundGone(State state, Arena arena, Map<UUID, ReturnPoint> entrances) {
        TwohRealm.integration().closed(state.server, arena.id(), pos -> containsColumn(arena, Vec3.atCenterOf(pos)),
                author -> returnSite(state, entrances.getOrDefault(author, arena.casterReturn())).cell());
    }

    private static void forget(State state, Session session) {
        state.sessions.remove(session.arena.id());
        state.casters.remove(session.arena.caster(), session);
        for (Seat seat : session.members.values()) state.guests.remove(seat.entity.getUUID(), seat);
    }

    private static boolean returnGuest(State state, Seat seat, Entity entity) {
        if (!returnEntity(state, entity, seat.session.arena.id(), seat.point)) return false;
        state.guests.remove(entity.getUUID(), seat);
        seat.session.members.remove(entity.getUUID(), seat);
        return true;
    }

    private static void restoreRealmConversions(State state, UUID realm) {
        Session session = state.sessions.get(realm);
        for (var record : ConversionService.recordsInRealm(state.server, realm)) {
            Seat seat = state.guests.get(record.subject());
            boolean member = seat != null && seat.session == session;
            ServerPlayer player = member && seat.entity instanceof ServerPlayer guest ? guest : null;
            if (session != null && session.arena.caster().equals(record.subject())) player = session.cast.caster;
            var restored = ConversionService.restoreRealm(state.server, record.id(), realm, player);
            if (member && restored.success() && restored.representation() != null) {
                // A pulled mob's original UUID still owns the seat while its converted body is active.
                seat.entity = restored.representation();
            }
        }
    }

    /**
     * Nothing that is bound to the arena leaves it: every being he carries as a thing is itself again before he goes, and then he.
     *
     * @return what he is now; null while he cannot be made himself again
     */
    @Nullable
    private static Entity restoreConversionForExit(State state, Entity entity, UUID realm) {
        ServerPlayer player = entity instanceof ServerPlayer candidate ? candidate : null;
        UUID leaving = entity.getUUID();
        UUID own = null;
        for (var record : ConversionService.recordsInRealm(state.server, realm)) {
            var site = record.site();
            if (player != null ? record.player() && leaving.equals(record.subject())
                    : site.kind() == Kind.ENTITY && leaving.equals(site.entity())) {
                own = record.id();
            } else if (leaving.equals(site.entity())) {
                ConversionService.restoreRealm(state.server, record.id(), realm);
            }
        }
        if (own == null) return entity;
        var restored = ConversionService.restoreRealm(state.server, own, realm, player);
        return restored.success() ? restored.representation() : null;
    }

    private static void cooldown(State state, ServerPlayer player, int ticks) {
        state.cooldowns.put(player.getUUID(), clock(state) + ticks);
        StandPower power = StandPower.get(player);
        if (power != null && power.getMoveset() != null && power.getMoveset().getAbility(TwohRealm.ABILITY_NAME) != null) {
            power.setAbilityCooldown(TwohRealm.ABILITY_NAME, ticks);
        }
    }


    private static void recoverArenas(State state, ServerLevel realm, RealmCopyBudget copyBudget) {
        for (Arena arena : List.copyOf(state.stale.values())) {
            ticket(realm, arena, true);
            var copying = arena.realityCopy().orElse(null);
            if (copying != null) {
                var cursor = state.copyCleanup.get(arena.id());
                if (cursor == null) {
                    // After a crash nothing has left yet, and what lies in a chest would go with the ground.
                    if (!loaded(realm, arena)) continue;
                    clearOut(state, realm, arena);
                    cursor = new RealmRealityCopy.Cursor(copying);
                    state.copyCleanup.put(arena.id(), cursor);
                }
                var slice = copyBudget.slice(1);
                if (!cursor.finished() && slice != null) {
                    int completed = RealmRealityCopy.restoreFloor(realm, BlockPos.containing(arena.centre()),
                            cursor, slice.cells(), slice.deadline());
                    copyBudget.charge(slice, completed);
                }
                if (!cursor.finished()) continue;
            }
            if (!loaded(realm, arena)) continue;
            if (clearOut(state, realm, arena)) {
                groundGone(state, arena, Map.of());
                state.copyCleanup.remove(arena.id());
                ticket(realm, arena, false);
                state.stale.remove(arena.id());
                state.ended.computeIfPresent(arena.id(), (id, last) -> last.emptiedAt(clock(state)));
                state.recovery.removeArena(arena.id());
            }
        }
    }

    /**
     * The world is about to go back to this game time in ticks, and whatever was in an arena then goes back into it. One that has ended
     * since is recovered once more, so that nobody and nothing stays behind in there. Server thread.
     */
    static void beforeRewind(MinecraftServer server, long markTick) {
        State state = STATES.get(server);
        if (state == null) return;
        for (Ended last : List.copyOf(state.ended.values())) {
            // In one that opened later there was nobody yet.
            if (last.openedTick() > markTick || last.emptiedTick() < markTick) continue;
            Arena arena = last.arena();
            state.ended.put(arena.id(), last.emptiedAt(Ended.NOT_YET));
            // What was cleaned of a copied place comes back as well.
            state.copyCleanup.remove(arena.id());
            state.recovery.saveArena(arena);
            state.stale.put(arena.id(), arena);
        }
    }

    /** Only a rewind brings anything back into an arena that is empty, and none goes further back than the oldest mark there is. */
    private static void forgetEnded(State state) {
        if (state.ended.isEmpty()) return;
        long oldestMark = WorldHistory.sessions(state.server).stream().mapToLong(HistorySession::markGameTime).filter(mark -> mark >= 0)
                .min().orElse(Long.MAX_VALUE);
        state.ended.values().removeIf(last -> last.emptiedTick() < oldestMark);
    }

    /** @return whether nothing is left in there that ends with the arena or goes home */
    private static boolean clearOut(State state, ServerLevel realm, Arena arena) {
        // While all of its ground counts as the copy of a place, a lectern or another mod's box in it does not find what it holds.
        state.stale.remove(arena.id());
        try {
            restoreRealmConversions(state, arena.id());
            boolean undone = WriteUndo.endRealm(state.server, arena.id());
            TwohRealm.integration().closing(state.server, arena.id());
            ConversionService.emptyThings(realm, at -> containsColumn(arena, at));
            RealmSetBlocks.comeHome(realm, arena);
            return evacuateArea(state, realm, arena) && undone;
        } finally {
            state.stale.put(arena.id(), arena);
        }
    }

    static boolean isRecoveringCopy(ServerLevel realm, BlockPos position) {
        if (realm.dimension() != TwohRealm.DIMENSION) return false;
        State state = STATES.get(realm.getServer());
        if (state == null) return false;
        for (Arena arena : state.stale.values()) {
            var shape = arena.realityCopy().orElse(null);
            if (shape != null && shape.contains(BlockPos.containing(arena.centre()), position)) return true;
        }
        return false;
    }

    private static boolean evacuateArea(State state, ServerLevel realm, Arena arena) {
        for (Entity entity : arenaEntities(realm, arena)) {
            letOut(realm, entity, entity.blockPosition(), () -> {
                if (boundTo(entity, arena.id())) disposeBound(entity, arena.id());
                else if (!isEvacuated(entity)) empty(realm, entity);
            });
        }
        emptyBlocks(realm, arena);
        boolean complete = true;
        // A protected item released by a bound creature is included in this second query, and so is what came out of a container.
        List<Entity> left = arenaEntities(realm, arena);
        // A boat that arrived after a painting could knock it off its wall.
        left.sort(Comparator.comparing(HangingEntity.class::isInstance));
        for (Entity entity : left) {
            if (!isEvacuated(entity)) continue;
            ReturnPoint point = state.recovery.returnFor(entity, arena.id()).orElse(arena.casterReturn());
            WriteLog.goesHome(realm, entity.getUUID(), returnSite(state, point).cell());
            returnWhenLoaded(state, entity, arena.id(), point, null);
            complete &= entity.isRemoved() || !inRealm(entity);
        }
        return complete;
    }

    /**
     * What somebody has put into a thing that goes with the ground lies down. So does the thing itself, as its item, if it is a frame or
     * a painting, which no copy of a place brings along, or if it was shot or thrown and may be picked up again.
     */
    private static void empty(ServerLevel realm, Entity thing) {
        // The map in it would go on showing where it hung.
        if (thing instanceof ItemFrame frame) frame.removeFramedMap(frame.getItem());
        if (thing instanceof ItemFrame || thing instanceof Container || Cells.handler(thing) != null) VesselContents.leave(thing);
        // A being that is this thing has its own way home.
        if (ConversionService.holds(realm, thing)) return;
        // Killed, they lie down by themselves if they may be picked up again.
        if (thing instanceof ClackersEntity) thing.kill();
        ItemStack own = thing instanceof ItemFrame || thing instanceof Painting ? thing.getPickResult()
                : thing instanceof AbstractArrow arrow && arrow.pickup == AbstractArrow.Pickup.ALLOWED ? arrow.getPickupItem() : ItemStack.EMPTY;
        if (own.isEmpty()) return;
        thing.discard();
        thing.spawnAtLocation(own);
    }

    /**
     * What somebody has put into the blocks of the arena comes out as if they were broken; the blocks themselves stay. The copy of a
     * place has brought nothing in its own, and a being that is a block for now takes along what it holds.
     */
    private static void emptyBlocks(ServerLevel realm, Arena arena) {
        var area = bounds(realm, arena);
        for (int x = Mth.floor(area.minX) >> 4; x <= Mth.floor(area.maxX) >> 4; x++) {
            for (int z = Mth.floor(area.minZ) >> 4; z <= Mth.floor(area.maxZ) >> 4; z++) {
                var chunk = realm.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockEntity holder : List.copyOf(chunk.getBlockEntities().values())) {
                    BlockPos pos = holder.getBlockPos();
                    if (containsColumn(arena, Vec3.atCenterOf(pos)) && RealmRealityCopy.marked(realm, pos) == null
                            && Walkers.settledAt(realm, pos) == null) empty(realm, pos, chunk.getBlockState(pos), holder);
                }
            }
        }
    }

    private static void empty(ServerLevel realm, BlockPos pos, BlockState block, BlockEntity holder) {
        if (!(holder instanceof Clearable || holder instanceof BeehiveBlockEntity) && !BlockOverwrites.holds(realm, pos, block)) return;
        letOut(realm, block, pos, () -> {
            VesselContents.leave(realm, pos, block, Blocks.AIR.defaultBlockState(), holder);
            // The handler of a large chest also has what is in its other half, which comes out by itself.
            var items = holder instanceof Container inventory ? new InvWrapper(inventory)
                    : BlockOverwrites.itemHandler(realm, pos, block, holder, null);
            if (items != null && IntStream.range(0, items.getSlots()).anyMatch(slot -> !items.getStackInSlot(slot).isEmpty())) {
                RealmRecovery.get(realm.getServer()).keepGround();
            }
        });
    }

    /** Whatever a mod's block or cart does, everybody else is still to leave the arena, and what stays in it is not deleted. */
    private static void letOut(ServerLevel realm, Object holder, BlockPos pos, Runnable contents) {
        try {
            contents.run();
        } catch (RuntimeException failure) {
            LOGGER.error("What lies in {} at {} could not leave its arena", holder, pos, failure);
            RealmRecovery.get(realm.getServer()).keepGround();
        }
    }

    static List<Entity> arenaEntities(ServerLevel realm, Arena arena) {
        Map<UUID, Entity> entities = new LinkedHashMap<>();
        var area = bounds(realm, arena);
        // Accepted entities can already be in a section while both the UUID and spatial lookup skip it.
        var sections = ((RealmEntitySectionsMixin) realm.getEntities()).rotp_twoh$realmSections();
        for (int x = Mth.floor(area.minX) >> 4; x <= Mth.floor(area.maxX) >> 4; x++) {
            for (int z = Mth.floor(area.minZ) >> 4; z <= Mth.floor(area.maxZ) >> 4; z++) {
                sections.getExistingSectionsInChunk(ChunkPos.asLong(x, z))
                        .flatMap(EntitySection::getEntities)
                        .filter(entity -> entity.isAlive() && entity.level() == realm
                                && containsColumn(arena, entity.position())
                                && area.intersects(entity.getBoundingBox()))
                        .forEach(entity -> entities.putIfAbsent(entity.getUUID(), entity));
            }
        }
        return new ArrayList<>(entities.values());
    }

    private static boolean disposeBound(Entity entity, UUID session) {
        TwohRealm.integration().left(entity, session);
        return RealmRules.discardBound(entity);
    }

    private static boolean recoverPlayer(State state, ServerPlayer player) {
        var prior = state.recovery.returnFor(player);
        if (prior.isPresent() && (!state.sessions.containsKey(prior.get().sessionId())
                || !state.guests.containsKey(player.getUUID()) && !state.casters.containsKey(player.getUUID()))) {
            return returnWhenLoaded(state, player, prior.get().sessionId(), prior.get().point(), null);
        }
        if (arenaOwnerAt(player.serverLevel(), player.position()) != null) return false;
        for (Arena arena : state.stale.values()) {
            if (containsColumn(arena, player.position())) {
                return returnWhenLoaded(state, player, arena.id(), arena.casterReturn(), null);
            }
        }
        return returnWhenLoaded(state, player, null, null, null);
    }

    public record ArrivalSite(ServerLevel level, Vec3 position) {
        private GlobalPos cell() {
            return GlobalPos.of(level.dimension(), BlockPos.containing(position));
        }
    }

    private record TraceArrival(LivingEntity target, Level source, RealmArrivalChunks chunks) {}
    /** An entity waiting in the realm until its home is loaded; {@code seat} for a member of a live session. */
    private record PendingReturn(Entity entity, @Nullable UUID session, @Nullable ReturnPoint point, @Nullable Seat seat,
                                 @Nullable RealmArrivalChunks home, long since) {}
    private record ReturnChunk(ServerLevel level, ChunkPos center) {}
    /** An arena that is over. Ticks are game time of the Overworld; {@code emptiedTick} is when nothing was left in it any more. */
    private record Ended(Arena arena, long openedTick, long emptiedTick) {
        static final long NOT_YET = Long.MAX_VALUE;

        Ended emptiedAt(long tick) {
            return new Ended(arena, openedTick, tick);
        }
    }

    private static ArrivalSite returnSite(State state, @Nullable ReturnPoint point) {
        if (point != null) {
            ServerLevel target = state.server.getLevel(point.dimension());
            if (target != null && !target.dimension().equals(TwohRealm.DIMENSION)) {
                return new ArrivalSite(target, point.position());
            }
        }

        ServerLevel overworld = state.server.overworld();
        BlockPos spawn = overworld.getLevelData().getSpawnPos();
        var border = overworld.getWorldBorder();
        if (!border.isWithinBounds(spawn)) {
            // Match vanilla shared spawn's border fallback, using the same column while its height is pending.
            BlockPos column = BlockPos.containing(border.getCenterX(), 0, border.getCenterZ());
            var chunk = RealmArrivalChunks.fullChunk(overworld, column);
            int height = overworld.getMinBuildHeight();
            if (!Level.isInSpawnableBounds(column)) height = overworld.getSeaLevel() + 1;
            else if (chunk != null) {
                height = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX() & 15, column.getZ() & 15) + 1;
            }
            spawn = column.atY(height);
        }
        return new ArrivalSite(overworld, Vec3.atBottomCenterOf(spawn));
    }

    private static boolean returnEntity(State state, Entity entity, @Nullable UUID session, @Nullable ReturnPoint point) {
        ArrivalSite site = returnSite(state, point);
        ServerLevel target = site.level;
        Vec3 at = site.position;
        if (!RealmArrivalChunks.loaded(target, at, entity)) return false;
        var realm = (ServerLevel) entity.level();
        if (session == null) {
            PositionRestrictions.endRealmHold(entity);
            Entity moved = move(state, entity, target, at, entity.getYRot(), entity.getXRot());
            if (moved != null) noteAtHome(state, realm, moved, null);
            return moved != null;
        }
        Entity restored = restoreConversionForExit(state, entity, session);
        if (restored == null) return false;
        Entity leaving = TwohRealm.integration().beforeReturn(restored, session);
        // An item that was made in there does not leave.
        if (leaving.isRemoved()) return true;
        Vec3 place = roomFor(leaving, target, at);
        Entity moved = leaving instanceof HangingEntity thing ? hangAtHome(thing, target, place)
                : move(state, leaving, target, place, leaving.getYRot(), leaving.getXRot());
        if (moved == null) return false;
        noteAtHome(state, realm, moved, session);
        state.recovery.clearReturn(moved, session);
        if (!moved.getUUID().equals(entity.getUUID())) state.recovery.clearReturn(entity, session);
        RealmFx.trackingOrigin(target, place, RealmFxPayload.returned(moved.getId(), place));
        return true;
    }

    /**
     * No rewind at home takes back what was written in the arena on whoever comes out of it, nor what a write made there. The journal
     * knows that for the level {@code realm} alone.
     */
    private static void noteAtHome(State state, ServerLevel realm, Entity home, @Nullable UUID session) {
        Session open = state.sessions.get(session);
        Ended over = state.ended.get(session);
        // Of one that a crash has ended, or that is long over, the opening is not known. Whatever was written on him in that level
        // counts then.
        long since = open != null ? open.opened : over != null ? over.openedTick() : 0;
        TwohRewindJournal.recordHome(realm, home, since, TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
    }

    /**
     * Whoever has his entrance walled up by now comes to the nearest free place. A low one is free for him if he can crawl there. What
     * hangs looks for a wall itself, and what lies about is pushed out of one.
     */
    private static Vec3 roomFor(Entity entity, ServerLevel level, Vec3 at) {
        if (entity instanceof HangingEntity || entity instanceof ItemEntity || entity instanceof ExperienceOrb) return at;
        var type = entity.getType();
        if (entity instanceof LivingEntity being && being.getDismountPoses().stream().anyMatch(pose ->
                at.equals(ReturnPlaces.near(level, at, being.getDimensions(pose).makeBoundingBox(Vec3.ZERO), type, being)))) return at;
        var body = entity.getDimensions(Pose.STANDING).makeBoundingBox(Vec3.ZERO);
        BlockPos entrance = BlockPos.containing(at);
        // Where several come up in the same column, the first one is in the way of the next.
        for (BlockPos column : BlockPos.spiralAround(entrance, 2, Direction.EAST, Direction.SOUTH)) {
            Vec3 place = ReturnPlaces.landing(level, at.add(column.getX() - entrance.getX(), 0, column.getZ() - entrance.getZ()), body, type, entity);
            if (place != null && RealmArrivalChunks.loaded(level, place, entity)) return place;
        }
        return at;
    }

    /**
     * A painting or a frame looks for a wall at home, and falls off at once as its item where there is none. Which way it hangs is
     * only told to a client as it joins, so it joins with that.
     *
     * @return what came home, whether or not it hangs; null when it is still in the arena
     */
    @Nullable
    private static Entity hangAtHome(HangingEntity thing, ServerLevel level, Vec3 at) {
        if (!(thing.getType().create(level) instanceof HangingEntity there)) return null;
        there.restoreFrom(thing);
        boolean hangs = HungThings.hangAgain(level, there, BlockPos.containing(at));
        // A being that is this painting would die as it falls off. Left behind, it is made again at home as a painting.
        if (!hangs && ConversionService.holds((ServerLevel) thing.level(), thing)) return null;
        if (!hangs) there.setPos(at);
        boolean joined = level.addFreshEntity(there);
        // After a crash it can be at home already.
        Entity home = joined ? there : level.getEntity(thing.getUUID());
        if (home == null) return null;
        // The map in it would go on showing where it hung.
        if (thing instanceof ItemFrame frame) frame.removeFramedMap(frame.getItem());
        thing.setRemoved(Entity.RemovalReason.CHANGED_DIMENSION);
        if (joined && !hangs) {
            there.discard();
            there.dropItem(null);
        }
        return home;
    }

    private static Entity move(State state, Entity entity, ServerLevel level, Vec3 at, float yaw, float pitch) {
        if (entity.level() != level && !RealmArrivalChunks.loaded(level, at, entity)) return null;
        UUID id = entity.getUUID();
        state.moving.add(id);
        try {
            boolean crossDimension = entity.level() != level;
            Vec3 velocity = entity.getDeltaMovement();
            StandPower following = crossDimension && entity instanceof LivingEntity living && !(entity instanceof StandEntity)
                    ? StandPower.get(living) : null;
            boolean hadStand = following != null && following.getSummonedStandEntity() != null;
            entity.stopRiding();
            entity.ejectPassengers();
            Entity moved;
            if (crossDimension && entity instanceof ServerPlayer player) {
                moved = state.transfers.move(player, level, at, velocity, yaw, pitch);
            } else if (crossDimension) {
                moved = entity.changeDimension(new DimensionTransition(level, at, velocity, yaw, pitch,
                        DimensionTransition.PLACE_PORTAL_TICKET));
                if (moved != null && moved.level() == level && moved.isAddedToLevel()) {
                    moved.setXRot(pitch);
                } else {
                    moved = null;
                }
            } else {
                moved = entity.teleportTo(level, at.x, at.y, at.z, Set.of(), yaw, pitch) ? entity : null;
            }
            if (hadStand && moved instanceof LivingEntity holder) {
                bringStandAlong((LivingEntity) entity, following, holder);
            }
            return moved;
        } finally {
            state.moving.remove(id);
        }
    }

    private static void bringStandAlong(LivingEntity previousHolder, StandPower previousPower, LivingEntity holder) {
        StandPower power = StandPower.get(holder);
        if (previousPower != power && previousPower.getPowerType() != null) {
            previousPower.getPowerType().forceUnsummon(previousHolder, previousPower);
        }
        if (power == null || !(power.getPowerType() instanceof rotp.core.powersystem.standpower.entity.EntityStandType type)) {
            return;
        }
        StandEntity stand = power.getSummonedStandEntity();
        // The core would unsummon a manifestation still linked from the previous dimension.
        if (stand != null && stand.level() != holder.level()) {
            type.forceUnsummon(holder, power);
        }
        if (power.getSummonedStandEntity() == null) {
            type.summon(holder, power);
        }
    }

    private static void holdInside(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) return;
        State state = STATES.get(level.getServer());
        if (state == null || state.moving.contains(entity.getUUID()) || !entity.isAlive()) return;
        Seat seat = state.guests.get(entity.getUUID());
        if (seat != null) {
            UUID arena = seat.session.arena.id();
            // Who puts him alone back to a moment before he came takes his way home along, and after a restart nothing else tells it.
            if (state.recovery.returnFor(entity, arena).isEmpty()) state.recovery.setReturn(entity, arena, seat.point);
            if (!inRealm(entity)) {
                // An external teleport can bypass the travel event.
                Entity moved = move(state, entity, seat.session.realm, seat.lastInside, entity.getYRot(), entity.getXRot());
                if (moved != null) seat.entity = moved;
            } else if (!inside(seat.session.arena, entity.position())) {
                clamp(entity, seat.lastInside);
            } else {
                seat.entity = entity;
                seat.lastInside = entity.position();
            }
        } else if (inRealm(entity)) {
            TwohSoulEnergy.realmBinding(entity).ifPresent(id -> {
                Session session = state.sessions.get(id);
                if (session != null) {
                    if (!inside(session.arena, entity.position())) {
                        clamp(entity, session.boundInside.getOrDefault(entity.getUUID(), session.arena.centre()));
                    } else {
                        session.boundInside.put(entity.getUUID(), entity.position());
                    }
                }
            });
            if (entity instanceof StandEntity stand && stand.getUser() instanceof ServerPlayer user) {
                Session session = ownSession(user);
                if (session != null && !inside(session.arena, stand.position())) {
                    clamp(stand, user.position());
                    stand.resetManualOffset();
                }
            }
        }
    }

    private static void clamp(Entity entity, Vec3 at) {
        if (entity instanceof ServerPlayer player) {
            player.teleportTo(player.serverLevel(), at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot());
        } else {
            entity.teleportTo(at.x, at.y, at.z);
        }
        entity.setDeltaMovement(Vec3.ZERO);
    }

    private static void onTravel(EntityTravelToDimensionEvent event) {
        Entity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level) || !inRealm(entity)) return;
        State state = STATES.get(level.getServer());
        if (state != null && !state.moving.contains(entity.getUUID())
                && (state.guests.containsKey(entity.getUUID()) || TwohSoulEnergy.realmBinding(entity).isPresent())) {
            event.setCanceled(true);
        }
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity entity = event.getEntity();
        if (TwohSoulEnergy.realmBinding(entity).isPresent()
                || level.dimension().equals(TwohRealm.DIMENSION) && !(entity instanceof ServerPlayer)) {
            State state = state(level.getServer());
            if (!state.moving.contains(entity.getUUID())) state.joined.put(entity.getUUID(), entity);
        }
    }

    private static void onCopyOccupantJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == TwohRealm.DIMENSION
                && level instanceof RealmCopyProtection.Installed) {
            Entity entity = event.getEntity();
            state(level.getServer()).pendingCopyOccupants.put(entity.getUUID(), entity);
        }
    }

    private static void onCopyOccupantLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == TwohRealm.DIMENSION) {
            State state = STATES.get(level.getServer());
            if (state == null) return;
            Entity entity = event.getEntity();
            UUID id = entity.getUUID();
            state.pendingCopyOccupants.remove(id, entity);
            PendingReturn pending = state.pendingReturns.get(id);
            if (pending != null && pending.entity == entity) cancelPendingReturn(state, id);
        }
    }

    private static void drainJoined(State state) {
        var joined = new ArrayList<>(state.joined.values());
        state.joined.clear();
        for (Entity entity : joined) {
            if (!entity.isAlive() || entity.isRemoved()) continue;
            var bound = TwohSoulEnergy.realmBinding(entity);
            if (bound.isPresent() && !isSessionLive(state.server, bound.get()) && disposeBound(entity, bound.get())) {
                continue;
            }
            if (inRealm(entity)) {
                state.recovery.returnFor(entity).filter(old -> !state.sessions.containsKey(old.sessionId()))
                        .ifPresent(old -> returnWhenLoaded(state, entity, old.sessionId(), old.point(), null));
            }
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && inRealm(player)) {
            recoverPlayer(state(player.server), player);
        }
    }

    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State state = state(player.server);
        if (inRealm(player)) {
            // The connection gets its new player only after this event, and it is the connection that sets him down at home.
            player.connection.player = player;
            recoverPlayer(state, player);
        } else {
            state.recovery.returnFor(player).ifPresent(old -> {
                TwohRealm.integration().left(player, old.sessionId());
                state.recovery.clearReturn(player, old.sessionId());
            });
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State state = STATES.get(player.server);
        if (state == null) return;
        cancelOperatorSend(state, player);
        Cast cast = state.casts.get(player.getUUID());
        if (cast != null) cancel(state, cast);
        Session session = state.casters.get(player.getUUID());
        if (session != null) {
            end(state, session, EndKind.ABRUPT, false, true);
        } else {
            Seat seat = state.guests.remove(player.getUUID());
            if (seat != null) {
                seat.session.members.remove(player.getUUID());
                restoreConversionForExit(state, player, seat.session.arena.id());
                TwohRealm.integration().left(player, seat.session.arena.id());
            }
        }
        cancelPendingReturn(state, player.getUUID());
    }

    private static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State state = STATES.get(player.server);
        if (state == null || state.moving.contains(player.getUUID()) || inRealm(player)) return;
        Session owner = state.casters.get(player.getUUID());
        if (owner != null) {
            state.recovery.clearReturn(player, owner.arena.id());
            TwohRealm.integration().left(player, owner.arena.id());
            end(state, owner, EndKind.ABRUPT, false);
        }
    }

    private static void onDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 4 || !(event.getEntity().level() instanceof ServerLevel level)) return;
        State state = STATES.get(level.getServer());
        Entity hit = event.getEntity();
        if (hit instanceof StandEntity stand) hit = stand.getUser();
        if (state != null && hit != null) {
            Cast cast = state.casts.get(hit.getUUID());
            if (cast != null) cancel(state, cast);
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || event.isCanceled()) return;
        State state = STATES.get(level.getServer());
        if (state == null) return;
        Entity entity = event.getEntity();
        UUID id = entity.getUUID();
        cancelPendingReturn(state, id);
        Session owner = state.casters.get(id);
        // Finish on the server's post tick so the death drops are already present.
        if (owner != null) owner.abort = true;
        Seat seat = state.guests.remove(id);
        if (seat != null) {
            seat.session.members.remove(id);
            TwohRealm.integration().left(entity, seat.session.arena.id());
            if (!(entity instanceof ServerPlayer)) state.recovery.clearReturn(entity, seat.session.arena.id());
        }
    }

    private static void onStopping(ServerStoppingEvent event) {
        State state = STATES.get(event.getServer());
        if (state == null) return;
        state.stopping = true;
        for (UUID id : List.copyOf(state.pendingReturns.keySet())) cancelPendingReturn(state, id);
        for (var request : List.copyOf(state.operatorSends.values())) cancelOperatorSend(state, request.cast().caster);
        for (Cast cast : List.copyOf(state.casts.values())) cancel(state, cast);
        for (Session session : List.copyOf(state.sessions.values())) end(state, session, EndKind.ABRUPT, false, true);
        state.transfers.close();
    }


    public static void registerCommands(RegisterCommandsEvent event) {
        var send = literal("send").then(argument("targets", EntityArgument.players())
                .executes(ctx -> queueOperatorSend(List.copyOf(EntityArgument.getPlayers(ctx, "targets")), 0) ? 1 : 0)
                .then(argument("seconds", IntegerArgumentType.integer(1, 3600))
                        .executes(ctx -> queueOperatorSend(List.copyOf(EntityArgument.getPlayers(ctx, "targets")),
                                IntegerArgumentType.getInteger(ctx, "seconds")) ? 1 : 0)));
        var back = literal("back").then(argument("targets", EntityArgument.players()).executes(ctx -> {
            int returned = 0;
            for (ServerPlayer player : EntityArgument.getPlayers(ctx, "targets")) {
                if (back(player)) returned++;
            }
            return returned;
        }));
        event.getDispatcher().register(literal("twoh").requires(source -> source.hasPermission(2))
                .then(literal("realm").then(send).then(back)));
    }

    private static boolean inRealm(Entity entity) {
        return entity.level().dimension().equals(TwohRealm.DIMENSION);
    }

    private static boolean inside(Arena arena, Vec3 at) {
        int depth = arena.realityCopy().map(RealmRealityCopy.Shape::depth).orElse(0);
        return containsColumn(arena, at) && at.y >= FLOOR_Y - depth - 0.25;
    }

    private static boolean containsColumn(Arena arena, Vec3 at) {
        double x = at.x - arena.centre().x;
        double z = at.z - arena.centre().z;
        return x * x + z * z <= arena.radius() * arena.radius();
    }

    private static AABB bounds(ServerLevel level, Arena arena) {
        Vec3 centre = arena.centre();
        double radius = arena.radius();
        return new AABB(centre.x - radius, level.getMinBuildHeight() - 64, centre.z - radius,
                centre.x + radius, Double.POSITIVE_INFINITY, centre.z + radius);
    }

    private static void ticket(ServerLevel realm, Arena arena, boolean add) {
        ticket(realm, BlockPos.containing(arena.centre()), arena.radius(), arena.id(), add);
    }

    private static void ticket(ServerLevel realm, BlockPos position, double radius, UUID id, boolean add) {
        ChunkPos centre = new ChunkPos(position);
        int reach = Mth.ceil(radius / 16) + 2;
        if (add) {
            realm.getChunkSource().addRegionTicket(ARENA_TICKET, centre, reach, id);
        } else {
            realm.getChunkSource().removeRegionTicket(ARENA_TICKET, centre, reach, id);
        }
    }

    private static boolean loaded(ServerLevel realm, Arena arena) {
        AABB area = bounds(realm, arena);
        for (int x = Mth.floor(area.minX) >> 4; x <= Mth.floor(area.maxX) >> 4; x++) {
            for (int z = Mth.floor(area.minZ) >> 4; z <= Mth.floor(area.maxZ) >> 4; z++) {
                if (!realm.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
            }
        }
        return true;
    }

    private static boolean boundTo(Entity entity, UUID session) {
        return TwohSoulEnergy.realmBinding(entity).filter(session::equals).isPresent();
    }

    private static State state(MinecraftServer server) {
        return STATES.computeIfAbsent(server, State::new);
    }

    private static long clock(State state) {
        return state.server.overworld().getGameTime();
    }

    private static List<ServerPlayer> audience(Session session) {
        return session.realm.players().stream()
                .filter(player -> !player.isRemoved() && containsColumn(session.arena, player.position())).toList();
    }

    private static void syncRift(Session session) {
        session.riftSent.removeIf(player -> player.isRemoved() || player.level() != session.cast.origin);
        for (ServerPlayer player : RealmFx.originWatchers(session.cast.origin, session.cast.originAtPress)) {
            if (session.riftSent.add(player)) RealmFx.send(player, session.rift);
        }
    }

    private static void closeRift(Session session) {
        var cue = RealmFxPayload.riftEnd(session.rift.session());
        for (ServerPlayer player : session.riftSent) {
            if (!player.isRemoved() && player.level() == session.cast.origin) RealmFx.send(player, cue);
        }
    }

    private static int homeFlags(Settings config, ServerPlayer caster) {
        if (!config.homeField()) return 0;
        return RealmFxPayload.HOME_FIELD | RealmFxPayload.AURA_ARMOR
                | (RealmHomeField.soulRegenFactor(caster) > 1 ? RealmFxPayload.SOUL_REGEN : 0)
                | (config.cooldownFactor() > 1 ? RealmFxPayload.COOLDOWN : 0)
                | (config.infiniteStamina() ? RealmFxPayload.INFINITE_STAMINA : 0)
                | (config.unboundRange() ? RealmFxPayload.UNBOUND_RANGE : 0)
                | (config.instantStep() ? RealmFxPayload.INSTANT_STEP : 0)
                | (config.remoteSpeedFactor() > 1 ? RealmFxPayload.REMOTE_SPEED : 0)
                | (config.soulCostFactor() < 1 ? RealmFxPayload.SOUL_PRICE : 0);
    }

    private static void countered(ServerPlayer caster) {
        RealmCues.voice(caster, "countered", false, 600, null, List.of(), null);
    }

    private static final class State {
        final MinecraftServer server;
        final RealmRecovery recovery;
        final RealmSeamlessTransfer transfers = new RealmSeamlessTransfer();
        final Map<UUID, Arena> stale = new LinkedHashMap<>();
        /** Arenas that are over, as long as a rewind can bring back what was in them. */
        final Map<UUID, Ended> ended = new LinkedHashMap<>();
        final Map<UUID, RealmRealityCopy.Cursor> copyCleanup = new LinkedHashMap<>();
        int copyTurn;
        final Map<UUID, Cast> casts = new LinkedHashMap<>();
        final Map<UUID, OperatorSend> operatorSends = new LinkedHashMap<>();
        final Map<UUID, Session> sessions = new LinkedHashMap<>();
        final Map<UUID, Session> casters = new LinkedHashMap<>();
        final Map<UUID, Seat> guests = new LinkedHashMap<>();
        final Map<UUID, Entity> joined = new LinkedHashMap<>();
        final Map<UUID, Entity> pendingCopyOccupants = new LinkedHashMap<>();
        final Map<UUID, Long> cooldowns = new LinkedHashMap<>();
        final Set<UUID> moving = new HashSet<>();
        /** Returns waiting for their home's chunks (H1-D25), by entity. */
        final Map<UUID, PendingReturn> pendingReturns = new LinkedHashMap<>();
        boolean stopping;

        State(MinecraftServer server) {
            this.server = server;
            recovery = RealmRecovery.get(server);
            recovery.arenas().forEach(arena -> {
                stale.put(arena.id(), arena);
                ended.put(arena.id(), new Ended(arena, 0, Ended.NOT_YET));
            });
        }
    }

    private record OperatorSend(Cast cast, List<ServerPlayer> guests, int freeTicks, int queuedAtTick) {}

    private static final class Cast {
        final ServerPlayer caster;
        final ServerLevel origin;
        Vec3 originAtPress;
        final StandEntity stand;
        EntityActionInstance pose;
        final Settings settings;
        long started;
        final long paid;
        final boolean evolved;
        final boolean requiresTwoh;
        final Set<UUID> preview = new LinkedHashSet<>();
        final Set<UUID> excluded = new HashSet<>();
        @Nullable RealmFxPayload castCue;
        Arena reservedArena;
        RealmRealityCopy.Job copyJob;
        RealmAbility copyAbility;
        boolean preparingCopy;
        long copyCompletedAt = -1;
        long arrivalWait = -1;

        Cast(ServerPlayer caster, ServerLevel origin, Vec3 originAtPress, StandEntity stand, EntityActionInstance pose,
                Settings settings, long started, long paid, List<LivingEntity> preview, boolean evolved) {
            this.caster = caster;
            this.origin = origin;
            this.originAtPress = originAtPress;
            this.stand = stand;
            this.pose = pose;
            this.settings = settings;
            this.started = started;
            this.paid = paid;
            this.evolved = evolved;
            // An operator can also open a realm for a player who does not hold TWOH.
            this.requiresTwoh = TheWorldOverHeavenAddon.isTwoh(caster);
            preview.forEach(entity -> this.preview.add(entity.getUUID()));
        }
    }

    private static final class Session {
        final Cast cast;
        final Arena arena;
        final ServerLevel realm;
        final long opened;
        CopyPhase copyPhase;
        final Map<ReturnChunk, RealmArrivalChunks> returnChunks = new LinkedHashMap<>();
        final int freeTicks;
        final RealmFxPayload rift;
        final RealmEnvironment environment = new RealmEnvironment();
        final Map<UUID, Seat> members = new LinkedHashMap<>();
        final Map<UUID, TraceArrival> traceArrivals = new LinkedHashMap<>();
        final Map<UUID, Vec3> boundInside = new LinkedHashMap<>();
        final Set<ServerPlayer> riftSent = new HashSet<>();
        EndKind ending;
        long returnsAt;
        int paidSeconds;
        boolean abort;

        Session(Cast cast, Arena arena, ServerLevel realm, long opened, int freeTicks) {
            this.cast = cast;
            this.arena = arena;
            this.realm = realm;
            this.opened = opened;
            this.freeTicks = freeTicks;
            rift = RealmFx.riftCue(cast.origin, cast.originAtPress, (float) cast.settings.pullRadius(),
                    arena.id().getMostSignificantBits());
        }
    }

    private static final class Seat {
        final Session session;
        final ReturnPoint point;
        Entity entity;
        Vec3 lastInside;

        Seat(Session session, Entity entity, ReturnPoint point) {
            this.session = session;
            this.entity = entity;
            this.point = point;
            lastInside = entity.position();
        }
    }
}
