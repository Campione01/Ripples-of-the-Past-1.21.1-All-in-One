package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.ExternalLedger;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteLog;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteStates.AuthoredRecord;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.area.AreaWrites;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.slots.CellLedger;
import rotp.addons.twoh.overwrite.slots.CellUndo;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.undo.FormWrites;
import rotp.addons.twoh.overwrite.undo.WriteLog;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.addons.twoh.overwrite.undo.WriteUndo;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan.Participant;

/**
 * What an author wrote and can take back, and the one way to do it: free, wherever he and the target are, and at once unless
 * it stands on himself.
 */
final class OwnWrites {
    static final ResourceLocation RESTORE = TheWorldOverHeavenAddon.id("restore_truth");
    private static final int RETRY_TICKS = 20;
    private static final ResourceLocation FORM = TheWorldOverHeavenAddon.id("form");
    private static final ResourceLocation ERASE = TheWorldOverHeavenAddon.id("erase");

    /**
     * The store that owns a row. World rules, time flows and changes of race are undone on their own pages. PLACE: a place
     * he has noted down, which is forgotten. AREA: a place that went back.
     */
    enum Kind { STATE, EXTERNAL, STASIS, STAND, CONVERSION, ERASED, BLOCK, ITEM, COVERED, CELL, PLACE, AREA }

    /**
     * DONE: the list without the row says it. AWAY: the target is not loaded or not online and the undo waits for it. NOTED:
     * the same, but the store that owns the row keeps the note and tries again. LATER: the target is there or a place is part
     * of the write, but its add-on cannot undo it now and is asked again. TOLD: the store gave its own words.
     */
    enum Outcome {
        DONE(null), AWAY("noted"), NOTED("noted"), LATER("later"), RUNNING("running"), OCCUPIED("occupied"), TOLD(null),
        FINISHED("finished"), SUPERSEDED("superseded"), CONFLICT("conflict"), UNAVAILABLE("unavailable"),
        STAND_TAKEN("stand_taken"), PROTECTED("protected"), KEPT("kept"), NO_ROOM("no_room");

        private final @Nullable String key;

        Outcome(@Nullable String key) {
            this.key = key == null ? null : "gui.rotp_twoh.external." + key;
        }

        /** Whether it is noted here and tried again. Its author hears of it when it fails in the end. */
        private boolean goesOn() {
            return this == AWAY || this == LATER || this == RUNNING || this == OCCUPIED;
        }
    }

    /** {@code place} is where the target is, or was last seen; null for the author himself and what he carries. */
    record Row(UUID id, Kind kind, ResourceLocation operation, Component target, @Nullable GlobalPos place, long created,
            boolean waiting) {
        private Component label() {
            return Component.translatable("gui.rotp_twoh.page.ledger.at", operationName(operation), target);
        }
    }

    /**
     * A change of form of his, on what has come of it.
     *
     * @param former what it was; null for something made out of nothing
     * @param bound  whether it ends with an arena of the Dark Dimension
     * @param end    the game time in ticks at which it ends by itself; 0 while only an undo does that
     */
    record Form(UUID id, @Nullable Component former, boolean bound, long end) {
        private static @Nullable Form of(@Nullable FormWrites.Row row) {
            if (row == null) return null;
            var write = row.write();
            return new Form(write.id(), row.former(), write.realm().isPresent(), write.end());
        }
    }

    private OwnWrites() {}

