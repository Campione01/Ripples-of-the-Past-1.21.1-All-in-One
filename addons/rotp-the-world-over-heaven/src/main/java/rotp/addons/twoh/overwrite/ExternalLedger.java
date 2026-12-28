package rotp.addons.twoh.overwrite;

import com.mojang.logging.LogUtils;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.OverwriteStates.AuthoredRecord;
import rotp.addons.twoh.overwrite.OverwriteStates.Ledger;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreContext.Reason;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** Per-save host for server-only provider receipts. All mutations run on the server thread. */
public final class ExternalLedger extends ExternalLedgerIndex {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation SUPPRESSION = TheWorldOverHeavenAddon.id("corpse_passive_suppression");
    private static final ResourceLocation RELIEF = ResourceLocation.fromNamespaceAndPath(
            "rotp_d4c", "sbr/restore_companion_blessings");
    private static final ResourceLocation CUSTODY = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "custody");
    private static final long FIRST_RETRY_TICKS = 20;
    private static final long MAX_RETRY_TICKS = 1200;
    private static Consumer<ServerPlayer> publish = player -> {};
    private static NotedUndo notedUndo = (server, write, participants, outcome) -> {};
    /** Players on whom something else is written since the last tick, or who have come since. Server thread. */
    private static final Set<UUID> UNTOLD = new HashSet<>();
    private final Set<UUID> busy = new HashSet<>();
    private final Set<UUID> joined = new HashSet<>();
    /** Creatures of which the game is making others in this tick. It says so only after it has taken the old body out. */
    private final Set<UUID> turning = new HashSet<>();
    /** Records of such a body that is gone, until the game says what became of it. */
    private final Set<UUID> unsettled = new HashSet<>();

    ExternalLedger(Ledger ledger) {
        super(ledger);
    }

    public static void install(Consumer<ServerPlayer> publisher) {
        publish = Objects.requireNonNull(publisher);
        OverwriteLifecycle.install(ExternalLedger::complete);
    }

    /** Hears how an undo ended that waited for its target. {@code participants}: what the write was on, which may be forgotten by then. */
    public interface NotedUndo {
        void ended(MinecraftServer server, AuthoredRecord write, List<WritePlan.Participant> participants, RestoreOutcome outcome);
    }

    public static void onNotedUndo(NotedUndo listener) {
        notedUndo = Objects.requireNonNull(listener);
    }

    public static CompoundTag saveParameters(WriteRequest.Parameters parameters) {
        return ExternalLedgerCodec.parameters(parameters);
    }

    public static WriteRequest.Parameters loadParameters(CompoundTag tag) {
        try {
            return ExternalLedgerCodec.parameters(tag);
        } catch (RuntimeException failure) {
            throw new IllegalArgumentException("Invalid external overwrite parameters", failure);
        }
    }

    public static boolean contains(MinecraftServer server, UUID id) {
        var data = Ledger.get(server).external;
        return data.rows.containsKey(id) || data.relief(id) != null;
    }

    /**
     * Whether a pending undo waits only for the one it was written on to be loaded or online. Where a place belongs to it that
     * one can be dead, and what brings the undo on is the place.
     */
    public static boolean absent(MinecraftServer server, UUID id) {
        var row = Ledger.get(server).external.rows.get(id);
        return row != null && !present(server, row.target())
                && row.participants().stream().noneMatch(part -> part.subject() instanceof SubjectRef.Area);
    }

    private static boolean present(MinecraftServer server, SubjectRef subject) {
        return switch (subject) {
            case SubjectRef.Entity entity -> current(server, entity.dimension(), entity.entityId()) != null;
            case SubjectRef.Item item -> current(server, item.dimension(), item.holder()) != null;
            case SubjectRef.Stand stand -> current(server, stand.dimension(), stand.userId()) != null;
            case SubjectRef.Area area -> {
                var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, area.dimension()));
                yield level != null && level.isLoaded(area.origin());
            }
        };
    }

    /** What the write is on, as its provider named it. Empty when there is no such write. Server thread. */
    public static List<WritePlan.Participant> participants(MinecraftServer server, UUID id) {
        var row = Ledger.get(server).external.rows.get(id);
        return row == null ? List.of() : row.participants();
    }

    public static boolean onStand(MinecraftServer server, UUID recordId, UUID userId, ResourceLocation standId) {
        var row = Ledger.get(server).external.rows.get(recordId);
        return row != null && row.participants().stream().anyMatch(part -> part.subject() instanceof SubjectRef.Stand stand
                && stand.userId().equals(userId) && stand.standId().equals(standId));
    }

    /** Pure check. A group costs one author slot and one slot on each distinct participant. */
    public static @Nullable Refusal check(WriteRequest request, WritePlan.Ready plan) {
        if (!request.server().isSameThread() || request.writer().server != request.server()) return new Refusal(Code.NO_PERMISSION);
        var definition = OverwriteDefinitions.current().operation(request.operationId());
        boolean bound = definition != null && definition.realmPrice() == RealmPrice.BOUND
                && !plan.effective().permanent() && request.evidence().realmSession().isPresent();
        return Ledger.get(request.server()).external.check(request, plan, bound);
    }

    private @Nullable Refusal check(WriteRequest request, WritePlan.Ready plan, boolean bound) {
        var writer = request.writer();
        boolean relief = RELIEF.equals(request.operationId()) && CUSTODY.equals(request.handlerId());
        if (relief != plan.dependency().isPresent()) return new Refusal(Code.CONFLICT);
        var prior = suppression(request, plan);
        if (relief && prior == null) return new Refusal(Code.TARGET_LOST);

        int perAuthor = TwohConfig.maxOverwritesPerAuthor();
        int perTarget = OverwriteStates.perTargetLimit(writer);
        if (perAuthor < 0 && perTarget < 0) return null;
        var covered = bound ? priorLayers(request, plan) : Set.<UUID>of();
        if (perAuthor >= 0) {
            long authorSlots = ledger.authorSize(writer.getUUID()) + StandOverwrites.authored(writer).size();
            long replaced = covered.stream().map(rows::get).filter(row -> row.author().equals(writer.getUUID())).count();
            if (TwohConfig.limitReached(authorSlots - replaced, perAuthor)) return new Refusal(Code.LIMIT_REACHED);
        }
        if (perTarget < 0) return null;
        Set<UUID> checked = new HashSet<>();
        for (var member : plan.participants()) {
            var ref = member.subject();
            if (ref instanceof SubjectRef.Area area) {
                if (TwohConfig.limitReached(targetCount(area) - covered.size(), perTarget)) {
                    return new Refusal(Code.LIMIT_REACHED);
                }
                continue;
            }
            for (UUID id : ExternalLedgerRecord.entities(ref).toList()) {
                if (!checked.add(id)) continue;
                Entity entity = id.equals(writer.getUUID()) ? writer : lookup(request.server(), ref.dimension(), id);
                long count = entity == null ? ledger.targetSize(id) : OverwriteStates.records(entity).size();
                if (entity instanceof LivingEntity living) count += StandOverwrites.records(living).size();
                count += targetCount(id, request.gameTime());
                if (prior != null && prior.target().equals(id)) count--;
                for (UUID layer : covered) if (visible(id, layer, request.gameTime()) != null) count--;
                if (TwohConfig.limitReached(count, perTarget)) return new Refusal(Code.LIMIT_REACHED);
            }
        }
        return null;
    }

    /** Called exactly once after native apply. A false return requires the caller's native rollback. */
    public static boolean commit(ApplyContext context, WritePlan.Ready plan, Receipt receipt, long soulsPaid) {
        var request = context.request();
        var server = request.server();
        if (!server.isSameThread() || request.writer().server != server || soulsPaid < 0) return false;
        var data = Ledger.get(server).external;
        var binding = OverwriteDefinitions.current().binding(request.operationId());
        if (binding == null || !binding.handlerId().equals(request.handlerId()) || data.used(context.recordId())
                || data.check(request, plan, context.realmSession().isPresent()) != null) return false;
        var schema = binding.schemas().get(request.operationId());
        if (schema == null || schema.receiptVersion() != receipt.version()) return false;

        var writer = request.writer();
        var subject = request.target();
        var primary = ExternalLedgerRecord.entities(subject).findFirst().orElse(null);
        Entity target = primary == null ? null : primary.equals(writer.getUUID()) ? writer
                : lookup(server, subject.dimension(), primary);
        BlockPos anchor = subject instanceof SubjectRef.Area area ? area.origin()
                : target != null ? target.blockPosition() : request.evidence().contact()
                        .map(BlockPos::containing).orElse(writer.blockPosition());
        var label = plan.preview().orElseGet(() -> new Label("overwrite.rotp_twoh.op."
                + request.operationId().getNamespace() + "." + request.operationId().getPath(), List.of()));
        var suspended = suppression(request, plan);
        var row = new ExternalLedgerRecord(context.recordId(), writer.getUUID(), writer.getGameProfile().getName(),
                request.operationId(), request.handlerId(), plan.price().intent(), soulsPaid, label, subject,
                anchor, plan.effective(), plan.participants(), context.gameTime(), context.expiresAt(),
                context.realmSession(), receipt, suspended,
                context.realmSession().isPresent() ? data.priorLayers(request, plan) : Set.of());
        if (suspended != null) {
            if (target == null || !validDependency(row)) return false;
            OverwriteStates.suspend(data.ledger, target, suspended);
        }
        data.index(row);
        data.ledger.writeSoon();
        data.publishChange(server, row, context.gameTime(), writer, Reason.APPLIED, null);
        return true;
    }

    /** Where a participant is now: a player by the player list, anything else first where it was written. */
    static @Nullable Entity current(MinecraftServer server, ResourceLocation dimension, UUID id) {
        Entity player = server.getPlayerList().getPlayer(id);
        if (player != null) return player;
        Entity there = lookup(server, dimension, id);
        if (there != null) return there;
        for (ServerLevel level : server.getAllLevels()) {
            Entity moved = level.getEntity(id);
            if (moved != null) return moved;
        }
        return null;
    }

    private static @Nullable Entity lookup(MinecraftServer server, ResourceLocation dimension, UUID id) {
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        return level == null ? null : level.getEntity(id);
    }

    private static @Nullable StateRecord suppression(WriteRequest request, WritePlan.Ready plan) {
        if (plan.dependency().isEmpty() || !(request.target() instanceof SubjectRef.Entity entity)
                || entity.kind() != SubjectRef.Kind.MOB || plan.participants().size() != 1
                || !plan.participants().getFirst().subject().equals(entity)
                || !entity.dimension().equals(request.level().dimension().location())
                || !(request.level().getEntity(entity.entityId()) instanceof LivingEntity holder)
                || holder instanceof Player || !holder.isAlive()) return null;
        var state = OverwriteStates.find(holder, plan.dependency().orElseThrow());
        return state != null && state.handler() == Handler.CORPSE_INTERVENTION && SUPPRESSION.equals(state.operation())
                && state.corpseData() != null && state.target().equals(holder.getUUID())
                && state.expiresGameTime() > request.gameTime()
                && state.expiresGameTime() - request.gameTime() == plan.durationTicks() ? state : null;
    }

    static boolean validDependency(ExternalLedgerRecord row) {
        var old = row.suspended();
        return old != null && RELIEF.equals(row.operation()) && CUSTODY.equals(row.handler())
                && row.session().isEmpty() && row.expires().orElse(0) == old.expiresGameTime()
                && row.target() instanceof SubjectRef.Entity entity && entity.kind() == SubjectRef.Kind.MOB
                && old.target().equals(entity.entityId()) && old.handler() == Handler.CORPSE_INTERVENTION
                && SUPPRESSION.equals(old.operation()) && old.corpseData() != null && old.realm() == null
                && row.participants().size() == 1 && row.participants().getFirst().subject().equals(entity);
    }

    static boolean replacesRelief(ServerPlayer writer, Entity target, ResourceLocation operation) {
        if (!SUPPRESSION.equals(operation)) return false;
        var data = Ledger.get(writer.server).external;
        return data.targets(target.getUUID()).stream().map(data.rows::get).anyMatch(row -> row.suspended() != null);
    }

    void replacedSuppression(MinecraftServer server, StateRecord next) {
        if (!SUPPRESSION.equals(next.operation())) return;
        for (UUID id : List.copyOf(targets(next.target()))) {
            var row = rows.get(id);
            if (row != null && row.suspended() != null && !row.suspended().id().equals(next.id())) {
                finish(server, row, now(server), null, Reason.REPLACED);
            }
        }
    }

    public static RestoreOutcome restoreOwn(ServerPlayer author, UUID id) {
        if (!author.server.isSameThread()) return RestoreOutcome.UNAVAILABLE;
        return Ledger.get(author.server).external.manual(author.server, author, id);
    }

    boolean restoreAdmin(MinecraftServer server, UUID id) {
        return manual(server, null, id) == RestoreOutcome.RESTORED;
    }

    boolean restoreSubject(MinecraftServer server, @Nullable ServerPlayer actor, Entity target, UUID id) {
        if (visible(target.getUUID(), id, now(server)) == null) return false;
        return manual(server, actor, id) == RestoreOutcome.RESTORED;
    }

    private RestoreOutcome manual(MinecraftServer server, @Nullable ServerPlayer actor, UUID id) {
        var relief = relief(id);
        if (relief != null) {
            // Revoking the suspended write cancels the right to resume it. No native action is replayed.
            if (actor != null && !relief.suspended().author().equals(actor.getUUID()) || busy.contains(relief.id())) {
                return RestoreOutcome.CONFLICT;
            }
            finish(server, relief, now(server), actor, Reason.CLEANUP);
            return RestoreOutcome.RESTORED;
        }
        var row = rows.get(id);
        if (row == null || covered(id) || actor != null && !actor.getUUID().equals(row.author())) {
            return RestoreOutcome.CONFLICT;
        }
        long now = now(server);
        var reason = due(server, row, now);
        if (reason == null) reason = pending.getOrDefault(id, Reason.MANUAL);
        return process(server, row, now, actor, reason, false, null);
    }

    private static @Nullable OverwriteProvider provider(ExternalLedgerRecord row) {
        var registration = OverwriteDefinitions.current().providers().find(row.handler()).orElse(null);
        if (registration == null) return null;
        var schema = registration.schemas().get(row.operation());
        return schema != null && schema.receiptVersion() == row.receipt().version() ? registration.provider() : null;
    }

    private static boolean complete(MinecraftServer server, ResourceLocation handler, UUID id) {
        if (!server.isSameThread()) return false;
        var data = Ledger.get(server).external;
        var row = data.rows.get(id);
        if (row == null || !row.handler().equals(handler) || provider(row) == null || data.busy.contains(id)) return false;
        data.finish(server, row, now(server), null, Reason.CLEANUP);
        return true;
    }

    private RestoreOutcome process(MinecraftServer server, ExternalLedgerRecord row, long now,
            @Nullable ServerPlayer actor, Reason reason, boolean reconcile, @Nullable ServerPlayer viewer) {
        if (rows.get(row.id()) != row || !busy.add(row.id())) return RestoreOutcome.CONFLICT;
        try {
            var owner = provider(row);
            if (owner == null) return defer(row, reason, reconcile, RestoreOutcome.UNAVAILABLE);
            Entity resume = null;
            if (!reconcile && reason == Reason.MANUAL && row.suspended() != null) {
                resume = lookup(server, row.target().dimension(), row.suspended().target());
                if (resume == null) return defer(row, reason, false, RestoreOutcome.UNAVAILABLE);
                if (!resume.isAlive() || OverwriteStates.records(resume).stream()
                        .anyMatch(state -> SUPPRESSION.equals(state.operation()))) {
                    finish(server, row, now, actor, Reason.REPLACED);
                    return RestoreOutcome.SUPERSEDED;
                }
            }
            RestoreContext context = row.context(server, now, actor, reason);
            RestoreOutcome outcome;
            try {
                outcome = Objects.requireNonNull(reconcile ? owner.reconcile(context, row.receipt())
                        : owner.restore(context, row.receipt()));
            } catch (RuntimeException | LinkageError error) {
                LOGGER.warn("Could not process external overwrite {} ({})", row.id(), row.handler(), error);
                return defer(row, reason, reconcile, RestoreOutcome.UNAVAILABLE);
            }
            switch (outcome) {
                case RESTORED, FINISHED, SUPERSEDED -> {
                    if (resume != null && outcome == RestoreOutcome.RESTORED) {
                        OverwriteStates.resume(ledger, resume, row.suspended());
                    }
                    finish(server, row, now, actor, reason);
                }
                case ACTIVE -> {
                    if (reconcile) publishChange(server, row, now, actor, reason, viewer);
                    else return defer(row, reason, false, RestoreOutcome.CONFLICT);
                }
                case UNAVAILABLE, CONFLICT -> {
                    return defer(row, reason, reconcile, outcome);
                }
            }
            return outcome;
        } finally {
            busy.remove(row.id());
        }
    }

    private RestoreOutcome defer(ExternalLedgerRecord row, Reason reason, boolean reconcile, RestoreOutcome outcome) {
        // A pending teardown must run before a later join can reconnect the effect.
        if (!reconcile) {
            if (reason == Reason.MANUAL && outcome == RestoreOutcome.CONFLICT) {
                if (pending.remove(row.id(), reason)) ledger.setDirty();
            } else if (pending.put(row.id(), reason) != reason) ledger.setDirty();
        }
        return outcome;
    }

    private void finish(MinecraftServer server, ExternalLedgerRecord row, long now,
            @Nullable ServerPlayer actor, Reason reason) {
        if (rows.get(row.id()) != row) return;
        unindex(row);
        holdBack(row);
        publishChange(server, row, now, actor, reason, null);
        for (UUID prior : row.covered()) {
            if (!covered(prior)) reconnect(server, prior, now, Reason.LOAD, null);
        }
    }

    private void publishChange(MinecraftServer server, ExternalLedgerRecord row, long now, @Nullable ServerPlayer actor,
            Reason reason, @Nullable ServerPlayer viewer) {
        // Publication has already committed. A failing observer must not turn success into a refund or replay.
        try {
            sync(server, row, now, actor, reason, viewer);
        } catch (RuntimeException | LinkageError error) {
            LOGGER.warn("Failed to resolve viewers for external overwrite {}", row.id(), error);
        }
    }

    private void sync(MinecraftServer server, ExternalLedgerRecord row, long now, @Nullable ServerPlayer actor,
            Reason reason, @Nullable ServerPlayer viewer) {
        var context = row.context(server, now, actor, reason);
        var recipients = new LinkedHashMap<UUID, ServerPlayer>();
        var audience = row.entities();
        audience.add(row.author());
        if (row.suspended() != null) audience.add(row.suspended().author());
        for (var id : row.covered()) {
            var prior = rows.get(id);
            if (prior != null) audience.add(prior.author());
        }
        if (viewer != null) {
            recipients.put(viewer.getUUID(), viewer);
        } else {
            if (actor != null) recipients.put(actor.getUUID(), actor);
            for (var id : audience) {
                var player = server.getPlayerList().getPlayer(id);
                if (player != null) recipients.putIfAbsent(id, player);
            }
            // The provider decides which native visuals a tracker may see. The ledger itself remains private.
            for (var part : row.participants()) {
                for (var id : ExternalLedgerRecord.entities(part.subject()).toList()) {
                    var entity = current(server, part.subject().dimension(), id);
                    if (entity == null || !(entity.level() instanceof ServerLevel level)) continue;
                    if (entity instanceof ServerPlayer player) recipients.putIfAbsent(id, player);
                    for (var watcher : level.getChunkSource().chunkMap.getPlayersWatching(entity)) {
                        recipients.putIfAbsent(watcher.getUUID(), watcher);
                    }
                }
            }
        }
        var owner = provider(row);
        for (var player : recipients.values()) {
            try {
                if (owner != null) owner.sync(context, row.receipt(), player);
            } catch (RuntimeException | LinkageError error) {
                LOGGER.warn("Failed native sync for external overwrite {}", row.id(), error);
            }
            if (viewer == null && audience.contains(player.getUUID())
                    && (reason != Reason.LOAD || !rows.containsKey(row.id()))) publishLedger(player);
        }
    }

    /** Once this tick is over he is sent what is written on him, if he is in the game then. Server thread. */
    static void publishLater(ServerPlayer player) {
        UNTOLD.add(player.getUUID());
    }

    private static void publishUntold(MinecraftServer server) {
        if (UNTOLD.isEmpty()) return;
        var players = List.copyOf(UNTOLD);
        UNTOLD.clear();
        players.stream().map(server.getPlayerList()::getPlayer).filter(Objects::nonNull).forEach(ExternalLedger::publishLedger);
    }

    private static void publishLedger(ServerPlayer player) {
        try {
            publish.accept(player);
        } catch (RuntimeException | LinkageError error) {
            LOGGER.warn("Failed to publish external overwrites for {}", player.getUUID(), error);
        }
    }

    private static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    private static @Nullable Reason due(MinecraftServer server, ExternalLedgerRecord row, long now) {
        if (row.expires().isPresent() && now >= row.expires().getAsLong()) return Reason.EXPIRED;
        if (row.session().isPresent()) {
            UUID session = row.session().get();
            if (!TwohRealm.isSessionLive(server, session)) return Reason.REALM_EXIT;
            for (var part : row.participants()) {
                for (UUID id : ExternalLedgerRecord.entities(part.subject()).toList()) {
                    Entity target = lookup(server, part.subject().dimension(), id);
                    if (target != null && !TwohRealm.isInSession(target, session)) return Reason.REALM_EXIT;
                }
            }
        } else if (row.intent() == Intent.HOSTILE && LivingOverwriteHandlers.enforcing()) {
            int seconds = TwohConfig.playerStateAutoEndSeconds();
            if (seconds > 0 && now - row.created() >= seconds * 20L) {
                for (var part : row.participants()) {
                    if (part.subject().kind() == SubjectRef.Kind.PLAYER) return Reason.EXPIRED;
                    for (UUID id : ExternalLedgerRecord.entities(part.subject()).toList()) {
                        if (!row.author().equals(id) && server.getPlayerList().getPlayer(id) != null) return Reason.EXPIRED;
                    }
                }
            }
        }
        return null;
    }

    private @Nullable RestoreOutcome reconnect(MinecraftServer server, UUID id, long now, Reason reason,
            @Nullable ServerPlayer viewer) {
        var row = rows.get(id);
        // An undo that brings somebody back is asked for again by whoever sees him come, and that is not how it ends.
        if (row == null || covered(id) || busy.contains(id)) return null;
        var cleanup = due(server, row, now);
        if (cleanup == null) cleanup = pending.get(id);
        if (cleanup == Reason.MANUAL) {
            var outcome = process(server, row, now, server.getPlayerList().getPlayer(row.author()), cleanup, false, null);
            if (outcome != RestoreOutcome.UNAVAILABLE) notedUndo.ended(server, row.authored(), row.participants(), outcome);
            return outcome;
        }
        if (cleanup != null) return process(server, row, now, null, cleanup, false, null);
        return process(server, row, now, null, reason, true, viewer);
    }

    private static void loadServer(MinecraftServer server) {
        var data = Ledger.get(server).external;
        long now = now(server);
        for (UUID id : List.copyOf(data.rows.keySet())) data.reconnect(server, id, now, Reason.LOAD, null);
        var viewers = new HashSet<UUID>();
        for (var row : data.rows.values()) {
            viewers.add(row.author());
            viewers.addAll(row.entities());
            if (row.suspended() != null) viewers.add(row.suspended().author());
        }
        viewers.stream().map(server.getPlayerList()::getPlayer).filter(Objects::nonNull).forEach(ExternalLedger::publishLedger);
    }

    static void tick(MinecraftServer server, long now) {
        var data = Ledger.get(server).external;
        data.turning.clear();
        if (!data.unsettled.isEmpty()) {
            var ids = List.copyOf(data.unsettled);
            data.unsettled.clear();
            ids.stream().map(data.rows::get).filter(Objects::nonNull).forEach(row -> data.bodyGone(server, row));
        }
        if (!data.joined.isEmpty()) {
            var ids = List.copyOf(data.joined);
            data.joined.clear();
            for (UUID id : ids) data.reconnect(server, id, now, Reason.JOIN, null);
        }
        for (var id : List.copyOf(data.ticking)) {
            var row = data.rows.get(id);
            if (row == null || data.covered(id)) continue;
            Reason reason = due(server, row, now);
            boolean retry = data.retryDue(id, now);
            if (reason != null) {
                if (data.pending.get(id) != reason || retry) {
                    data.retryAfter(id, now, data.process(server, row, now, null, reason, false, null));
                }
            } else if (!data.pending.containsKey(id) && (retry || row.participants().stream()
                    .anyMatch(part -> part.durationTicks().orElse(0) > 0 && row.deadline(part) == now))) {
                // The owner expires just this member. The group receipt stays live for the remaining members.
                data.retryAfter(id, now, data.reconnect(server, id, now, Reason.JOIN, null));
            }
        }
        if (now % FIRST_RETRY_TICKS == 0) data.retryNoted(server, now);
        publishUntold(server);
    }

    /**
     * A join reaches most targets of an undo that could not be yet, whoever or whatever had asked for it. What waits for a place,
     * for a target that refused it or for somebody who is dead and comes back only by this undo is asked for again here.
     */
    private void retryNoted(MinecraftServer server, long now) {
        for (var id : List.copyOf(pending.keySet())) {
            if (!retries.containsKey(id) || retryDue(id, now)) {
                retryAfter(id, now, reconnect(server, id, now, Reason.JOIN, null));
            }
        }
    }

    private boolean retryDue(UUID id, long now) {
        var retry = retries.get(id);
        return retry != null && now >= retry[0];
    }

    /** A failed automatic step is retried with backoff; nothing else may happen to bring the target back. */
    private void retryAfter(UUID id, long now, @Nullable RestoreOutcome outcome) {
        if (!rows.containsKey(id) || outcome != RestoreOutcome.UNAVAILABLE && outcome != RestoreOutcome.CONFLICT) {
            retries.remove(id);
            return;
        }
        var previous = retries.get(id);
        long delay = previous == null ? FIRST_RETRY_TICKS : Math.min(MAX_RETRY_TICKS, previous[1] * 2);
        retries.put(id, new long[] {now + delay, delay});
    }

    /**
     * An arena is about to close, and all that was in it is still there. What was written for its time ends now, whoever is dead or
     * will be long on the way home; the last write goes first, since it can stand on an earlier one.
     */
    void endRealm(MinecraftServer server, UUID session) {
        // After a crash the arena is cleared out over many ticks, and the rows end by themselves.
        if (!TwohRealm.isSessionLive(server, session)) return;
        long now = now(server);
        var bound = rows.values().stream().filter(row -> row.session().filter(session::equals).isPresent())
                .sorted(Comparator.comparingLong(ExternalLedgerRecord::created)).toList();
        for (var row : bound.reversed()) {
            if (!covered(row.id())) process(server, row, now, null, Reason.REALM_EXIT, false, null);
        }
    }

    void endRealm(MinecraftServer server, UUID participant, @Nullable UUID session) {
        for (var id : associated(participant)) {
            var row = rows.get(id);
            if (row != null && row.session().isPresent() && !covered(id)
                    && (session == null || row.session().get().equals(session))) {
                process(server, row, now(server), null, Reason.REALM_EXIT, false, null);
            }
        }
    }

    /** A receipt of somebody the rewind left alone is as it was just before it. Every owner then looks after its bodies again. */
    void merge(ExternalLedger before, Left left) {
        var ids = new HashSet<>(rows.keySet());
        ids.addAll(before.rows.keySet());
        for (UUID id : ids) {
            var present = before.rows.get(id);
            var marked = rows.get(id);
            if ((present != null ? present : marked).entities().stream().noneMatch(left::being)) continue;
            if (marked != null) unindex(marked);
            if (present != null) {
                index(present);
                if (before.pending.containsKey(id)) pending.put(id, before.pending.get(id));
                ledger.setDirty();
            }
        }
        joined.addAll(rows.keySet());
    }

    void joined(MinecraftServer server, Entity entity) {
        if (rows.isEmpty()) return;
        // A chunk and the overworld ledger can have been saved on opposite sides of a suspension.
        if (!targets(entity.getUUID()).isEmpty() && entity instanceof LivingEntity living) {
            for (var state : OverwriteStates.records(living)) {
                if (relief(state.id()) != null) OverwriteStates.suspend(ledger, living, state);
                else replacedSuppression(server, state);
            }
        }
        // EntityJoinLevelEvent runs before the UUID lookup is populated. Dispatch on the first server tick.
        joined.addAll(targets(entity.getUUID()));
        // Who was away is back. An undo that waits for a place now has to ask again while that is still kept loaded.
        for (UUID id : targets(entity.getUUID())) retries.computeIfPresent(id, (same, wait) -> new long[] {0, FIRST_RETRY_TICKS});
    }

    void destroyed(MinecraftServer server, UUID target) {
        for (UUID id : List.copyOf(targets(target))) {
            var row = rows.get(id);
            if (row == null) continue;
            if (turning.contains(target) && provider(row) instanceof FollowingProvider) unsettled.add(id);
            else bodyGone(server, row);
        }
    }

    private void bodyGone(MinecraftServer server, ExternalLedgerRecord row) {
        if (row.suspended() != null) {
            finish(server, row, now(server), null, Reason.DEATH);
        } else if (row.participants().size() > 1 || row.target().kind() == SubjectRef.Kind.ITEM_ENTITY) {
            // A group may still have living members. A dropped item may have moved to a carrier.
            process(server, row, now(server), null, Reason.DEATH, true, null);
        } else {
            process(server, row, now(server), null, Reason.DEATH, false, null);
        }
    }

    private static void beforeTurning(LivingConversionEvent.Pre event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        var data = Ledger.get(level).external;
        var being = event.getEntity().getUUID();
        if (!data.targets(being).isEmpty()) data.turning.add(being);
    }

    /** The game has made {@code body} of {@code former}. A write that its provider brings over goes on there under the same id. */
    void turned(MinecraftServer server, LivingEntity former, LivingEntity body) {
        for (UUID id : List.copyOf(targets(former.getUUID()))) {
            var row = rows.get(id);
            if (row == null || busy.contains(id) || !(provider(row) instanceof FollowingProvider owner)) continue;
            unsettled.remove(id);
            var receipt = follow(owner, row, former, body);
            if (receipt == null) {
                finish(server, row, now(server), null, Reason.DEATH);
                continue;
            }
            var undo = pending.get(id);
            unindex(row);
            holdBack(row);
            index(row.turned(former, body, receipt));
            if (undo != null) pending.put(id, undo);
            joined.add(id);
        }
    }

    private static @Nullable Receipt follow(FollowingProvider owner, ExternalLedgerRecord row, LivingEntity former, LivingEntity body) {
        try {
            var receipt = owner.follow(row.id(), row.receipt(), former, body);
            if (receipt == null || receipt.version() == row.receipt().version()) return receipt;
            LOGGER.warn("External overwrite {} ({}) went over to another body with a receipt of version {}", row.id(),
                    row.handler(), receipt.version());
        } catch (RuntimeException | LinkageError error) {
            LOGGER.warn("Could not bring external overwrite {} ({}) over to another body", row.id(), row.handler(), error);
        }
        return null;
    }

    void cloned(ServerPlayer player) {
        for (UUID id : List.copyOf(targets(player.getUUID()))) {
            var row = rows.get(id);
            if (row != null && (TwohConfig.overwriteEndsOnDeath() || row.session().isPresent())) {
                process(player.server, row, now(player.server), null, Reason.DEATH, false, null);
            }
        }
    }

    private static void refresh(Player player) {
        if (!(player instanceof ServerPlayer viewer)) return;
        var data = Ledger.get(viewer.server).external;
        var ids = data.associated(viewer.getUUID());
        for (var id : ids) {
            data.joined.remove(id);
            data.reconnect(viewer.server, id, now(viewer.server), Reason.JOIN, viewer);
        }
        if (!ids.isEmpty()) publishLedger(viewer);
    }

    private static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)) return;
        var data = Ledger.get(viewer.server).external;
        for (var id : List.copyOf(data.targets(event.getTarget().getUUID()))) {
            data.reconnect(viewer.server, id, now(viewer.server), Reason.TRACKING, viewer);
        }
    }

    static void registerEvents(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, (ServerStartedEvent event) -> loadServer(event.getServer()));
        bus.addListener(EventPriority.LOWEST, (OnDatapackSyncEvent event) -> {
            if (event.getPlayer() == null) loadServer(event.getPlayerList().getServer());
        });
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> refresh(event.getEntity()));
        bus.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> refresh(event.getEntity()));
        bus.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> refresh(event.getEntity()));
        bus.addListener(ExternalLedger::tracking);
        bus.addListener(EventPriority.LOWEST, ExternalLedger::beforeTurning);
        bus.addListener(EventPriority.HIGHEST, (ServerTickEvent.Post event) -> tick(event.getServer(), now(event.getServer())));
    }
}
