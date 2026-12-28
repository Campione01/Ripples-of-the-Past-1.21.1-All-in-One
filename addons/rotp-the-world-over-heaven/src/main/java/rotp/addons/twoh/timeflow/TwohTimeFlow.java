package rotp.addons.twoh.timeflow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohOperatorOverwrites.Outcome;
import rotp.addons.twoh.TwohOperatorOverwrites.Query;
import rotp.addons.twoh.TwohOperatorOverwrites.Row;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohTimeFlowAim;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.limits.TimeFlowScopeLimits;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeImmunities;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohTimeFlow {
    public static final ResourceLocation ID = TheWorldOverHeavenAddon.id("time_flow");
    private static final boolean STILL_SUPPORTED = supportsStill();
    private static final double SMALLEST_UNITS = 0.0625;
    private static final Map<MinecraftServer, Runtime> SERVERS = new HashMap<>();

    private TwohTimeFlow() {}

    // Older cores only admit positive rates. Check the actual record constructor: MIN_RATE is an
    // inlined constant and may remain the smallest *moving* rate even when zero is supported.
    private static boolean supportsStill() {
        try {
            new TimeFlowFields.Field(ID, TimeFlowFields.Scope.universe(), 0F, entity -> false);
            return true;
        } catch (IllegalArgumentException unsupported) {
            return false;
        }
    }

    /** When corpse unlocks are bypassed, absorbedParts reports the effective full count. */
    public record Limits(boolean available, int areaRadiusChunks, boolean dimension, boolean universe, boolean realm,
            float minimum, float maximum, int absorbedParts) {}

    /** The aimed block is needed only until he begins to speak. A written field stays at its saved chunk. */
    public record Selection(TimeFlowSpec spec, ResourceKey<Level> dimension, ChunkPos center, @Nullable UUID realm,
            @Nullable BlockPos aimedAt) {
        public Selection(TimeFlowSpec spec, ResourceKey<Level> dimension, ChunkPos center, @Nullable UUID realm) {
            this(spec, dimension, center, realm, null);
        }
    }

    public record Quote(Code code, long souls) {
        private static Quote refused(Code code) {
            return new Quote(code, 0);
        }
    }

    /** @param createdGameTime in ticks, of the last writing at this place; 0 for a flow saved before this was kept */
    public record Applied(UUID id, UUID caster, Selection selection, boolean registeredTypes, long createdGameTime) {
        public Applied(UUID id, UUID caster, Selection selection, long createdGameTime) {
            this(id, caster, selection, selection.spec().validChoices(), createdGameTime);
        }
    }

    public record ActiveRow(UUID id, TimeFlowSpec spec, ResourceLocation dimension, int chunkX, int chunkZ,
            @Nullable UUID realm, boolean effective) {}

    public static Limits limits(ServerPlayer caster) {
        var policy = Policy.current();
        var grade = TimeFlowScopeLimits.query(caster);
        var server = policy.world();
        boolean available = canWrite(caster, policy);
        boolean inscribed = available && TwohWorldRules.allowsScope(caster, Scope.AREA, true, server);
        return new Limits(available, inscribed ? grade.maxAreaRadiusChunks() : 0,
                inscribed && grade.dimensionAllowed() && TwohWorldRules.allowsScope(caster, Scope.DIMENSION, true, server),
                inscribed && grade.universeAllowed() && TwohWorldRules.allowsScope(caster, Scope.UNIVERSE, true, server),
                available && TwohRealm.ownSessionId(caster).isPresent(),
                STILL_SUPPORTED ? TimeFlowSpec.MIN_MULTIPLIER : TimeFlowSpec.FIRST_MOVING_RATE, policy.maximum(),
                grade.absorbedParts());
    }

    public static Selection select(ServerPlayer caster, TimeFlowSpec spec) {
        return new Selection(spec, caster.serverLevel().dimension(), caster.chunkPosition(), session(caster, spec));
    }

    /** An area written in one's own Heaven belongs to that Heaven: priced by it and ended with it. */
    @Nullable
    public static UUID session(ServerPlayer caster, TimeFlowSpec spec) {
        return spec.scope() == Scope.REALM || spec.scope() == Scope.AREA
                ? TwohRealm.ownSessionId(caster).orElse(null) : null;
    }

    public static Quote quote(ServerPlayer caster, Selection selection) {
        return quote(caster, selection, Policy.current());
    }

    private static Quote quote(ServerPlayer caster, Selection selection, Policy policy) {
        TimeFlowSpec spec = selection.spec();
        var settings = policy.world();
        if (!canWrite(caster, policy)) return Quote.refused(Code.DISABLED);
        if (!caster.isAlive()) return Quote.refused(Code.OFFLINE);
        if (!caster.serverLevel().dimension().equals(selection.dimension())) return Quote.refused(Code.TARGET_LOST);
        if (selection.aimedAt() != null && !TwohTimeFlowAim.reaches(caster, selection)) {
            return Quote.refused(Code.OUT_OF_REACH);
        }
        if (spec.multiplier() > policy.maximum()) return Quote.refused(Code.LIMIT_REACHED);
        var definition = definition();
        if (!spec.validShape() || definition == null || !definition.acceptsParameters(spec.multiplier(), "", "")
                || !spec.validNewChoices(caster.serverLevel())) return Quote.refused(Code.WRONG_TARGET);
        if (spec.still() && !STILL_SUPPORTED) return Quote.refused(Code.DISABLED);

        var grade = TimeFlowScopeLimits.query(caster);
        if (!TwohWorldRules.allowsScope(caster, spec.scope(), spec.scope() != Scope.REALM, settings)) {
            return Quote.refused(Code.NO_PERMISSION);
        }
        Code scopeStatus = switch (spec.scope()) {
            case AREA -> spec.radiusChunks() <= grade.maxAreaRadiusChunks() ? Code.OK : Code.LIMIT_REACHED;
            case DIMENSION -> grade.dimensionAllowed() ? Code.OK : Code.CORPSE_ALL_NINE_REQUIRED;
            case UNIVERSE -> grade.universeAllowed() ? Code.OK : Code.CORPSE_ALL_NINE_REQUIRED;
            case REALM -> holdsRealm(caster, selection) ? Code.OK : Code.TARGET_LOST;
            case SERVER -> Code.WRONG_TARGET;
        };
        if (scopeStatus != Code.OK) return Quote.refused(scopeStatus);
        if (selection.realm() != null && !holdsRealm(caster, selection)) return Quote.refused(Code.TARGET_LOST);
        if (!spaceFor(caster, selection, settings)) return Quote.refused(Code.LIMIT_REACHED);

        var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        double base = definition.baseCost() * units(spec.multiplier());
        long souls = Long.MAX_VALUE;
        if (selection.realm() != null) {
            souls = cost.worldRealm(base, spec.permanent() ? 1 : settings.realmCostFactor(), settings.costMultiplier()).souls();
        }
        if (spec.scope() != Scope.REALM) {
            souls = Math.min(souls, cost.worldInscribed(base, scopeFactor(caster, spec, cost),
                    settings.costMultiplier()).souls());
        }
        return new Quote(Code.OK, souls);
    }

    /** The share of its time that everything there loses, or half of what it gains. To keep the ordinary rate costs a little too. */
    private static double units(double rate) {
        return Math.max(SMALLEST_UNITS, rate < 1 ? 1 - rate : (rate - 1) / 2);
    }

    @Nullable
    private static OverwriteOperationDefinition definition() {
        var definition = OverwriteDefinitions.current().operation(ID);
        return definition != null && definition.handler() == OverwriteOperationDefinition.Handler.TIME_FLOW
                ? definition : null;
    }

    private static boolean canWrite(ServerPlayer caster, Policy policy) {
        return policy.world().masterEnabled() && policy.enforces() && policy.allows(caster.serverLevel());
    }

    private static boolean holdsRealm(ServerPlayer caster, Selection selection) {
        UUID id = selection.realm();
        return id != null && TwohRealm.ownSessionId(caster).filter(id::equals).isPresent()
                && TwohRealm.isSessionLive(caster.getServer(), id);
    }

    /** No scope costs more than a wider one around it. */
    private static double scopeFactor(ServerPlayer caster, TimeFlowSpec spec, OverwriteCost cost) {
        double universe = cost.universeScopeFactor(caster.getServer().levelKeys().size());
        double dimension = Math.min(cost.dimensionScopeFactor(), universe);
        return switch (spec.scope()) {
            case AREA -> Math.min(areaFactor(cost, spec.radiusChunks()), dimension);
            case DIMENSION -> dimension;
            case UNIVERSE -> universe;
            default -> throw new IllegalArgumentException("Not an inscribed time-flow scope");
        };
    }

    private static double areaFactor(OverwriteCost cost, int chunks) {
        int low = chunks <= 2 ? 1 : chunks <= 4 ? 2 : 4;
        double lower = cost.areaScopeFactor(low * 16);
        double upper = cost.areaScopeFactor(low * 32);
        // Preserve the existing prices at 1, 2, 4 and 8 chunks and extend the last interval.
        return lower + (upper - lower) * (chunks - low) / low;
    }

    private static boolean spaceFor(ServerPlayer caster, Selection selection, TwohWorldRules.Settings settings) {
        // The Saint's Corpse lets as many time flows stand at once as world rules.
        int perUser = Math.min(settings.maxPerUser(), TwohWorldRules.limits(caster).maxActive());
        Runtime runtime = SERVERS.get(caster.getServer());
        if (runtime == null) {
            return perUser > 0 && capacity(selection, settings) > 0;
        }
        int owned = 0;
        int inScope = 0;
        for (Applied row : runtime.rows.values()) {
            if (slotMatches(row, caster.getUUID(), selection)) return true;
            if (row.caster().equals(caster.getUUID())) owned++;
            if (selection.spec().scope() == Scope.UNIVERSE ? row.selection().spec().scope() == Scope.UNIVERSE
                    : row.selection().spec().scope() != Scope.UNIVERSE
                            && row.selection().dimension().equals(selection.dimension())) inScope++;
        }
        return owned < perUser && inScope < capacity(selection, settings);
    }

    private static int capacity(Selection selection, TwohWorldRules.Settings settings) {
        return selection.spec().scope() == Scope.UNIVERSE ? settings.maxUniverse() : settings.maxPerDimension();
    }

    private static boolean slotMatches(Applied row, UUID caster, Selection selection) {
        Selection old = row.selection();
        Scope scope = selection.spec().scope();
        return row.caster().equals(caster) && old.spec().scope() == scope && switch (scope) {
            case AREA -> old.dimension().equals(selection.dimension()) && old.center().equals(selection.center());
            case DIMENSION -> old.dimension().equals(selection.dimension());
            case UNIVERSE -> true;
            case REALM -> selection.realm().equals(old.realm());
            case SERVER -> false;
        };
    }

    /** Called inside the overwrite transaction, after its pre-event and debit. */
    public static boolean install(ServerPlayer caster, Selection selection, Quote reserved) {
        MinecraftServer server = caster.getServer();
        if (!server.isSameThread() || reserved.code() != Code.OK) return false;
        Policy policy = Policy.current();
        Quote writing = quote(caster, selection, policy);
        if (!reserved.equals(writing)) return false;

        try {
            Runtime runtime = SERVERS.computeIfAbsent(server, Runtime::new);
            var previous = runtime.rows.values().stream()
                    .filter(row -> slotMatches(row, caster.getUUID(), selection)).findFirst().orElse(null);
            UUID id = previous == null ? UUID.randomUUID() : previous.id();
            Selection written = selection.aimedAt() == null ? selection
                    : new Selection(selection.spec(), selection.dimension(), selection.center(), selection.realm());
            var next = new Applied(id, caster.getUUID(), written, caster.level().getGameTime());
            TimeFlowFields.Field field = field(server, next, policy, selection.spec().thoughtEnabled());
            if (field == null) return false;

            // Keep the core handle and registration order on replacement.
            runtime.mount(next, field, policy, selection.spec().thoughtEnabled());
            runtime.rows.put(id, next);
            if (selection.realm() == null) runtime.saved.put(next);
            return true;
        } catch (RuntimeException failure) {
            LogUtils.getLogger().error("Could not install TWOH time flow for {}", caster.getUUID(), failure);
            return false;
        }
    }

    public static List<ActiveRow> rows(ServerPlayer owner) {
        Runtime runtime = SERVERS.get(owner.getServer());
        if (runtime == null) return List.of();
        return runtime.rows.values().stream().filter(row -> row.caster().equals(owner.getUUID()))
                .map(row -> {
                    Selection selected = row.selection();
                    return new ActiveRow(row.id(), selected.spec(), selected.dimension().location(), selected.center().x,
                            selected.center().z, selected.realm(), runtime.mounted.containsKey(row.id()));
                }).toList();
    }

    public static boolean stop(ServerPlayer owner, UUID id) {
        Runtime runtime = SERVERS.get(owner.getServer());
        Applied row = runtime == null ? null : runtime.rows.get(id);
        if (row == null || !row.caster().equals(owner.getUUID())) return false;
        runtime.remove(row);
        return true;
    }

    /** Its rows name no moment: they are of every flow that covers a place, and {@link #endAreasSince} asks for less. */
    public static List<Row> operatorRows(Query query) {
        Runtime runtime = SERVERS.get(query.server());
        return runtime == null ? List.of() : runtime.rows.values().stream()
                .filter(row -> query.asks(row.caster(), (level, area) -> covers(row.selection(), level, area)))
                .map(row -> new Row(row.id(), ID, place(row.selection()), row.caster(), 0, Set.of())).toList();
    }

    /** An operator's undo, whoever cast it. */
    public static Outcome revoke(MinecraftServer server, UUID id) {
        Runtime runtime = SERVERS.get(server);
        Applied row = runtime == null ? null : runtime.rows.get(id);
        if (row == null) return Outcome.MISSING;
        runtime.remove(row);
        return Outcome.DONE;
    }

    /**
     * Ends the flows of an area whose middle lies in the region and which were written after a moment. A flow of a dimension
     * or a world reaches beyond any region: it stays. Server thread.
     *
     * @param momentGameTime in ticks; a flow written in that very tick stays
     * @param writers        whose flows may end
     * @return those that have ended
     */
    public static List<Applied> endAreasSince(ServerLevel level, AABB region, long momentGameTime, Predicate<UUID> writers) {
        var ended = areasSince(level, region, momentGameTime, writers);
        ended.forEach(flow -> SERVERS.get(level.getServer()).remove(flow));
        return ended;
    }

    /** Those that {@link #endAreasSince} would end. It only asks. */
    public static List<Applied> areasSince(ServerLevel level, AABB region, long momentGameTime, Predicate<UUID> writers) {
        Runtime runtime = SERVERS.get(level.getServer());
        if (runtime == null) return List.of();
        return runtime.rows.values().stream().filter(row -> {
            Selection at = row.selection();
            return at.spec().scope() == Scope.AREA && at.dimension().equals(level.dimension())
                    && row.createdGameTime() > momentGameTime
                    && region.contains(at.center().getMiddleBlockX(), region.getCenter().y, at.center().getMiddleBlockZ())
                    && writers.test(row.caster());
        }).toList();
    }

    private static boolean covers(Selection selected, ServerLevel level, AABB area) {
        var arena = selected.realm() == null || level.dimension() != selected.dimension() ? null
                : TwohRealm.ruleGeometry(level, selected.realm()).orElse(null);
        var scope = scope(selected.spec().scope(), selected.dimension(), selected.center(), selected.spec().radiusChunks(), arena,
                any -> true);
        var chunk = new ChunkPos(BlockPos.containing(area.getCenter()));
        return scope != null && scope.covers(level, chunk.x, chunk.z);
    }

    private static Object place(Selection selected) {
        String dimension = selected.dimension().location().toString();
        return switch (selected.spec().scope()) {
            case AREA -> dimension + " " + selected.center().getMiddleBlockX() + ", " + selected.center().getMiddleBlockZ();
            case UNIVERSE -> Component.translatable("commands.rotp_twoh.rules.all_dimensions");
            default -> dimension;
        };
    }

    public static Set<UUID> endRealm(MinecraftServer server, UUID session) {
        Runtime runtime = SERVERS.get(server);
        if (runtime == null) return Set.of();
        var ended = new LinkedHashSet<UUID>();
        for (Applied row : List.copyOf(runtime.rows.values())) {
            if (session.equals(row.selection().realm())) {
                runtime.remove(row);
                ended.add(row.caster());
            }
        }
        return ended;
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        var server = event.getServer();
        Runtime runtime = new Runtime(server);
        if (!runtime.rows.isEmpty()) {
            SERVERS.put(server, runtime);
            runtime.reconcile();
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        SERVERS.remove(event.getServer());
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        Runtime runtime = SERVERS.get(event.getServer());
        if (runtime != null && !runtime.rows.isEmpty()) runtime.reconcile();
    }

    @Nullable
    private static TimeFlowFields.Field field(MinecraftServer server, Applied applied, Policy policy, boolean thoughtOn) {
        Selection selected = applied.selection();
        TimeFlowSpec spec = selected.spec();
        if (spec.still() && !STILL_SUPPORTED) return null;
        ServerLevel origin = server.getLevel(selected.dimension());
        if (origin == null || !policy.enforces() || !policy.allows(origin) || spec.multiplier() > policy.maximum()
                || !policy.definition().acceptsParameters(spec.multiplier(), "", "") || !applied.registeredTypes()) return null;
        var arena = selected.realm() == null ? null : TwohRealm.ruleGeometry(origin, selected.realm()).orElse(null);
        TimeFlowFields.Scope scope = scope(spec.scope(), selected.dimension(), selected.center(), spec.radiusChunks(), arena,
                policy::allows);
        if (scope == null) return null;

        UUID caster = applied.caster();
        Predicate<Entity> selectable = entity -> (selected.realm() == null || TwohRealm.isInSession(entity, selected.realm()))
                && spec.affects(entity, caster);
        Predicate<Entity> base = entity -> selectable.test(entity)
                && (!spec.still() || !TimeImmunities.exemptFromSlow(entity))
                && policy.allowsEntity(server, entity, caster, spec.multiplier() < 1);
        TimeFlowFields.Thought thought = thoughtOn ? new TimeFlowFields.Thought(caster, 1,
                List.of(new TimeFlowFields.ThoughtStage(0, 1 / spec.multiplier())),
                entity -> selectable.test(entity) && policy.allowsEntity(server, entity, caster, true)
                        && !TimeImmunities.exemptFromSlow(entity)) : null;
        return new TimeFlowFields.Field(ID, scope, spec.multiplier(), base, thought);
    }

    /**
     * The chunks the core counts as inside. An area, a dimension and the realm go as the core's own regions, so a client
     * is sent their real square or circle to draw. Their membership is the same as behind the policy's dimension gate:
     * each covers only the field's own dimension, which field() admits before it builds one, and a realm field is
     * removed when its session closes (TwohWorldRuleConnections), before the session stops being live. The universe
     * spans every dimension and keeps the gate.
     */
    @Nullable
    static TimeFlowFields.Scope scope(Scope kind, ResourceKey<Level> dimension, ChunkPos center, int radiusChunks,
            @Nullable TwohRealm.ArenaGeometry arena, Predicate<ServerLevel> allowed) {
        return switch (kind) {
            case AREA -> TimeFlowFields.Scope.area(dimension, center, radiusChunks);
            case DIMENSION -> TimeFlowFields.Scope.dimension(dimension);
            case UNIVERSE -> {
                TimeFlowFields.Scope every = TimeFlowFields.Scope.universe();
                yield (level, x, z) -> allowed.test(level) && every.covers(level, x, z);
            }
            case REALM -> arena == null ? null
                    : TimeFlowFields.Scope.realmCircle(dimension, arena.centre().x, arena.centre().z, arena.radius());
            case SERVER -> null;
        };
    }

    private record Policy(TwohWorldRules.Settings world, float maximum, Set<ResourceLocation> overwriteBlocked,
            Set<String> disabledOperations, Set<String> disabledPlayers, boolean hostilePlayers,
            @Nullable OverwriteOperationDefinition definition) {
        static Policy current() {
            return new Policy(TwohWorldRules.settings(), TwohConfig.value(TwohConfig.TIME_FLOW_MAX_ACCELERATION).floatValue(),
                    TwohConfig.overwriteBlockedDimensions(),
                    Set.copyOf(TwohConfig.value(TwohConfig.DISABLED_OPERATIONS)), TwohConfig.disabledOperationsOnPlayers(),
                    TwohConfig.overwriteHostileOnPlayers(), TwohTimeFlow.definition());
        }

        boolean enforces() {
            return world.enabled() && (world.masterEnabled() || world.disabledKeepsEnforcing())
                    && definition != null && definition.enabled() && !disabled(disabledOperations);
        }

        boolean allows(ServerLevel level) {
            var dimension = level.dimension().location();
            return !world.blockedDimensions().contains(dimension) && !overwriteBlocked.contains(dimension);
        }

        boolean allowsEntity(MinecraftServer server, Entity entity, UUID casterId, boolean slowing) {
            if (slowing && HostileWrites.hasWholeCorpse(server.getPlayerList().getPlayer(casterId), entity)) return false;
            if (!(entity instanceof Player player)) return true;
            if (disabled(disabledPlayers)) return false;
            if (!slowing || casterId.equals(player.getUUID())) return true;
            var caster = server.getPlayerList().getPlayer(casterId);
            return hostilePlayers && caster != null && HostileWrites.reaches(caster, player);
        }

        private boolean disabled(Set<String> entries) {
            return entries.contains(ID.toString()) || definition != null && entries.contains("#" + definition.group());
        }
    }

    private record Mounted(UUID handle, Policy policy, boolean thought) {}

    private static final class Runtime {
        private final MinecraftServer server;
        private final TimeFlowSavedData saved;
        private final Map<UUID, Applied> rows;
        private final Map<UUID, Mounted> mounted = new HashMap<>();

        Runtime(MinecraftServer server) {
            this.server = server;
            saved = TimeFlowSavedData.get(server);
            rows = new LinkedHashMap<>(saved.rows());
        }

        void mount(Applied row, TimeFlowFields.Field field, Policy policy, boolean thought) {
            Mounted old = mounted.get(row.id());
            UUID handle = old != null && TimeFlowFields.update(server, old.handle(), field)
                    ? old.handle() : TimeFlowFields.add(server, field);
            mounted.put(row.id(), new Mounted(handle, policy, thought));
        }

        void remove(Applied row) {
            unmount(row.id());
            rows.remove(row.id());
            if (row.selection().realm() == null) saved.remove(row.id());
        }

        private void unmount(UUID id) {
            Mounted old = mounted.remove(id);
            if (old != null) TimeFlowFields.remove(server, old.handle());
        }

        void reconcile() {
            Policy policy = Policy.current();
            var expired = new ArrayList<Applied>();
            for (Applied row : rows.values()) {
                UUID realm = row.selection().realm();
                if (realm != null && !TwohRealm.isSessionLive(server, realm)) {
                    expired.add(row);
                    continue;
                }
                var caster = server.getPlayerList().getPlayer(row.caster());
                boolean thought = row.selection().spec().thoughtEnabled() && caster != null
                        && caster.isAlive() && !caster.isSpectator() && TheWorldOverHeavenAddon.isTwoh(caster);
                Mounted old = mounted.get(row.id());
                if (old != null && old.thought() == thought && old.policy().equals(policy)) continue;
                TimeFlowFields.Field field = field(server, row, policy, thought);
                if (field == null) unmount(row.id());
                else mount(row, field, policy, thought);
            }
            expired.forEach(this::remove);
        }
    }
}
