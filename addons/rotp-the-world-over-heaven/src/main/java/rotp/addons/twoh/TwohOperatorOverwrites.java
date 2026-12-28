package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteLog;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.race.RaceOperatorWrites;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition;
import rotp.addons.twoh.worldrules.WorldRuleZone;
import rotp.core.api.history.WorldHistory;

/**
 * Every overwrite that lasts, as an operator sees it, whoever wrote it. Neither the Stand's switch nor its author's reach or
 * souls bind him. World rules and the dead have commands of their own.
 */
public final class TwohOperatorOverwrites {
    /**
     * @param target  the last argument of the list's line: a name, or the place of what has none
     * @param created the game time in ticks at which it was written, the last time if it was written on again; 0 if nobody knows
     * @param beings  whose body it is written on or lies in, and who would have to give something up for its undo
     */
    public record Row(UUID id, ResourceLocation operation, Object target, UUID author, long created, Set<UUID> beings) {}

    public enum Outcome {
        DONE,
        /** Noted: it is done as soon as its target can be reached. */
        WAITS,
        /** Its target is not here now. Nothing was noted. */
        AWAY,
        REFUSED,
        MISSING
    }

    /** What one author wrote, or what is written around a place. */
    public record Query(MinecraftServer server, @Nullable UUID author, @Nullable ServerLevel level, @Nullable AABB area) {
        public static Query by(MinecraftServer server, UUID author) {
            return new Query(server, author, null, null);
        }

        public static Query around(ServerLevel level, AABB area) {
            return new Query(level.getServer(), null, level, area);
        }

        public boolean asks(UUID writer, BiPredicate<ServerLevel, AABB> there) {
            return (author == null || author.equals(writer)) && (area == null || there.test(level, area));
        }

        /** @param body null for a target that is not here: it stands nowhere */
        public boolean asks(UUID writer, @Nullable Entity body) {
            return asks(writer, (level, area) -> body != null && body.level() == level && area.intersects(body.getBoundingBox()));
        }

        public boolean asks(UUID writer, ResourceLocation dimension, Vec3 position) {
            return asks(writer, (level, area) -> level.dimension().location().equals(dimension) && area.contains(position));
        }
    }

    private record Store(Function<Query, List<Row>> rows, BiFunction<MinecraftServer, UUID, Outcome> revoke) {}

    private record Stored(Store store, Row row) {}

    private static final Store FORMS = new Store(TwohOperatorOverwrites::forms, TwohOperatorOverwrites::revokeForm);
    private static final Store PLACES = new Store(OwnWrites::operatorPlaces, OwnWrites::revokePlace);

    /**
     * Beings first, then blocks and things that were erased or reshaped: what is written on one of them can only be undone
     * once it is there again.
     */
    private static final List<Store> STORES = List.of(
            new Store(DisplacedPlayers::operatorRows, DisplacedPlayers::revoke),
            FORMS,
            new Store(OwnWrites::operatorRows, OwnWrites::revoke),
            new Store(OwnWrites::operatorCells, OwnWrites::revokeCells),
            PLACES,
            new Store(RaceOperatorWrites::operatorRows, RaceOperatorWrites::revoke),
            new Store(OverwriteStates::operatorRows, OverwriteStates::revoke),
            new Store(StandOverwrites::operatorRows, StandOverwrites::revoke),
            new Store(TwohProjectileStasis::operatorRows, TwohProjectileStasis::revoke),
            new Store(TwohOperatorOverwrites::blocks, (server, id) -> BlockOverwrites.revoke(server, id) ? Outcome.DONE : Outcome.MISSING),
            new Store(TwohTimeFlow::operatorRows, TwohTimeFlow::revoke));

    /** Who takes something back, for the log. */
    private static final String OPERATOR = "An operator";
    private static final String RETURN_TO_ZERO = "Return to Zero";

    private TwohOperatorOverwrites() {}

    public static List<Row> list(Query query) {
        return STORES.stream().flatMap(store -> store.rows().apply(query).stream().sorted(Comparator.comparing(Row::id))).toList();
    }

    public static Outcome revert(MinecraftServer server, UUID id) {
        for (Store store : STORES) {
            Outcome outcome = revoke(server, store.revoke(), id, OPERATOR);
            if (outcome == Outcome.MISSING) continue;
            refreshPages(server);
            return outcome;
        }
        return Outcome.MISSING;
    }

    /** @return how many of the author's overwrites ended in which way */
    public static Map<Outcome, Integer> clear(MinecraftServer server, UUID author) {
        var outcomes = new EnumMap<Outcome, Integer>(Outcome.class);
        var tried = new HashSet<UUID>();
        for (Store store : STORES) {
            // A write that lay under another one is on the list only once that is gone.
            boolean more = true;
            while (more) {
                more = false;
                for (Row row : store.rows().apply(Query.by(server, author))) {
                    if (!tried.add(row.id())) continue;
                    Outcome outcome = revoke(server, store.revoke(), row.id(), OPERATOR);
                    outcomes.merge(outcome, 1, Integer::sum);
                    more |= outcome == Outcome.DONE;
                }
            }
        }
        refreshPages(server);
        return outcomes;
    }

