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
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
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
    private static final Map<MinecraftServer, Runtime> SERVERS = new HashMap<>();

    private TwohTimeFlow() {}

    /** When corpse unlocks are bypassed, absorbedParts reports the effective full count. */
    public record Limits(boolean available, int areaRadiusChunks, boolean dimension, boolean universe, boolean realm,
            float minimum, float maximum, int absorbedParts) {}

    public record Selection(TimeFlowSpec spec, ResourceKey<Level> dimension, ChunkPos center, @Nullable UUID realm) {}

    public record Quote(Code code, long souls, int ritualTicks) {
        private static Quote refused(Code code) {
            return new Quote(code, 0, 0);
        }
    }

    public record Applied(UUID id, UUID caster, Selection selection, boolean registeredTypes) {
        public Applied(UUID id, UUID caster, Selection selection) {
            this(id, caster, selection, selection.spec().validChoices());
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
                available && TwohRealm.ownSessionId(caster).isPresent(), TimeFlowSpec.MIN_MULTIPLIER, policy.maximum(),
                grade.absorbedParts());
    }

    public static Selection select(ServerPlayer caster, TimeFlowSpec spec) {
        UUID realm = spec.scope() == Scope.REALM ? TwohRealm.ownSessionId(caster).orElse(null) : null;
        return new Selection(spec, caster.serverLevel().dimension(), caster.chunkPosition(), realm);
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
        if (spec.multiplier() > policy.maximum()) return Quote.refused(Code.LIMIT_REACHED);
        var definition = definition();
        if (!spec.validShape() || definition == null || !definition.acceptsParameters(spec.multiplier(), "", "")
                || !spec.validNewChoices(caster.serverLevel())) return Quote.refused(Code.WRONG_TARGET);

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
        if (!spaceFor(caster, selection, settings)) return Quote.refused(Code.LIMIT_REACHED);

        var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        boolean realm = spec.scope() == Scope.REALM;
        long souls = realm
                ? cost.worldRealm(definition.baseCost(), settings.realmCostFactor(), settings.costMultiplier()).souls()
                : cost.worldInscribed(definition.baseCost(), scopeFactor(caster, spec, cost),
                        settings.costMultiplier()).souls();
        return new Quote(Code.OK, souls, cost.worldRequiredTicks(souls, realm));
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

    private static double scopeFactor(ServerPlayer caster, TimeFlowSpec spec, OverwriteCost cost) {
        return switch (spec.scope()) {
            case AREA -> areaFactor(cost, spec.radiusChunks());
            case DIMENSION -> cost.dimensionScopeFactor();
            case UNIVERSE -> cost.universeScopeFactor(caster.getServer().levelKeys().size());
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
        Runtime runtime = SERVERS.get(caster.getServer());
        if (runtime == null) {
            return settings.maxPerUser() > 0 && capacity(selection, settings) > 0;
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
        return owned < settings.maxPerUser() && inScope < capacity(selection, settings);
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
            var next = new Applied(id, caster.getUUID(), selection);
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
        ServerLevel origin = server.getLevel(selected.dimension());
        if (origin == null || !policy.enforces() || !policy.allows(origin) || spec.multiplier() > policy.maximum()
                || !policy.definition().acceptsParameters(spec.multiplier(), "", "") || !applied.registeredTypes()) return null;
        var arena = selected.realm() == null ? null : TwohRealm.ruleGeometry(origin, selected.realm()).orElse(null);
        TimeFlowFields.Scope boundary = switch (spec.scope()) {
            case AREA -> TimeFlowFields.Scope.area(selected.dimension(), selected.center(), spec.radiusChunks());
            case DIMENSION -> TimeFlowFields.Scope.dimension(selected.dimension());
            case UNIVERSE -> TimeFlowFields.Scope.universe();
            case REALM -> arena == null ? null : (level, x, z) -> level == origin
                    && TwohRealm.isSessionLive(server, selected.realm()) && intersects(arena, x, z);
            case SERVER -> null;
        };
        if (boundary == null) return null;

        UUID caster = applied.caster();
        Predicate<Entity> selectable = entity -> (selected.realm() == null || TwohRealm.isInSession(entity, selected.realm()))
                && spec.affects(entity, caster);
        Predicate<Entity> base = entity -> selectable.test(entity)
                && policy.allowsEntity(server, entity, caster, spec.multiplier() < 1);
        TimeFlowFields.Thought thought = thoughtOn ? new TimeFlowFields.Thought(caster, 1,
                List.of(new TimeFlowFields.ThoughtStage(0, 1 / spec.multiplier())),
                entity -> selectable.test(entity) && policy.allowsEntity(server, entity, caster, true)
                        && !TimeImmunities.exemptFromSlow(entity)) : null;
        return new TimeFlowFields.Field(ID, (level, x, z) -> policy.allows(level) && boundary.covers(level, x, z),
                spec.multiplier(), base, thought);
    }

    static boolean intersects(TwohRealm.ArenaGeometry arena, int x, int z) {
        double minX = x * 16.0;
        double minZ = z * 16.0;
        double dx = Math.clamp(arena.centre().x, minX, minX + 16) - arena.centre().x;
        double dz = Math.clamp(arena.centre().z, minZ, minZ + 16) - arena.centre().z;
        return dx * dx + dz * dz <= arena.radius() * arena.radius();
    }

    private record Policy(TwohWorldRules.Settings world, float maximum, Set<String> overwriteBlocked,
            Set<String> disabledOperations, Set<String> disabledPlayers, boolean hostilePlayers,
            @Nullable OverwriteOperationDefinition definition) {
        static Policy current() {
            return new Policy(TwohWorldRules.settings(), TwohConfig.value(TwohConfig.TIME_FLOW_MAX_ACCELERATION).floatValue(),
                    Set.copyOf(TwohConfig.value(TwohConfig.OVERWRITE_BLOCKED_DIMENSIONS)),
                    Set.copyOf(TwohConfig.value(TwohConfig.DISABLED_OPERATIONS)), TwohConfig.disabledOperationsOnPlayers(),
                    TwohConfig.overwriteHostileOnPlayers(), TwohTimeFlow.definition());
        }

        boolean enforces() {
            return world.enabled() && (world.masterEnabled() || world.disabledKeepsEnforcing())
                    && definition != null && definition.enabled() && !disabled(disabledOperations);
        }

        boolean allows(ServerLevel level) {
            var dimension = level.dimension().location();
            return !world.blockedDimensions().contains(dimension) && !overwriteBlocked.contains(dimension.toString());
        }

        boolean allowsEntity(MinecraftServer server, Entity entity, UUID casterId, boolean slowing) {
            if (!(entity instanceof Player player)) return true;
            if (disabled(disabledPlayers)) return false;
            if (!slowing || casterId.equals(player.getUUID())) return true;
            if (!hostilePlayers || !server.isPvpAllowed()) return false;
            var caster = server.getPlayerList().getPlayer(casterId);
            return caster != null && caster.canHarmPlayer(player) && !TwohWorldRules.deniesHostileOverwrite(caster, player);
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