    static void register(IEventBus bus) {
        LedgerData.register(bus);
        WriteLog.register(bus);
        CellLedger.register(bus);
        ExternalLedger.onNotedUndo((server, write, participants, outcome) -> {
            if (outcome == RestoreOutcome.RESTORED) {
                var author = server.getPlayerList().getPlayer(write.author());
                TwohWriteFx.undone(server, author, write, null,
                        author == null ? TargetRef.NONE : inHisHand(author, write.operation(), participants));
            }
            ended(server, write.id(), of(outcome));
        });
        ConversionService.onLateUndo((level, form, now, at) -> {
            TwohWriteFx.undone(null, level, now.representation(), at);
            TwohOverwriteRuntime.formEnded(form, now);
        });
        bus.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer author) {
                NotedUndos.get(author.server).takeUntold(author.getUUID()).forEach(author::sendSystemMessage);
            }
        });
    }

    /** Newest first. */
    static List<Row> rows(ServerPlayer author) {
        var rows = new Rows(author);
        var server = author.server;
        for (var record : OverwriteStates.authored(author)) {
            rows.add(ExternalLedger.contains(server, record.id()) ? Kind.EXTERNAL : Kind.STATE, record);
        }
        for (var record : TwohProjectileStasis.authored(author)) rows.add(Kind.STASIS, record);
        for (var record : StandOverwrites.authored(author)) {
            var user = StandOverwrites.loadedUser(server, record);
            var name = Component.translatable("gui.rotp_twoh.page.ledger.at",
                    user == null ? record.targetName() : user.getDisplayName(), TwohOverwriteView.standName(record.key().standId()));
            rows.add(record.id(), Kind.STAND, record.operation().id(), name, record.key().userId(),
                    user == null ? place(record.dimension(), record.position()) : place(user), record.created(), false);
        }
        for (var record : ConversionService.recordsFor(author)) {
            rows.add(record.id(), Kind.CONVERSION, FORM, formed(server, record), record.subject(),
                    new GlobalPos(record.site().dimension(), BlockPos.containing(record.site().position())), record.created(),
                    record.waits());
        }
        for (var record : DisplacedPlayers.rowsWithWaiting(author)) {
            rows.add(record.id(), Kind.ERASED, ERASE, record.displayName(), record.targetId(),
                    place(record.dimension(), BlockPos.containing(record.position())), record.createdGameTime(), record.waiting());
        }
        for (var level : server.getAllLevels()) {
            for (var write : BlockOverwrites.list(level, author.getUUID(), null)) {
                var blocks = named(write.block().getName(), write.count(), write.alike());
                rows.add(write.id(), Kind.BLOCK, write.operation(),
                        write.look() == null ? blocks : formed(blocks, Looks.label(write.look().getName())),
                        null, new GlobalPos(level.dimension(), write.position()), write.created(), false);
            }
        }
        for (var write : OwnItems.rows(author)) {
            rows.add(write.id(), Kind.ITEM, write.operation(), named(write.name(), write.count(), true), author.getUUID(),
                    null, write.created(), false);
        }
        for (var write : WriteLog.all(server)) {
            if (!write.author().equals(author.getUUID())) continue;
            rows.add(write.id(), Kind.COVERED, write.operation(), covered(write), null, write.place(), write.created(), false);
        }
        for (var write : CellLedger.all(server)) {
            if (!write.author().equals(author.getUUID())) continue;
            rows.add(write.id(), Kind.CELL, write.operation(), inCells(write), write.being(), place(server, write), write.created(), false);
        }
        for (var place : AreaWrites.of(server, author.getUUID())) {
            rows.add(place.id(), place.noted() ? Kind.PLACE : Kind.AREA, place.operation(), place.name(), null, place.centre(),
                    place.gameTime(), false);
        }
        rows.all.sort(Comparator.comparingLong(Row::created).reversed().thenComparing(Row::id));
        return rows.all;
    }

    private static final class Rows {
        private final List<Row> all = new ArrayList<>();
        private final UUID author;
        private final NotedUndos notes;

        private Rows(ServerPlayer author) {
            this.author = author.getUUID();
            notes = NotedUndos.get(author.server);
        }

        private void add(Kind kind, AuthoredRecord record) {
            add(record.id(), kind, record.operation(), record.description(), record.target(),
                    place(record.dimension(), record.position()), record.created(), false);
        }

        private void add(UUID id, Kind kind, ResourceLocation operation, Component target, @Nullable UUID subject,
                @Nullable GlobalPos place, long created, boolean waiting) {
            all.add(new Row(id, kind, operation, target, author.equals(subject) ? null : place, created,
                    waiting || notes.waits(id)));
        }
    }

    private static GlobalPos place(ResourceLocation dimension, BlockPos position) {
        return new GlobalPos(ResourceKey.create(Registries.DIMENSION, dimension), position);
    }

    private static GlobalPos place(Entity target) {
        return new GlobalPos(target.level().dimension(), target.blockPosition());
    }

    /** Where its cells are now. The ledger hears of a body's place only when that leaves a level. */
    private static GlobalPos place(MinecraftServer server, CellLedger.Row write) {
        var body = TwohWriteFx.find(server, write.being());
        return body == null ? write.place() : place(body);
    }

    /** The first of several things written on together, and how many they are. */
    private static Component named(Component first, int count, boolean alike) {
        if (count == 1) return first;
        return alike ? Component.translatable("gui.rotp_twoh.page.ledger.count", first, count)
                : Component.translatable("gui.rotp_twoh.page.ledger.more", first, count - 1, count);
    }

    private static Component formed(MinecraftServer server, RecordView record) {
        return formed(former(server, record), TwohOverwriteView.conversionName(record));
    }

    private static @Nullable Component former(MinecraftServer server, RecordView record) {
        return record.player() ? playerName(server, record.subject()) : record.source();
    }

    /** By what change of form of his this block or thing is what it is; null when it is so by none. A being in it comes first. */
    static @Nullable Form form(ServerPlayer author, Resolution target) {
        var being = ObjectErasure.being(author.serverLevel(), target).orElse(null);
        if (being != null) {
            return being.active() && being.author().equals(author.getUUID())
                    ? new Form(being.id(), former(author.server, being), being.realm() != null, being.expires()) : null;
        }
        return target.entity() != null ? made(author, target.entity()) : target.position() == null ? null
                : Form.of(FormWrites.on(author.serverLevel(), target.position(), author.getUUID()));
    }

    /** The same for a creature that he made of something else. What he makes of a creature has a ledger of its own. */
    static @Nullable Form made(ServerPlayer author, Entity thing) {
        return Form.of(FormWrites.on(thing, author.getUUID()));
    }

    /** {@code source} is null for a thing made out of nothing. */
    private static Component formed(@Nullable Component source, Component result) {
        return source == null ? result : Component.translatable("gui.rotp_twoh.page.ledger.formed", source, result);
    }

    static Component operationName(ResourceLocation operation) {
        var definition = OverwriteDefinitions.current().operation(operation);
        return Component.translatable(definition != null ? definition.nameKey()
                : "overwrite.rotp_twoh.op." + operation.getNamespace() + "." + operation.getPath());
    }

    /** For a write on what nobody can name: a text takes no null, and every list that holds the write would break off there. */
    private static Component nameOrOperation(@Nullable Component name, ResourceLocation operation) {
        return name == null ? operationName(operation) : name;
    }

    private static Component covered(WriteLog.Write write) {
        var source = write.first().map(first -> named(first, write.count(), write.alike())).orElse(null);
        return nameOrOperation(write.result().map(result -> formed(source, result)).orElse(source), write.operation());
    }

    /** Whose cells, and what he has written on there. */
    private static Component inCells(CellLedger.Row write) {
        return Component.translatable("gui.rotp_twoh.page.ledger.at", write.holder(), thing(write));
    }

    /** What he has made, put, taken or erased in these cells. */
    static Component thing(CellLedger.Row write) {
        var first = write.changes().getFirst();
        var made = first.made().isEmpty() ? null : WriteRun.name(first.made());
        var was = first.was().isEmpty() ? null : WriteRun.name(first.was());
        var name = made == null ? was : write.way() == CellLedger.Way.REPLACED ? formed(was, made) : made;
        return named(nameOrOperation(name, write.operation()), write.changes().size(), false);
    }

    private static @Nullable Component playerName(MinecraftServer server, UUID id) {
        var online = server.getPlayerList().getPlayer(id);
        if (online != null) return online.getDisplayName();
        return server.getProfileCache().get(id).map(GameProfile::getName).map(Component::literal).orElse(null);
    }

    /** From his list. What stands on himself comes back when he has said his line, as whatever he writes on himself. */
    static void restore(ServerPlayer author, long shownId) {
        var row = listed(author, shownId);
        if (row != null && standsOnHimself(author, row)) {
            TwohOverwriteCharges.speakOnHimself(author, TwohSelfOverwrites.SelfWrite.takingBack(operationName(RESTORE),
                    () -> restoreNow(author, shownId)));
        } else {
            restoreNow(author, shownId);
        }
    }

    private static @Nullable Row listed(ServerPlayer author, long shownId) {
        return rows(author).stream().filter(candidate -> TwohOverwriteView.authoredStateId(candidate.id()) == shownId)
                .findFirst().orElse(null);
    }

    /** On his body, his own Stand or what he wears. What he holds or has in his bag is a thing like any other. */
    private static boolean standsOnHimself(ServerPlayer author, Row row) {
        if (row.place() != null) return false;
        return switch (row.kind()) {
            case ITEM -> OwnItems.wears(author, row.id());
            case CELL -> {
                var write = CellLedger.find(author.server, row.id());
                yield write != null && write.changes().stream().anyMatch(change -> TwohSelfOverwrites.isWorn(change.cell()));
            }
            default -> !TwohSelfOverwrites.standsInHisHand(author, row.operation(), row.id());
        };
    }

    /**
     * A target that is away is noted down and undone when it appears; a large write takes some ticks.
     *
     * @return whether it is undone or goes on by itself; if not he has been told why
     */
    private static boolean restoreNow(ServerPlayer author, long shownId) {
        var row = listed(author, shownId);
        // A place is given back at the end of this tick, when nothing else in the world is under way.
        if (row != null && row.kind() == Kind.AREA && !WorldHistory.atSafePoint(author.server)
                && WorldHistory.runAtSafePoint(author.server, () -> restoreNow(author, shownId))) return true;
        var outcome = row == null ? Outcome.FINISHED : undoOrNote(author.server, author.getUUID(), author, row);
        if (row != null && outcome == Outcome.DONE) OverwriteLog.undone(OverwriteLog.name(author), row.label().getString());
        // The list without the row is the answer to an undo that worked.
        tellUnlessDone(author, outcome);
        TwohOverwriteSession.syncRecords(author);
        return outcome == Outcome.DONE || outcome == Outcome.NOTED || outcome.goesOn();
    }

    /**
     * Takes back what a write had done when it broke off, and nothing he wrote before it. What has to wait goes on by itself,
     * and what cannot come back stays in his list; he is told of both.
     */
    static void takeBack(ServerPlayer author, Set<UUID> writes) {
        for (var row : rows(author)) {
            if (writes.contains(row.id())) tellUnlessDone(author, undoOrNote(author.server, author.getUUID(), author, row, true));
        }
    }

    /** Does the undo of one of his writes that he has pressed on the page or on the target itself; {@code id} is null if none is named. */
    static <T> T takingBack(ServerPlayer author, @Nullable UUID id, Supplier<T> undo) {
        long writtenAt = rows(author).stream().filter(row -> row.id().equals(id)).mapToLong(Row::created).findFirst()
                .orElse(TwohRewindJournal.NOT_KNOWN);
        return TwohRewindJournal.takingBack(writtenAt, undo);
    }

    static void tellUnlessDone(ServerPlayer author, Outcome outcome) {
        if (outcome != Outcome.DONE && outcome.key != null) {
            author.displayClientMessage(Component.translatable(outcome.key), true);
        }
    }

    /** He took this write back on the page, and its target is away. He is told when it has come back. */
    static void note(ServerPlayer author, UUID id) {
        rows(author).stream().filter(row -> row.id().equals(id)).findFirst().ifPresent(row -> NotedUndos.get(author.server)
                .note(new NotedUndos.Waiting(id, author.getUUID(), row.kind(), row.label(), true)));
    }

    /** All that was erased or reshaped, whoever did it. */
    static List<TwohOperatorOverwrites.Row> operatorRows(TwohOperatorOverwrites.Query query) {
        Set<UUID> here = query.area() == null ? Set.of() : WriteLog.within(query.level(), query.area());
        return WriteLog.all(query.server()).stream()
                .filter(write -> query.asks(write.author(), (level, area) -> here.contains(write.id())))
                .map(write -> operatorRow(write.id(), write.operation(), covered(write), write.place(), write.author(), write.created(),
                        Set.of())).toList();
    }

    /** All that was done to what lies in chests and on bodies, whoever did it. */
    static List<TwohOperatorOverwrites.Row> operatorCells(TwohOperatorOverwrites.Query query) {
        var server = query.server();
        return CellLedger.all(server).stream().filter(write -> {
            var body = TwohWriteFx.find(server, write.being());
            return body != null ? query.asks(write.author(), body)
                    : query.asks(write.author(), write.place().dimension().location(), Vec3.atCenterOf(write.place().pos()));
        }).map(write -> operatorRow(write.id(), write.operation(), inCells(write), place(server, write), write.author(), write.created(),
                Stream.of(write.being(), write.way() == CellLedger.Way.TAKEN ? write.author() : null)
                        .filter(Objects::nonNull).collect(Collectors.toSet()))).toList();
    }

    /** All places that went back, whoever wrote them. */
    static List<TwohOperatorOverwrites.Row> operatorPlaces(TwohOperatorOverwrites.Query query) {
        return AreaWrites.all(query.server()).stream()
                .filter(place -> place.writer() != null && query.asks(place.writer(), (level, area) ->
                        level.dimension().equals(place.centre().dimension()) && area.intersects(place.bounds())))
                .map(place -> operatorRow(place.id(), place.operation(), place.name(), place.centre(), place.writer(),
                        place.gameTime(), Set.of())).toList();
    }

    private static TwohOperatorOverwrites.Row operatorRow(UUID id, ResourceLocation operation, Component target, GlobalPos place,
            UUID author, long created, Set<UUID> beings) {
        return new TwohOperatorOverwrites.Row(id, operation, Component.translatable("gui.rotp_twoh.page.ledger.at", target,
                place.dimension().location() + " " + place.pos().toShortString()), author, created, beings);
    }

    /** An operator's undo of such a write. What it cannot finish now goes on by itself, and the write's author hears of it. */
    static TwohOperatorOverwrites.Outcome revoke(MinecraftServer server, UUID id) {
        var write = WriteLog.find(server, id);
        if (write == null) return TwohOperatorOverwrites.Outcome.MISSING;
        var outcome = undoOrNote(server, write.author(), null,
                new Row(id, Kind.COVERED, write.operation(), covered(write), write.place(), write.created(), false));
        if (outcome.goesOn()) return TwohOperatorOverwrites.Outcome.WAITS;
        // A write is over as well when something else stands in all of its places by now.
        return WriteLog.find(server, id) == null ? TwohOperatorOverwrites.Outcome.DONE : TwohOperatorOverwrites.Outcome.REFUSED;
    }

    static TwohOperatorOverwrites.Outcome revokeCells(MinecraftServer server, UUID id) {
        var write = CellLedger.find(server, id);
        if (write == null) return TwohOperatorOverwrites.Outcome.MISSING;
        var outcome = undoOrNote(server, write.author(), null,
                new Row(id, Kind.CELL, write.operation(), inCells(write), write.place(), write.created(), false));
        return outcome.goesOn() ? TwohOperatorOverwrites.Outcome.WAITS : CellLedger.find(server, id) == null
                ? TwohOperatorOverwrites.Outcome.DONE : TwohOperatorOverwrites.Outcome.REFUSED;
    }

    static TwohOperatorOverwrites.Outcome revokePlace(MinecraftServer server, UUID id) {
        var place = AreaWrites.find(server, id);
        if (place == null || place.writer() == null) return TwohOperatorOverwrites.Outcome.MISSING;
        var outcome = undoOrNote(server, place.writer(), null,
                new Row(id, Kind.AREA, place.operation(), place.name(), place.centre(), place.gameTime(), false));
        return outcome.goesOn() ? TwohOperatorOverwrites.Outcome.WAITS : outcome == Outcome.UNAVAILABLE
                ? TwohOperatorOverwrites.Outcome.REFUSED : TwohOperatorOverwrites.Outcome.DONE;
    }

    private static Outcome undoOrNote(MinecraftServer server, UUID writer, @Nullable ServerPlayer author, Row row) {
        return undoOrNote(server, writer, author, row, false);
    }

    private static Outcome undoOrNote(MinecraftServer server, UUID writer, @Nullable ServerPlayer author, Row row, boolean brokeOff) {
        var outcome = TwohRewindJournal.takingBack(row.created(), () -> undo(server, author, row.kind(), row.id(), brokeOff));
        var notes = NotedUndos.get(server);
        if (outcome.goesOn()) {
            notes.note(new NotedUndos.Waiting(row.id(), writer, row.kind(), row.label(), author != null));
        } else {
            notes.forget(row.id());
        }
        return outcome;
    }

    private static Outcome undo(MinecraftServer server, @Nullable ServerPlayer author, Kind kind, UUID id) {
        return undo(server, author, kind, id, false);
    }

    /**
     * The row is his: it came from his list. He may be offline by the time a target that was away appears.
     *
     * @param brokeOff the write goes because it broke off, and nobody asked for its undo
     */
    private static Outcome undo(MinecraftServer server, @Nullable ServerPlayer author, Kind kind, UUID id, boolean brokeOff) {
        try {
            return switch (kind) {
                case STATE -> undoState(server, author, id);
                case EXTERNAL -> undoExternal(server, author, id);
                case STASIS -> undoStasis(server, author, id);
                case STAND -> undoStand(server, author, id);
                case CONVERSION -> undoForm(server, author, id, brokeOff);
                case ERASED -> undoErasure(server, author, id);
                case BLOCK -> undoBlocks(server, author, id);
                case ITEM -> undoItem(author, id);
                case COVERED -> undoCovered(server, author, id);
                case CELL -> undoCells(server, author, id);
                case PLACE -> of(AreaWrites.forgetNote(server, id));
                case AREA -> undoArea(server, author, id);
            };
        } catch (RuntimeException failure) {
            // Noted down, it would fail every tick and take each new start of the server with it. The row stays for another try.
            LogUtils.getLogger().error("The undo of the {} write {} failed", kind, id, failure);
            return Outcome.UNAVAILABLE;
        }
    }

    private static Outcome undoState(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        var record = OverwriteStates.authoredState(server, id);
        if (record == null) return Outcome.FINISHED;
        var target = OverwriteStates.loadedEntityTarget(server, record);
        if (target == null) return Outcome.AWAY;
        var state = OverwriteStates.find(target, id);
        if (state == null) {
            OverwriteStates.dropEnded(server, id);
            return Outcome.FINISHED;
        }
        if (!OverwriteStates.restore(author, target, id)) {
            return state.handler() == Handler.CORPSE_INTERVENTION && author != null ? Outcome.TOLD : Outcome.UNAVAILABLE;
        }
        undone(author, target);
        if (target instanceof ServerPlayer player && player != author) TwohOverwriteSession.syncRecords(player);
        return Outcome.DONE;
    }

    private static Outcome undoExternal(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        if (author == null) return Outcome.AWAY;
        var write = OverwriteStates.authored(author).stream().filter(row -> row.id().equals(id)).findFirst().orElse(null);
        if (write == null) return Outcome.FINISHED;
        var before = TwohWriteFx.find(server, write.target());
        var item = itemOf(author, id);
        var outcome = ExternalLedger.restoreOwn(author, id);
        if (outcome == RestoreOutcome.UNAVAILABLE) return ExternalLedger.absent(server, id) ? Outcome.AWAY : Outcome.LATER;
        if (outcome == RestoreOutcome.RESTORED) TwohWriteFx.undone(server, author, write, before, item);
        return of(outcome);
    }

    /**
     * Where the item is that this write of his is on, as its picture names it; {@link TargetRef#NONE} when it is on anything
     * else. To be asked before the undo: afterwards nobody knows.
     */
    static TargetRef itemOf(ServerPlayer author, @Nullable UUID id) {
        if (id == null) return TargetRef.NONE;
        var cells = CellLedger.find(author.server, id);
        if (cells != null) return itemOf(cells, TwohWriteFx.find(author.server, cells.being()));
        var carried = OwnItems.place(author, id);
        if (carried != null) return carried;
        return OverwriteStates.authored(author).stream().filter(row -> row.id().equals(id)).findFirst()
                .map(row -> inHisHand(author, row.operation(), ExternalLedger.participants(author.server, id)))
                .orElse(TargetRef.NONE);
    }

    private static TargetRef itemOf(CellLedger.Row write, @Nullable Entity holder) {
        return TwohWriteFx.itemIn(write.changes().stream().map(CellLedger.Change::cell).toList(), holder);
    }

    /** The same of an add-on's write, which has him as its target when it is on a thing that he holds. */
    private static TargetRef inHisHand(ServerPlayer author, ResourceLocation operation, List<Participant> participants) {
        var definition = OverwriteDefinitions.current().operation(operation);
        if (definition == null || !TwohSelfOverwrites.isInHisHand(author, definition, () -> participants)) return TargetRef.NONE;
        return participants.stream().anyMatch(part -> part.subject() instanceof SubjectRef.Item item
                && item.location().startsWith("off")) ? TwohWriteFx.OFF_HAND : TwohWriteFx.MAIN_HAND;
    }

    private static Outcome undoStasis(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        var record = TwohProjectileStasis.row(server, id);
        if (record == null) return Outcome.FINISHED;
        var target = OverwriteStates.loadedEntityTarget(server, record);
        if (target == null) return Outcome.AWAY;
        if (!TwohProjectileStasis.restore(target, id)) return Outcome.FINISHED;
        undone(author, target);
        return Outcome.DONE;
    }

    private static Outcome undoStand(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        var record = StandOverwrites.row(server, id);
        if (record == null) return Outcome.FINISHED;
        return switch (StandOverwrites.restoreListed(server, id)) {
            case OK -> {
                var user = StandOverwrites.loadedUser(server, record);
                if (user != null) undone(author, user);
                yield Outcome.DONE;
            }
            case OFFLINE -> Outcome.AWAY;
            case LIMIT_REACHED -> Outcome.STAND_TAKEN;
            default -> Outcome.UNAVAILABLE;
        };
    }

    private static Outcome undoForm(MinecraftServer server, @Nullable ServerPlayer author, UUID id, boolean brokeOff) {
        var record = ConversionService.record(server, id).filter(RecordView::active).orElse(null);
        // An undo that has to wait is noted in the ledger of the forms, so nothing comes here without the author.
        if (record == null || author == null) return Outcome.FINISHED;
        var outcome = brokeOff ? ConversionService.breakOff(author, id) : ConversionService.restore(author, id, () -> true);
        switch (outcome.code()) {
            case SUCCESS -> {
                var level = server.getLevel(record.site().dimension());
                if (outcome.representation() != null) {
                    undone(author, outcome.representation());
                } else if (level != null) {
                    TwohWriteFx.undone(author, level, null, record.site().position());
                }
                TwohOverwriteRuntime.formEnded(record, outcome);
                return Outcome.DONE;
            }
            case CANCELLED, OFFLINE -> {
                return Outcome.NOTED;
            }
            case SPECIAL -> {
                return Outcome.PROTECTED;
            }
            case POSITION_UNSAFE -> {
                return Outcome.NO_ROOM;
            }
            default -> {
                return Outcome.UNAVAILABLE;
            }
        }
    }

    private static Outcome undoErasure(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        var record = DisplacedPlayers.row(server, id);
        // An erased player who was offline returns by himself at his next login.
        if (record == null) return Outcome.DONE;
        if (record.waiting()) return Outcome.AWAY;
        if (author == null || !DisplacedPlayers.restore(author, id)) return Outcome.UNAVAILABLE;
        if (DisplacedPlayers.row(server, id) != null) return Outcome.AWAY;
        for (var level : server.getAllLevels()) {
            var back = level.getEntity(record.targetId());
            if (back != null) undone(author, back);
        }
        return Outcome.DONE;
    }

    private static Outcome undoBlocks(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        for (var level : server.getAllLevels()) {
            var write = BlockOverwrites.listed(level, id);
            if (write == null || !BlockOverwrites.revoke(level, id)) continue;
            TwohWriteFx.undone(author, level, null, Vec3.atCenterOf(write.position()));
            return Outcome.DONE;
        }
        return Outcome.FINISHED;
    }

    private static Outcome undoItem(@Nullable ServerPlayer author, UUID id) {
        if (author == null) return Outcome.FINISHED;
        var item = itemOf(author, id);
        if (!OwnItems.undo(author, id)) return Outcome.FINISHED;
        undone(author, author, item);
        return Outcome.DONE;
    }

    private static Outcome undoCovered(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        var write = WriteLog.find(server, id);
        if (write == null) return Outcome.FINISHED;
        var outcome = stepCovered(server, write);
        if (outcome == Outcome.DONE) {
            TwohWriteFx.undone(author, Objects.requireNonNull(server.getLevel(write.place().dimension())), null,
                    Vec3.atCenterOf(write.place().pos()));
        }
        return outcome;
    }

    private static Outcome stepCovered(MinecraftServer server, WriteLog.Write write) {
        var level = server.getLevel(write.place().dimension());
        var back = new ArrayList<Entity>();
        var step = WriteUndo.step(server, write.id(), line -> tell(server, write.author(), line), back::add);
        if (level != null) {
            TwohOverwriteRuntime.writeEnded(level, write, back.isEmpty() ? null : back.getFirst());
            TwohOverwriteRuntime.blocksTurned(level);
        }
        return switch (step) {
            case DONE -> Outcome.DONE;
            case RUNNING -> Outcome.RUNNING;
            case AWAY -> Outcome.AWAY;
            case OCCUPIED -> Outcome.OCCUPIED;
            case KEPT -> Outcome.KEPT;
            case SUPERSEDED -> Outcome.SUPERSEDED;
            case NO_ROOM -> Outcome.NO_ROOM;
            case FINISHED -> Outcome.FINISHED;
        };
    }

    /**
     * Takes one of his changes of form back by a press on what it made, which shows it like any other press and tells him what is
     * against it. What has to wait goes on by itself.
     */
    static Outcome restoreForm(ServerPlayer author, WriteLog.Write write) {
        return noted(author, write.id(), stepCovered(author.server, write));
    }

    /** Notes an undo that goes on by itself, and drops the note of one that does not. */
    private static Outcome noted(ServerPlayer author, UUID id, Outcome outcome) {
        if (outcome.goesOn()) {
            note(author, id);
        } else {
            // noted by an earlier press, it would be told once more as over
            NotedUndos.get(author.server).forget(id);
        }
        return outcome;
    }

    private static Outcome undoCells(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        var write = CellLedger.find(server, id);
        if (write == null) return Outcome.FINISHED;
        var outcome = stepCells(server, write);
        if (outcome != Outcome.DONE) return outcome;
        var body = TwohWriteFx.find(server, write.being());
        if (body != null) {
            TwohWriteFx.undone(author, body, itemOf(write, body));
        } else {
            TwohWriteFx.undone(author, Objects.requireNonNull(server.getLevel(write.place().dimension())), null,
                    Vec3.atCenterOf(write.place().pos()), TwohWriteFx.CELL);
        }
        return outcome;
    }

    /**
     * Takes back what was written in cells until this arena closes, the newest first. What cannot be taken back now is tried again
     * once the arena is over.
     *
     * @param holder the one whose cells these are; null for all of them
     */
    static void endCells(MinecraftServer server, UUID arena, @Nullable UUID holder) {
        for (var write : CellLedger.all(server).reversed()) {
            if (write.realm().filter(arena::equals).isEmpty() || holder != null && !holder.equals(write.being())) continue;
            try {
                TwohRewindJournal.takingBack(write.created(), () -> CellUndo.step(server, write.id(), (stack, writer, writes) ->
                        OwnItems.takeOff(stack, writer, writes, server.registryAccess()), line -> {}));
            } catch (RuntimeException failure) {
                // The others are still to leave the arena.
                LogUtils.getLogger().error("Ending the write {} on cells with its arena failed", write.id(), failure);
            }
        }
    }

    private static Outcome stepCells(MinecraftServer server, CellLedger.Row write) {
        return switch (CellUndo.step(server, write.id(), (stack, writer, writes) ->
                OwnItems.takeOff(stack, writer, writes, server.registryAccess()), line -> tell(server, write.author(), line))) {
            case DONE -> Outcome.DONE;
            case RUNNING -> Outcome.RUNNING;
            case AWAY -> Outcome.AWAY;
            case NO_ROOM -> Outcome.NO_ROOM;
            case FINISHED -> Outcome.FINISHED;
        };
    }

    /** As {@link #restoreForm}, for one of his writes on cells and a press on the chest or body itself. */
    static Outcome restoreCells(ServerPlayer author, CellLedger.Row write) {
        return noted(author, write.id(), stepCells(author.server, write));
    }

    /** @param author the writer, if they are there and have asked for it themselves */
    private static Outcome undoArea(MinecraftServer server, @Nullable ServerPlayer author, UUID id) {
        var place = AreaWrites.find(server, id);
        if (place == null) return Outcome.FINISHED;
        var outcome = of(AreaWrites.undo(server, id, author != null));
        if (outcome == Outcome.DONE) {
            TwohWriteFx.undone(server.getPlayerList().getPlayer(place.writer()),
                    Objects.requireNonNull(server.getLevel(place.centre().dimension())), null,
                    Vec3.atCenterOf(place.centre().pos()));
        }
        return outcome;
    }

    private static Outcome of(AreaWrites.Undone undone) {
        return switch (undone) {
            case DONE -> Outcome.DONE;
            case NOT_YET -> Outcome.RUNNING;
            case NOTHING_LEFT -> Outcome.SUPERSEDED;
            case MISSING -> Outcome.FINISHED;
            case FAILED -> Outcome.UNAVAILABLE;
        };
    }

    /** A rewind keeps what he wrote, so it keeps what he took back too. */
    private static void undone(@Nullable ServerPlayer author, Entity target) {
        undone(author, target, TargetRef.NONE);
    }

    private static void undone(@Nullable ServerPlayer author, Entity target, TargetRef item) {
        TwohRewindJournal.recordEntity((ServerLevel) target.level(), target.getUUID(),
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
        TwohWriteFx.undone(author, target, item);
    }

    private static Outcome of(RestoreOutcome outcome) {
        return switch (outcome) {
            case RESTORED -> Outcome.DONE;
            case FINISHED -> Outcome.FINISHED;
            case SUPERSEDED -> Outcome.SUPERSEDED;
            case UNAVAILABLE -> Outcome.UNAVAILABLE;
            case CONFLICT, ACTIVE -> Outcome.CONFLICT;
        };
    }

    private static void tick(MinecraftServer server) {
        takeBackRunOut(server);
        boolean retry = server.getTickCount() % RETRY_TICKS == 0;
        for (var undo : NotedUndos.get(server).waiting()) {
            // An undo of many blocks does its share every tick.
            if (!retry && undo.kind() != Kind.COVERED) continue;
            // The external ledger retries by itself and reports back.
            if (undo.kind() == Kind.EXTERNAL) {
                if (!ExternalLedger.contains(server, undo.id())) ended(server, undo.id(), Outcome.FINISHED);
                continue;
            }
            if (undo.kind() == Kind.AREA) WorldHistory.runAtSafePoint(server, () -> undoNoted(server, undo));
            else undoNoted(server, undo);
        }
    }

    private static void undoNoted(MinecraftServer server, NotedUndos.Waiting undo) {
        var author = undo.kind() == Kind.AREA && !undo.pressed() ? null : server.getPlayerList().getPlayer(undo.author());
        var outcome = undo(server, author, undo.kind(), undo.id());
        // A Return to Zero has taken the place back itself before its turn came: that was the undo.
        if (undo.kind() == Kind.AREA && outcome == Outcome.FINISHED) outcome = Outcome.DONE;
        if (!outcome.goesOn()) ended(server, undo.id(), outcome);
    }

    /** Writes whose time is over. Their author chose it, so he only hears where something had to move to. */
    private static void takeBackRunOut(MinecraftServer server) {
        for (var write : WriteLog.runOut(server)) {
            if (goesOn(server, Kind.COVERED, write.id(), write.created())) continue;
            WriteLog.endsNoMore(server, write.id());
            syncRecords(server, write.author());
        }
        for (var write : CellLedger.runOut(server)) {
            if (goesOn(server, Kind.CELL, write.id(), write.created())) continue;
            CellLedger.endsNoMore(server, write.id());
            syncRecords(server, write.author());
        }
        for (var look : BlockOverwrites.runOut(server)) {
            undo(server, null, Kind.BLOCK, look.id());
            syncRecords(server, look.author());
        }
    }

    /** Where it does not, what did not come back stays in his list, for another try by hand. */
    private static boolean goesOn(MinecraftServer server, Kind kind, UUID id, long created) {
        // He has pressed the undo already, and that goes on by itself.
        return NotedUndos.get(server).waits(id)
                || TwohRewindJournal.takingBack(created, () -> undo(server, null, kind, id)).goesOn();
    }

    private static void syncRecords(MinecraftServer server, UUID writer) {
        var author = server.getPlayerList().getPlayer(writer);
        if (author != null) TwohOverwriteSession.syncRecords(author);
    }

    /** A noted undo came to an end. */
    private static void ended(MinecraftServer server, UUID id, Outcome outcome) {
        var undo = NotedUndos.get(server).forget(id);
        if (undo == null) return;
        if (outcome == Outcome.DONE) OverwriteLog.undone(undo.author().toString(), undo.label().getString());
        if (outcome.key != null) {
            tell(server, undo.author(), Component.translatable("gui.rotp_twoh.page.ledger.at", undo.label(),
                    Component.translatable(outcome.key)));
        }
        syncRecords(server, undo.author());
    }

    /** Now, or at his next login. In the chat: he may have pressed long ago, and the action bar is gone in a moment. */
    private static void tell(MinecraftServer server, UUID author, Component line) {
        var online = server.getPlayerList().getPlayer(author);
        if (online == null) {
            NotedUndos.get(server).keep(author, line);
        } else {
            online.sendSystemMessage(line);
        }
    }
}