    /** As {@link #takeBackSince(ServerLevel, AABB, Set, long, Predicate)}, with nobody who goes back from outside the region. */
    public static Map<UUID, Integer> takeBackSince(ServerLevel level, AABB region, long momentGameTime, Predicate<UUID> writers) {
        return takeBackSince(level, region, Set.of(), momentGameTime, writers);
    }

    /**
     * Takes back what was written in a region after a moment, newest first, as an operator would, and ends the world rules
     * and time flows laid on an area there since. Of a being's forms only those written since go, while an operator also takes
     * along the creatures its author had made of it before. It touches nobody who has The World Over Heaven: his body stays as
     * it is and nothing is taken from him. What he gave for a write he gets back with its undo.
     *
     * @param beings         on whom it is taken back wherever they are
     * @param momentGameTime in ticks; what was written in that very tick stays
     * @param writers        whose writes may be taken back
     * @return how many writes of each author have ended. One that waits for its target is noted, as ever, and not counted
     */
    public static Map<UUID, Integer> takeBackSince(ServerLevel level, AABB region, Set<UUID> beings, long momentGameTime,
            Predicate<UUID> writers) {
        MinecraftServer server = level.getServer();
        var ended = new LinkedHashMap<UUID, Integer>();
        endAreaRulesSince(level, region, momentGameTime, writers).forEach(author -> ended.merge(author, 1, Integer::sum));
        for (var flow : TwohTimeFlow.endAreasSince(level, region, momentGameTime, writers)) {
            OverwriteLog.undone(RETURN_TO_ZERO, TwohTimeFlow.ID + " " + flow.id());
            ended.merge(flow.caster(), 1, Integer::sum);
        }
        var settled = new HashSet<UUID>();
        // What lay under another write, or on a being that was gone, can only be undone after that one.
        boolean more = true;
        while (more) {
            more = false;
            for (Stored write : mayGoSince(level, region, beings, momentGameTime, writers)) {
                Row row = write.row();
                if (settled.contains(row.id())) continue;
                // One place at most is written in a piece of work at the safe point, and what is left to do of it comes when
                // that piece is over. After the rewind of the same piece it would be done to a world that is another by then.
                if (write.store() == PLACES && WorldHistory.atSafePoint(server)) {
                    settled.add(row.id());
                    WorldHistory.runAtSafePoint(server, () -> {
                        if (revoke(server, PLACES.revoke(), row.id(), RETURN_TO_ZERO) == Outcome.DONE) refreshPages(server);
                    });
                    continue;
                }
                boolean form = write.store() == FORMS;
                List<UUID> authors = form ? ConversionService.writersSince(server, row.id(), momentGameTime,
                        author -> mayGo(row, author, writers)) : List.of(row.author());
                Outcome outcome = revoke(server, form ? (at, id) -> endForm(at, id, () ->
                        ConversionService.restoreNewest(at, id, authors.size())) : write.store().revoke(), row.id(), RETURN_TO_ZERO);
                if (outcome == Outcome.AWAY || outcome == Outcome.MISSING) continue;
                settled.add(row.id());
                if (outcome == Outcome.DONE) {
                    authors.forEach(author -> ended.merge(author, 1, Integer::sum));
                    more = true;
                } else {
                    OverwriteLog.line("{} and {} {}: {}", RETURN_TO_ZERO, row.operation(), row.id(), outcome);
                }
            }
        }
        OwnItems.takeBackSince(level, region, momentGameTime, writers).forEach((author, writes) ->
                ended.merge(author, writes.size(), Integer::sum));
        if (!ended.isEmpty()) refreshPages(server);
        return ended;
    }

    /**
     * Whether something stands in a region, or on one of these beings wherever they are, that was written after a moment. It
     * only asks. As in {@link #takeBackSince}, a rule or a time flow of a dimension, a world or the server does not count.
     *
     * @param momentGameTime in ticks; what was written in that very tick does not count
     * @param writers        whose writes are asked for
     */
    public static boolean isWrittenSince(ServerLevel level, AABB region, Set<UUID> beings, long momentGameTime,
            Predicate<UUID> writers) {
        return !areaRulesSince(level, region, momentGameTime, writers).isEmpty()
                || !TwohTimeFlow.areasSince(level, region, momentGameTime, writers).isEmpty()
                || OwnItems.isWrittenSince(level, region, beings, momentGameTime, writers)
                // The row of a form names the writer of the last one only.
                || writtenSince(level, region, beings, momentGameTime).anyMatch(write -> writers.test(write.row().author())
                        || write.store() == FORMS && ConversionService.writersSince(level.getServer(), write.row().id(), momentGameTime,
                                any -> true).stream().anyMatch(writers));
    }

    private static List<UUID> endAreaRulesSince(ServerLevel level, AABB region, long momentGameTime, Predicate<UUID> writers) {
        var owners = new ArrayList<UUID>();
        for (WorldRuleZone zone : areaRulesSince(level, region, momentGameTime, writers)) {
            if (TwohWorldRules.remove(level.getServer(), zone.id())) {
                OverwriteLog.undone(RETURN_TO_ZERO, zone.rule() + " " + zone.id());
                owners.add(zone.owner());
            }
        }
        return owners;
    }

    /** A rule of a dimension, a world or the server reaches beyond any region: it is none of these. */
    private static List<WorldRuleZone> areaRulesSince(ServerLevel level, AABB region, long momentGameTime, Predicate<UUID> writers) {
        return TwohWorldRules.allZones(level.getServer()).stream().filter(zone -> zone.scope() == WorldRuleDefinition.Scope.AREA
                && zone.dimension().equals(level.dimension()) && zone.createdAt() > momentGameTime
                && region.contains(Vec3.atCenterOf(zone.center())) && writers.test(zone.owner())).toList();
    }

    private static List<Stored> mayGoSince(ServerLevel level, AABB region, Set<UUID> beings, long momentGameTime,
            Predicate<UUID> writers) {
        return writtenSince(level, region, beings, momentGameTime).filter(write -> mayGo(write.row(), write.row().author(), writers)
                        && write.row().beings().stream().noneMatch(being -> loaded(level.getServer(), being) instanceof LivingEntity body
                                && TheWorldOverHeavenAddon.isTwoh(body)))
                .sorted(Comparator.comparingLong((Stored write) -> write.row().created()).reversed()).toList();
    }

    /** What was written after a moment in a region, or on one of these beings wherever they are. */
    private static Stream<Stored> writtenSince(ServerLevel level, AABB region, Set<UUID> beings, long momentGameTime) {
        var there = stored(Query.around(level, region));
        var onThem = beings.isEmpty() ? Stream.<Stored>empty() : stored(new Query(level.getServer(), null, null, null))
                .filter(write -> !Collections.disjoint(write.row().beings(), beings));
        return Stream.concat(there, onThem).filter(write -> write.row().created() > momentGameTime);
    }

    private static Stream<Stored> stored(Query query) {
        return STORES.stream().flatMap(store -> store.rows().apply(query).stream().map(row -> new Stored(store, row)));
    }

    /** What somebody wrote on himself stays. */
    private static boolean mayGo(Row row, UUID author, Predicate<UUID> writers) {
        return writers.test(author) && !row.beings().contains(author);
    }

    private static Outcome revoke(MinecraftServer server, BiFunction<MinecraftServer, UUID, Outcome> undo, UUID id, String who) {
        try {
            var outcome = undo.apply(server, id);
            if (outcome == Outcome.DONE) OverwriteLog.undone(who, id.toString());
            return outcome;
        } catch (RuntimeException failure) {
            // One record that cannot be undone must not keep him from all the others.
            LogUtils.getLogger().error("[TWOH-OVERWRITE] {} could not revert {}", who, id, failure);
            return Outcome.REFUSED;
        }
    }

    private static void refreshPages(MinecraftServer server) {
        server.getPlayerList().getPlayers().forEach(DisplacedPlayers::refreshRows);
    }

    @Nullable
    public static Entity loaded(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity body = level.getEntity(id);
            if (body != null) return body;
        }
        return null;
    }

    private static List<Row> forms(Query query) {
        return ConversionService.records(query.server()).stream().filter(form -> {
            Entity holder = form.site().entity() == null ? null : loaded(query.server(), form.site().entity());
            return holder != null ? query.asks(form.author(), holder)
                    : query.asks(form.author(), form.site().dimension().location(), form.site().position());
        }).map(form -> new Row(form.id(), TheWorldOverHeavenAddon.id("form"), TwohOverwriteView.conversionName(form), form.author(),
                form.created(), Stream.of(form.subject(), form.site().entity()).filter(Objects::nonNull).collect(Collectors.toSet())))
                .toList();
    }

    private static Outcome revokeForm(MinecraftServer server, UUID id) {
        return endForm(server, id, () -> ConversionService.restoreAsAdmin(server, id));
    }

    private static Outcome endForm(MinecraftServer server, UUID id, Supplier<ConversionService.Outcome> undo) {
        var form = ConversionService.record(server, id).filter(RecordView::active).orElse(null);
        if (form == null) return Outcome.MISSING;
        var undone = undo.get();
        if (!undone.success()) return undone.waits() ? Outcome.WAITS : Outcome.REFUSED;
        TwohOverwriteRuntime.formEnded(form, undone);
        return Outcome.DONE;
    }

    private static List<Row> blocks(Query query) {
        return StreamSupport.stream(query.server().getAllLevels().spliterator(), false)
                .filter(level -> query.level() == null || query.level() == level)
                .flatMap(level -> BlockOverwrites.list(level, query.author(), query.area()).stream())
                .map(write -> new Row(write.id(), write.operation(), write.dimension() + " " + write.position().toShortString(),
                        write.author(), write.created(), Set.of())).toList();
    }
}
