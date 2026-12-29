package rotp.addons.twoh.worldrules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.mojang.logging.LogUtils;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.DynamicBooleanGamerule;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.DynamicIntegerGamerule;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapters;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.world.FinishedChunks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.entity.StandEntity;

@EventBusSubscriber(modid = "rotp_twoh")
public final class TwohWorldRules {
    public static final String LOCAL_DATA_NAME = "rotp_twoh_world_rules";
    public static final String UNIVERSE_DATA_NAME = "rotp_twoh_universe_rules";

    public enum Policy { ALL, ADMINS, OFF }

    public record Settings(boolean masterEnabled, boolean enabled, boolean disabledKeepsEnforcing,
            Policy dimensionRules, Policy universeRules, Policy inscribedRules,
            int maxRadius, int maxPerUser, int maxPerDimension, int maxUniverse,
            Set<ResourceLocation> blockedDimensions, Policy gameruleRules, double realmCostFactor,
            double costMultiplier) {

        public static final Settings DEFAULT = new Settings(true, true, true, Policy.ALL, Policy.ALL, Policy.ALL,
                64, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Set.of(), Policy.ALL, 0.1, 1);

        public Settings(boolean masterEnabled, boolean enabled, boolean disabledKeepsEnforcing,
                Policy dimensionRules, Policy universeRules, Policy inscribedRules,
                int maxRadius, int maxPerUser, int maxPerDimension, int maxUniverse,
                Set<ResourceLocation> blockedDimensions, boolean allowGamerules, double realmCostFactor,
                double costMultiplier) {
            this(masterEnabled, enabled, disabledKeepsEnforcing, dimensionRules, universeRules, inscribedRules,
                    maxRadius, maxPerUser, maxPerDimension, maxUniverse, blockedDimensions,
                    allowGamerules ? Policy.ADMINS : Policy.OFF, realmCostFactor, costMultiplier);
        }

        public boolean allowGamerules() { return gameruleRules != Policy.OFF; }

        public Settings {
            blockedDimensions = Set.copyOf(blockedDimensions);
            if (maxRadius < 0 || maxPerUser < 0 || maxPerDimension < 0 || maxUniverse < 0
                    || !Double.isFinite(realmCostFactor) || realmCostFactor < 0
                    || !Double.isFinite(costMultiplier) || costMultiplier < 0) {
                throw new IllegalArgumentException("Invalid TWOH world-rule settings");
            }
        }
    }

    public record Limits(Predicate<WorldRuleDefinition> rules, Set<Form> forms, Set<Scope> scopes,
            int maxRadius, int maxActive, double minGravity, double maxGravity,
            Predicate<WorldRuleDefinition> realmRules) {
        public static final Limits UNRESTRICTED = new Limits(rule -> true, EnumSet.allOf(Form.class),
                EnumSet.allOf(Scope.class), Integer.MAX_VALUE, Integer.MAX_VALUE);

        public Limits(Predicate<WorldRuleDefinition> rules, Set<Form> forms, Set<Scope> scopes,
                int maxRadius, int maxActive) {
            this(rules, forms, scopes, maxRadius, maxActive, 0, 4);
        }

        public Limits(Predicate<WorldRuleDefinition> rules, Set<Form> forms, Set<Scope> scopes,
                int maxRadius, int maxActive, double minGravity, double maxGravity) {
            this(rules, forms, scopes, maxRadius, maxActive, minGravity, maxGravity, rules);
        }

        public Limits {
            forms = Set.copyOf(forms);
            scopes = Set.copyOf(scopes);
            if (maxRadius < 0 || maxActive < 0 || !Double.isFinite(minGravity) || !Double.isFinite(maxGravity)
                    || minGravity < 0 || maxGravity < minGravity) throw new IllegalArgumentException("Invalid world-rule limits");
        }
    }

    public interface RealmAccess {
        @Nullable UUID session(ServerPlayer user);

        default boolean contains(ServerLevel level, BlockPos pos, UUID session) {
            return true;
        }

        default @Nullable WorldRuleEnvironment.Column column(ServerLevel level, UUID session) {
            return null;
        }
    }

    public static RealmAccess realmServiceAccess() {
        return new RealmAccess() {
            @Override
            public @Nullable UUID session(ServerPlayer user) {
                return TwohRealm.ownSessionId(user).orElse(null);
            }

            @Override
            public boolean contains(ServerLevel level, BlockPos pos, UUID session) {
                return TwohRealm.containsRulePosition(level, pos, session);
            }

            @Override
            public @Nullable WorldRuleEnvironment.Column column(ServerLevel level, UUID session) {
                return TwohRealm.ruleGeometry(level, session)
                        .map(geometry -> new WorldRuleEnvironment.Column(
                                geometry.centre().x, geometry.centre().z, geometry.radius()))
                        .orElse(null);
            }
        };
    }

    public static TwohRealm.WorldRuleHooks realmLifecycleHooks() {
        return new TwohRealm.WorldRuleHooks() {
            @Override
            public void opened(ServerPlayer caster, UUID session) {
                addRealmDefaults(caster, session);
            }

            @Override
            public void closed(MinecraftServer server, UUID session) {
                endRealm(server, session);
            }
        };
    }

    static boolean realmContains(ServerLevel level, BlockPos pos, UUID session) {
        return realms.contains(level, pos, session);
    }

    static @Nullable WorldRuleEnvironment.Column realmColumn(ServerLevel level, UUID session) {
        return realms.column(level, session);
    }

    /** {@code permanent}: he pays the full price in his own Dark Dimension ({@link WorldRulePreview#hasRealmSwitch}). */
    public record Request(ResourceLocation rule, String option, Scope scope, Form form, int radius, int holdSeconds,
            boolean permanent) {
        public Request(ResourceLocation rule, String option, Scope scope, Form form, int radius, int holdSeconds) {
            this(rule, option, scope, form, radius, holdSeconds, false);
        }

        public Request(ResourceLocation rule, String option, Scope scope, Form form, int radius) {
            this(rule, option, scope, form, radius, 0);
        }
    }

    public record Quote(Code status, long openingSouls, double soulsPerSecond) {
        static Quote refused(Code code) { return new Quote(code, 0, 0); }
    }

    public enum Failure { NONE, REFUSED, NO_SOULS, CANCELED }

    public record CastResult(Code code, Failure failure, @Nullable WorldRuleZone zone, @Nullable Integer clampedValue) {
        public CastResult(Code code, Failure failure, @Nullable WorldRuleZone zone) {
            this(code, failure, zone, null);
        }

        public boolean success() { return failure == Failure.NONE; }
    }

    private record GameruleWrite(String value, @Nullable Integer clampedValue) {}

    private record Prepared(Quote quote, WorldRuleDefinition definition, ServerLevel level, BlockPos center,
            @Nullable UUID realm, long fixedTime, String option, @Nullable GameruleWrite gamerule) {}

    private record HeldRule(ServerLevel storedIn, WorldRuleSavedData data, WorldRuleZone zone,
            WorldRuleSavedData.Held held) {}

    private static final OverwriteCost COST = OverwriteCost.DEFAULT;
    private static Supplier<Settings> settings = () -> Settings.DEFAULT;
    private static Function<ServerPlayer, Limits> limits = player -> Limits.UNRESTRICTED;
    private static RealmAccess realms = player -> null;
    private static Consumer<ServerPlayer> sync = player -> {};
    private static Consumer<ServerPlayer> syncOpenPage = player -> {};

    private TwohWorldRules() {}

    public static Supplier<Settings> configureSettings(@Nullable Supplier<Settings> supplier) {
        var previous = settings;
        settings = supplier == null ? () -> Settings.DEFAULT : supplier;
        return previous;
    }

    public static Function<ServerPlayer, Limits> configureLimits(@Nullable Function<ServerPlayer, Limits> query) {
        var previous = limits;
        limits = query == null ? player -> Limits.UNRESTRICTED : query;
        return previous;
    }

    public static RealmAccess configureRealms(@Nullable RealmAccess access) {
        var previous = realms;
        realms = access == null ? player -> null : access;
        return previous;
    }

    public static void configureSync(@Nullable Consumer<ServerPlayer> syncPlayer) {
        sync = syncPlayer == null ? player -> {} : syncPlayer;
    }

    public static void configureSync(Consumer<ServerPlayer> syncPlayer, Consumer<ServerPlayer> syncOwnerPage) {
        configureSync(syncPlayer);
        syncOpenPage = syncOwnerPage;
    }

    public static Settings settings() {
        return settings.get();
    }

    public static Limits limits(ServerPlayer user) {
        return limits.apply(user);
    }

    public static Quote quote(ServerPlayer user, Request request) {
        return quote(user, request, user.blockPosition());
    }

    public static Quote quote(ServerPlayer user, Request request, BlockPos center) {
        Prepared candidate = prepare(user, request, settings.get(), center);
        if (candidate.quote().status() == Code.OK && !hasBuildingRights(user, candidate, request)) {
            return Quote.refused(Code.PROTECTED);
        }
        return candidate.quote();
    }

    public static Quote preview(ServerPlayer user, Request request) {
        return preview(user, request, user.blockPosition());
    }

    public static Quote preview(ServerPlayer user, Request request, BlockPos center) {
        return prepare(user, request, settings.get(), center).quote();
    }

    public static CastResult cast(ServerPlayer user, Request request) {
        return cast(user, request, user.blockPosition());
    }

    /** Writes at once. Whoever speaks the write first keeps {@code center} from when he began. */
    public static CastResult cast(ServerPlayer user, Request request, BlockPos center) {
        request = normalizeScope(request, WorldRuleCatalog.get(request.rule()));
        Prepared prepared = prepare(user, request, settings.get(), center);
        if (prepared.quote().status() != Code.OK) return refused(prepared.quote().status());
        if (NeoForge.EVENT_BUS.post(new WorldRuleEvent.Pre(user, request, prepared.quote())).isCanceled()) {
            return new CastResult(Code.OK, Failure.CANCELED, null);
        }
        // Listeners may change the caster, settings or existing zones before allowing this request.
        prepared = prepare(user, request, settings.get(), center);
        if (prepared.quote().status() != Code.OK) return refused(prepared.quote().status());
        if (!hasBuildingRights(user, prepared, request)) return refused(Code.PROTECTED);

        Handler handler = prepared.definition().handler();
        Runnable adapter = handler.adapter()
                ? WorldRuleAdapters.prepare(prepared.level(), handler, prepared.option()) : null;
        if (handler.adapter() && adapter == null) return refused(Code.PROTECTED);
        if (!TwohSoulEnergy.trySpend(user, prepared.quote().openingSouls())) {
            return new CastResult(Code.OK, Failure.NO_SOULS, null);
        }

        WorldRuleZone zone = null;
        if (adapter != null) {
            try {
                adapter.run();
            } catch (RuntimeException error) {
                TwohSoulEnergy.add(user, prepared.quote().openingSouls());
                LogUtils.getLogger().error("Failed to apply TWOH world rule {}", request.rule(), error);
                return refused(Code.PROTECTED);
            }
        } else if (WorldRulePreview.oneShot(handler, request.scope())) {
            applySky(prepared.level(), handler, prepared.option(), prepared.fixedTime(), false);
        } else {
            ServerLevel level = prepared.level();
            WorldRuleSavedData data = store(level, request.scope());
            long id = global(level.getServer()).nextId();
            long createdAt = level.getGameTime();
            long holdEndsAt = request.holdSeconds() == 0 ? 0 : createdAt + 20L * request.holdSeconds();
            zone = new WorldRuleZone(id, request.rule(), prepared.option(), request.scope(), request.form(),
                    level.dimension(), prepared.center(), request.radius(), user.getUUID(),
                    user.getGameProfile().getName(), prepared.realm(), createdAt,
                    prepared.quote().openingSouls(), prepared.fixedTime(), holdEndsAt);
            if (prepared.gamerule() != null) {
                try {
                    WorldRuleGamerules.apply(level.getServer(), id, prepared.definition().gamerule().key(),
                            prepared.gamerule().value());
                } catch (RuntimeException error) {
                    TwohSoulEnergy.add(user, prepared.quote().openingSouls());
                    LogUtils.getLogger().error("Failed to apply TWOH world rule {}", request.rule(), error);
                    return refused(Code.PROTECTED);
                }
            }
            if (request.scope() == Scope.REALM && request.form() == Form.INSCRIBED
                    && (handler.environment() || handler == Handler.TIME_SET || handler == Handler.TIME_HOLD)) {
                global(level.getServer()).add(zone.inRealm(level.dimension(), prepared.center(), null), 0, 0, user);
                data.project(zone);
            } else {
                data.add(zone, prepared.quote().soulsPerSecond(), createdAt + 20, user);
            }
            TwohWorldRuleHooks.onRuleActivated(level, zone);
            changed(level, request.scope());
        }
        LogUtils.getLogger().info("TWOH world rule {} applied by {} in {} (zone {}, souls {})", request.rule(),
                user.getUUID(), prepared.level().dimension().location(), zone == null ? "-" : zone.id(),
                prepared.quote().openingSouls());
        CastResult result = new CastResult(Code.OK, Failure.NONE, zone,
                prepared.gamerule() == null ? null : prepared.gamerule().clampedValue());
        NeoForge.EVENT_BUS.post(new WorldRuleEvent.Applied(user, request, result));
        return result;
    }

    private static CastResult refused(Code code) {
        return new CastResult(code, Failure.REFUSED, null);
    }

    private static Prepared prepare(ServerPlayer user, Request request, Settings server, BlockPos center) {
        ServerLevel level = user.serverLevel();
        WorldRuleDefinition rule = WorldRuleCatalog.get(request.rule());
        request = normalizeScope(request, rule);
        GameruleWrite write = rule != null && rule.gamerule() != null ? gameruleWrite(rule, request.option()) : null;
        Code status = availability(user, request, level, rule, server, write);
        if (status != Code.OK || rule == null) {
            return new Prepared(Quote.refused(status), rule, level, center, null, 0, request.option(), null);
        }
        UUID realm = request.scope() == Scope.REALM || request.scope() == Scope.AREA ? realms.session(user) : null;
        if (realm != null && !realms.contains(level, center, realm)) realm = null;
        if (request.scope() == Scope.REALM && realm == null) {
            return new Prepared(Quote.refused(Code.WRONG_TARGET), rule, level, center, null, 0,
                    request.option(), null);
        }

        int dimensions = level.getServer().levelKeys().size();
        Quote price = price(rule, request, realm != null, dimensions, server);
        String option = rule.handler() == Handler.WEATHER_HOLD ? currentWeather(level) : request.option();
        if (rule.gamerule() instanceof DynamicIntegerGamerule) option = write.value();
        long fixedTime = switch (rule.handler()) {
            case ENV_TIME -> WorldRuleEnvironment.selectedTime(
                    option.equals("freeze") ? effectiveTime(level, user, center) : level.getDayTime(), option);
            case TIME_SET -> realm == null ? 0 : WorldRuleEnvironment.selectedTime(0, option);
            case TIME_HOLD -> realm == null ? level.getDayTime() : effectiveTime(level, user, center);
            default -> 0;
        };
        return new Prepared(price, rule, level, center, realm, fixedTime, option, write);
    }

    private static long effectiveTime(ServerLevel level, ServerPlayer user, BlockPos center) {
        Long localTime = WorldRuleEnvironment.localTime(level, center, user);
        return localTime != null ? localTime : level.dimensionType().fixedTime().orElseGet(level::getDayTime);
    }

    private static Request normalizeScope(Request request, @Nullable WorldRuleDefinition rule) {
        return rule != null && rule.handler() == Handler.GAMERULE && request.scope() == Scope.UNIVERSE
                ? new Request(request.rule(), request.option(), Scope.SERVER, request.form(), request.radius(),
                        request.holdSeconds(), request.permanent()) : request;
    }

    @Nullable
    private static GameruleWrite gameruleWrite(WorldRuleDefinition rule, String option) {
        var parameter = rule.gamerule();
        if (parameter instanceof DynamicBooleanGamerule) {
            return "true".equals(option) || "false".equals(option) ? new GameruleWrite(option, null) : null;
        }
        if (parameter instanceof WorldRuleDefinition.BooleanGamerule) {
            return option.isEmpty() ? new GameruleWrite(parameter.text(), null) : null;
        }
        boolean dynamic = parameter instanceof DynamicIntegerGamerule;
        if (!dynamic && !option.isEmpty()) return null;
        var registered = WorldRuleCatalog.registered(parameter.key());
        if (registered == null || !(registered.initial() instanceof net.minecraft.world.level.GameRules.IntegerValue)) {
            return null;
        }
        var bounds = dynamic ? new WorldRuleGameRuleIndex.Bounds(((DynamicIntegerGamerule) parameter).min(),
                ((DynamicIntegerGamerule) parameter).max()) : WorldRuleCatalog.gameruleSettings().interval(registered);
        if (bounds == null) return null;
        try {
            int requested = Integer.parseInt(dynamic ? option : parameter.text());
            int applied = bounds.clamp(requested);
            return new GameruleWrite(Integer.toString(applied), applied == requested ? null : applied);
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static Code availability(ServerPlayer user, Request request, ServerLevel level,
            @Nullable WorldRuleDefinition rule, Settings server, @Nullable GameruleWrite gamerule) {
        if (!server.masterEnabled() || !server.enabled() || rule == null || !rule.enabled()
                || server.blockedDimensions().contains(level.dimension().location())) return Code.DISABLED;
        if (!user.isAlive()) return Code.OFFLINE;
        boolean validOption = rule.gamerule() != null ? gamerule != null : rule.options().isEmpty()
                ? request.option().isEmpty() : rule.options().contains(request.option());
        if (!rule.scopes().contains(request.scope()) || !rule.forms().contains(request.form()) || !validOption
                || request.holdSeconds() < 0 || request.holdSeconds() != 0 && request.form() != Form.HELD
                || (request.scope() == Scope.AREA ? !validRadius(request.radius()) : request.radius() != 0)) {
            return Code.WRONG_TARGET;
        }
        boolean heaven = level.dimension().equals(TwohRealm.DIMENSION);
        if ((rule.handler() == Handler.WEATHER_SET || rule.handler() == Handler.WEATHER_HOLD)
                && (heaven || !level.dimensionType().hasSkyLight())
                || (rule.handler() == Handler.TIME_SET || rule.handler() == Handler.TIME_HOLD)
                    && request.scope() == Scope.DIMENSION && (heaven || level.dimensionType().hasFixedTime())) {
            return Code.WRONG_TARGET;
        }
        Limits progress = limits(user);
        Code progression = checkProgress(user, rule, request, progress);
        if (progression != Code.OK) return progression;
        if (request.scope() == Scope.AREA && request.radius() > server.maxRadius()) {
            return Code.LIMIT_REACHED;
        }
        boolean persistent = request.form() == Form.INSCRIBED
                && !WorldRulePreview.oneShot(rule.handler(), request.scope());
        if (!allowsScope(user, request.scope(), persistent, server)) {
            return Code.NO_PERMISSION;
        }
        if (rule.handler() == Handler.GAMERULE) {
            String key = rule.gamerule().key();
            boolean admin = isAdmin(user);
            var gameruleSettings = WorldRuleCatalog.gameruleSettings();
            if (gameruleSettings.excluded(key)) return Code.DISABLED;
            if (!allowed(server.gameruleRules(), admin) || gameruleSettings.adminOnly(key) && !admin) {
                return Code.NO_PERMISSION;
            }
            if (!WorldRuleGamerules.canApply(level.getServer(), key, gamerule.value())) {
                return Code.PROTECTED;
            }
        }
        if (rule.handler().adapter() && !WorldRuleAdapters.available(level, rule.handler())) return Code.WRONG_TARGET;

        if (WorldRulePreview.oneShotChange(rule.handler(), request.scope(), request.form()) || rule.handler().adapter()) {
            return Code.OK;
        }
        if (ownedCount(level.getServer(), user.getUUID()) >= Math.min(server.maxPerUser(), progress.maxActive())) {
            return Code.LIMIT_REACHED;
        }
        if (globalScope(request.scope())) {
            return global(level.getServer()).entries().size() >= server.maxUniverse() ? Code.LIMIT_REACHED : Code.OK;
        }
        long inDimension = WorldRuleSavedData.local(level).entries().stream()
                .filter(zone -> !automaticRealmRule(zone)).count();
        return inDimension >= server.maxPerDimension() ? Code.LIMIT_REACHED : Code.OK;
    }

    private static Code checkProgress(ServerPlayer author, WorldRuleDefinition definition, Request request, Limits grade) {
        var allowedRules = request.scope() == Scope.REALM ? grade.realmRules() : grade.rules();
        if (!allowedRules.test(definition)) return Code.NO_PERMISSION;
        if (WorldRulePreview.oneShotChange(definition.handler(), request.scope(), request.form())) return Code.OK;
        Scope gradeScope = request.scope() == Scope.SERVER ? Scope.UNIVERSE : request.scope();
        if (!grade.forms().contains(request.form()) || !grade.scopes().contains(gradeScope)) return Code.NO_PERMISSION;
        if (request.scope() == Scope.AREA && request.radius() > grade.maxRadius()) return Code.LIMIT_REACHED;
        if (definition.handler() == Handler.ENV_GRAVITY || definition.handler() == Handler.GRAVITY) {
            double gravity = definition.handler() == Handler.GRAVITY
                    ? 0.5 : WorldRuleEnvironment.optionGravity(request.option());
            if (gravity < grade.minGravity() || gravity > grade.maxGravity()) return Code.LIMIT_REACHED;
        }
        return Code.OK;
    }

    public static boolean validRadius(int radius) {
        return radius == 16 || radius == 32 || radius == 64;
    }

    public static Quote price(WorldRuleDefinition rule, Request request, int dimensions, Settings server) {
        return price(rule, request, false, dimensions, server);
    }

    private static Quote price(WorldRuleDefinition rule, Request request, boolean inOwnHeaven, int dimensions, Settings server) {
        double share = WorldRulePreview.realmFactor(rule.handler(), request.scope(), request.form(), inOwnHeaven,
                request.permanent(), server.realmCostFactor());
        var price = WorldRulePreview.quote(rule, request.option(), request.scope(), request.form(), request.radius(),
                inOwnHeaven, dimensions, share, server.costMultiplier());
        return new Quote(Code.OK, price.openingSouls(), price.soulsPerSecond());
    }

    public static boolean allowsScope(ServerPlayer user, Scope scope, boolean inscribed, Settings server) {
        boolean admin = isAdmin(user);
        return (scope != Scope.DIMENSION || allowed(server.dimensionRules(), admin))
                && (!globalScope(scope) || allowed(server.universeRules(), admin))
                && (!inscribed || allowed(server.inscribedRules(), admin));
    }

    private static boolean isAdmin(ServerPlayer user) {
        return user.hasPermissions(2) || user.getServer().isSingleplayerOwner(user.getGameProfile());
    }

    private static boolean allowed(Policy policy, boolean admin) {
        return policy == Policy.ALL || policy == Policy.ADMINS && admin;
    }

    private static boolean hasBuildingRights(ServerPlayer user, Prepared prepared, Request request) {
        Denial denial = prepared.definition().denial();
        if (denial != Denial.BLOCK_BREAK && denial != Denial.BLOCK_PLACE) return true;
        boolean probeLand = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
        ServerLevel level = prepared.level();
        BlockPos center = prepared.center();
        if (!mayBuild(user, level, center, denial, probeLand)) return false;
        if (request.scope() != Scope.AREA) return true;

        for (int index = 0; index < 8; index++) {
            double angle = index * Math.PI / 4;
            BlockPos edge = center.offset((int) Math.round(request.radius() * Math.cos(angle)), 0,
                    (int) Math.round(request.radius() * Math.sin(angle)));
            if (!mayBuild(user, level, edge, denial, probeLand)) return false;
        }
        return true;
    }

    private static boolean mayBuild(ServerPlayer user, ServerLevel level, BlockPos pos, Denial denial, boolean probeLand) {
        if (!FinishedChunks.isReady(level, pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        if (!probeLand) return true;
        if (!level.mayInteract(user, pos)) return false;
        if (denial == Denial.BLOCK_BREAK) {
            return !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), user))
                    .isCanceled();
        }
        return !EventHooks.onBlockPlace(user, BlockSnapshot.create(level.dimension(), level, pos), Direction.UP);
    }

    public static boolean denies(ServerLevel level, BlockPos pos, Denial denial, @Nullable Entity actor,
            @Nullable Entity subject, @Nullable DamageSource source) {
        if (!enforcing(level)) return false;
        WorldRuleSavedData local = WorldRuleSavedData.local(level);
        WorldRuleSavedData shared = global(level.getServer());
        if (local.entries().isEmpty() && shared.entries().isEmpty()) return false;
        Entity responsible = responsible(actor);
        if (exempt(actor, responsible, subject)) return false;
        if ((denial == Denial.BLOCK_BREAK || denial == Denial.BLOCK_PLACE)
                && responsible instanceof ServerPlayer player && player.isCreative() && player.hasPermissions(2)) {
            return false;
        }
        return denies(local, level, pos, denial, responsible, source)
                || denies(shared, level, pos, denial, responsible, source);
    }

    /** Additional PvP and sanctuary gate for hostile overwrite paths that do not cause native damage. */
    public static boolean deniesHostileOverwrite(ServerPlayer user, LivingEntity target) {
        LivingEntity victim = target instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : target;
        if (!(victim instanceof Player) || user.getUUID().equals(victim.getUUID())
                || !(target.level() instanceof ServerLevel victimLevel)) return false;
        if (denies(victimLevel, target.blockPosition(), Denial.PLAYER_DAMAGE, user, victim, null)
                || denies(victimLevel, target.blockPosition(), Denial.PVP, user, victim, null)) return true;
        return denies(user.serverLevel(), user.blockPosition(), Denial.PVP, user, victim, null);
    }

    private static boolean denies(WorldRuleSavedData data, ServerLevel level, BlockPos pos, Denial denial,
            @Nullable Entity responsible, @Nullable DamageSource source) {
        for (WorldRuleZone zone : data.entries()) {
            if (!zone.covers(level.dimension(), pos) || responsible != null && zone.owner().equals(responsible.getUUID())
                    || zone.realm() != null && !realms.contains(level, pos, zone.realm())) continue;
            WorldRuleDefinition definition = WorldRuleCatalog.get(zone.rule());
            if (definition != null && definition.enabled() && definition.handler() == Handler.DENY
                    && definition.denial() == denial
                    && (!denial.harm() || source != null && definition.isAbout(source))) {
                return true;
            }
        }
        return false;
    }

    public static int cropGrowthDivisor(ServerLevel level, BlockPos pos) {
        if (!enforcing(level)) return 1;
        return Math.max(cropGrowthDivisor(WorldRuleSavedData.local(level), level, pos),
                cropGrowthDivisor(global(level.getServer()), level, pos));
    }

    private static int cropGrowthDivisor(WorldRuleSavedData data, ServerLevel level, BlockPos pos) {
        int divisor = 1;
        for (var zone : data.entries()) {
            if (!zone.covers(level.dimension(), pos)
                    || zone.realm() != null && !realms.contains(level, pos, zone.realm())) continue;
            var definition = WorldRuleCatalog.get(zone.rule());
            if (definition != null && definition.enabled() && definition.denial() == Denial.CROP_GROWTH) {
                if ("quarter_growth".equals(zone.option())) return 4;
                if ("half_growth".equals(zone.option())) divisor = 2;
            }
        }
        return divisor;
    }

    /** Whether the world's rules ask nothing of one of these; a Stand stands under them as its user does. */
    static boolean exempt(@Nullable Entity actor, @Nullable Entity responsible, @Nullable Entity subject) {
        Entity protectedSubject = subject instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : subject;
        return exempt(actor) || responsible != actor && exempt(responsible)
                || exempt(subject) || protectedSubject != subject && exempt(protectedSubject);
    }

    private static boolean exempt(@Nullable Entity entity) {
        return entity != null && WorldStateExemptions.isExempt(entity);
    }

    public static @Nullable Entity responsible(@Nullable Entity actor) {
        Entity current = actor;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current instanceof StandEntity stand && stand.getUser() != null) return stand.getUser();
            var stand = StandDamageContext.madeBy(current);
            if (stand != null) return stand.power().getUser();
            if (!(current instanceof TraceableEntity traced)) return current;
            Entity owner = traced.getOwner();
            if (owner == null || owner == current) return current;
            current = owner;
        }
        return current;
    }

    public static List<WorldRuleZone> zones(ServerLevel level) {
        if (!enforcing(level)) return List.of();
        List<WorldRuleZone> zones = new ArrayList<>();
        addEnabled(zones, level.getServer(), WorldRuleSavedData.local(level));
        addEnabled(zones, level.getServer(), global(level.getServer()));
        return List.copyOf(zones);
    }

    private static void addEnabled(List<WorldRuleZone> output, MinecraftServer server, WorldRuleSavedData data) {
        for (var zone : data.entries()) {
            WorldRuleDefinition rule = WorldRuleCatalog.get(zone.rule());
            if (!zone.dormantRealmInscription() && rule != null && rule.enabled()
                    && (zone.scope() != Scope.SERVER || settings.get().allowGamerules()
                            && WorldRuleGamerules.holds(server, zone.id()))) {
                output.add(zone);
            }
        }
    }

    public static List<WorldRuleZone> allZones(MinecraftServer server) {
        var result = new LinkedHashMap<Long, WorldRuleZone>();
        for (WorldRuleZone zone : global(server).entries()) result.put(zone.id(), zone);
        for (ServerLevel level : server.getAllLevels()) {
            for (WorldRuleZone zone : WorldRuleSavedData.local(level).entries()) result.put(zone.id(), zone);
        }
        return List.copyOf(result.values());
    }

    public static long ownedCount(MinecraftServer server, UUID author) {
        WorldRuleSavedData shared = global(server);
        long count = shared.entries().stream().filter(zone -> author.equals(zone.owner())).count();
        for (ServerLevel level : server.getAllLevels()) {
            count += WorldRuleSavedData.local(level).entries().stream().filter(zone -> author.equals(zone.owner())
                    && !automaticRealmRule(zone) && shared.get(zone.id()) == null).count();
        }
        return count;
    }

    public static List<WorldRuleZone> ownInscriptions(ServerPlayer user) {
        return allZones(user.serverLevel().getServer()).stream()
                .filter(zone -> zone.form() == Form.INSCRIBED && zone.owner().equals(user.getUUID())).toList();
    }

    public static List<WorldRuleZone> ownRealmInscriptions(ServerPlayer user) {
        return global(user.serverLevel().getServer()).entries().stream()
                .filter(zone -> zone.dormantRealmInscription() && zone.owner().equals(user.getUUID())).toList();
    }

    private static boolean automaticRealmRule(WorldRuleZone zone) {
        if (zone.realm() == null || zone.form() != Form.HELD || zone.soulsPaid() != 0 || zone.holdEndsAt() != 0) {
            return false;
        }
        return switch (zone.rule().toString()) {
            case "rotp_twoh:no_block_break", "rotp_twoh:no_block_place", "rotp_twoh:no_explosion_grief" -> true;
            default -> false;
        };
    }

    /** An author undoes any inscription of his, wherever he and it are. */
    public static Quote quoteRestore(ServerPlayer user, long id) {
        WorldRuleZone zone = find(user.serverLevel().getServer(), id);
        if (zone == null) return Quote.refused(Code.TARGET_LOST);
        if (!zone.owner().equals(user.getUUID())) return Quote.refused(Code.NO_PERMISSION);
        if (zone.form() != Form.INSCRIBED) return Quote.refused(Code.WRONG_TARGET);
        return new Quote(Code.OK, COST.restoreTruth(zone.soulsPaid()).souls(), 0);
    }

    public static Code restore(ServerPlayer user, long id) {
        return restoreCast(user, id).code();
    }

    public static CastResult restoreCast(ServerPlayer user, long id) {
        Quote price = quoteRestore(user, id);
        if (price.status() != Code.OK) return refused(price.status());
        if (!TwohSoulEnergy.trySpend(user, price.openingSouls())) return new CastResult(Code.OK, Failure.NO_SOULS, null);
        if (remove(user.getServer(), id)) return new CastResult(Code.OK, Failure.NONE, null);
        TwohSoulEnergy.add(user, price.openingSouls());
        return refused(Code.TARGET_LOST);
    }

    public static boolean stop(ServerPlayer user, long id) {
        WorldRuleZone zone = find(user.getServer(), id);
        return zone != null && zone.form() == Form.HELD && user.getUUID().equals(zone.owner())
                && remove(user.getServer(), id);
    }

    /** Installs the arena's built-in protections without billing its owner. */
    public static void addRealmDefaults(ServerPlayer user, UUID session) {
        ServerLevel level = user.serverLevel();
        if (!session.equals(realms.session(user)) || !realms.contains(level, user.blockPosition(), session)) return;
        WorldRuleSavedData data = WorldRuleSavedData.local(level);
        for (String path : List.of("no_block_break", "no_block_place", "no_explosion_grief")) {
            ResourceLocation rule = ResourceLocation.fromNamespaceAndPath("rotp_twoh", path);
            if (data.entries().stream().anyMatch(zone -> session.equals(zone.realm()) && rule.equals(zone.rule()))) continue;
            data.add(new WorldRuleZone(global(level.getServer()).nextId(), rule, "", Scope.REALM, Form.HELD,
                    level.dimension(), user.blockPosition(), 0, user.getUUID(), user.getGameProfile().getName(), session,
                    level.getGameTime(), 0, 0), 0, 0, user);
        }
        for (WorldRuleZone template : ownRealmInscriptions(user)) {
            if (data.get(template.id()) == null) {
                WorldRuleZone projection = template.inRealm(level.dimension(), user.blockPosition(), session);
                data.project(projection);
                TwohWorldRuleHooks.onRuleActivated(level, projection);
            }
        }
        changed(level, Scope.REALM);
    }

    public static void endRealm(MinecraftServer server, UUID session) {
        for (ServerLevel level : server.getAllLevels()) {
            WorldRuleSavedData data = WorldRuleSavedData.local(level);
            for (WorldRuleZone zone : List.copyOf(data.entries())) {
                if (session.equals(zone.realm())) remove(level, data, zone);
            }
        }
    }

    public static void endHeld(ServerPlayer user) {
        endHeld(user, false);
    }

    private static void endHeld(ServerPlayer user, boolean includeTimedRealm) {
        for (WorldRuleZone zone : allZones(user.getServer())) {
            if (zone.form() == Form.HELD && user.getUUID().equals(zone.owner())
                    && (zone.realm() == null || includeTimedRealm && zone.holdEndsAt() != 0)) {
                stop(user, zone.id());
            }
        }
    }

    private static @Nullable WorldRuleZone find(MinecraftServer server, long id) {
        WorldRuleZone global = global(server).get(id);
        if (global != null && !global.dormantRealmInscription()) return global;
        for (ServerLevel level : server.getAllLevels()) {
            WorldRuleZone local = WorldRuleSavedData.local(level).get(id);
            if (local != null) return local;
        }
        return global;
    }

    public static boolean remove(MinecraftServer server, long id) {
        WorldRuleZone zone = global(server).get(id);
        if (zone != null) {
            if (zone.scope() == Scope.SERVER) WorldRuleGamerules.remove(server, id);
            if (zone.dormantRealmInscription()) {
                for (ServerLevel level : server.getAllLevels()) WorldRuleSavedData.local(level).remove(id);
                boolean removed = global(server).remove(id);
                if (removed) resync(server);
                return removed;
            }
            return remove(server.overworld(), global(server), zone);
        }
        for (ServerLevel level : server.getAllLevels()) {
            WorldRuleSavedData data = WorldRuleSavedData.local(level);
            zone = data.get(id);
            if (zone != null) return remove(level, data, zone);
        }
        return false;
    }

    private static boolean remove(ServerLevel level, WorldRuleSavedData data, WorldRuleZone zone) {
        var held = zone.form() == Form.HELD ? data.held(zone.id()) : null;
        if (!data.remove(zone.id())) return false;
        changed(level, zone.scope());
        ServerPlayer owner = held == null ? null : held.owner();
        if (owner != null) syncOpenPage.accept(owner);
        LogUtils.getLogger().info("TWOH world rule {} ended (zone {}, owner {})", zone.rule(), zone.id(), zone.owner());
        return true;
    }

    public static void resync(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sync.accept(player);
    }

    private static void changed(ServerLevel level, Scope scope) {
        if (globalScope(scope)) resync(level.getServer());
        else level.players().forEach(sync);
    }

    @SubscribeEvent
    public static void addCatalog(AddReloadListenerEvent event) {
        event.addListener(new WorldRuleCatalog(false));
    }

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension().equals(TwohRealm.DIMENSION)
                && level.getLevelData() instanceof WorldRuleDimensionSky sky) {
            sky.twoh$pinLocalDayTime(18_000L);
            level.updateSkyBrightness();
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        WorldRuleCatalog.commitReload();
        WorldRuleGamerules.recover(server);
        // A lease without its inscription was journaled right before a crash: this gives the world its own value back.
        reconcileGamerules(server, settings.get(), true);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer user) sync.accept(user);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer user) endHeld(user, true);
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer user) {
            endHeld(user, true);
            sync.accept(user);
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer user) endHeld(user, true);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        tick(event.getServer());
    }

    public static void tick(MinecraftServer server) {
        Settings current = settings.get();
        tickHeld(server, current);
        reconcileGamerules(server, current, false);
    }

    public static void reconcileGamerules(MinecraftServer server) {
        reconcileGamerules(server, settings.get(), false);
    }

    /** An inscription the server does not allow now waits while the world has its own value; only an undo removes it. */
    private static void reconcileGamerules(MinecraftServer server, Settings current, boolean starting) {
        WorldRuleSavedData global = global(server);
        // In the order of writing, so that of two waiting inscriptions of one key the older one resumes.
        var active = new LinkedHashMap<Long, GameruleWrite>();
        for (var zone : global.entries()) {
            if (zone.scope() != Scope.SERVER) continue;
            var rule = WorldRuleCatalog.get(zone.rule());
            var write = gameruleEnabled(server, current, zone, rule) ? gameruleWrite(rule, zone.option()) : null;
            if (write != null && (write.clampedValue() == null || !(rule.gamerule() instanceof DynamicIntegerGamerule))
                    && WorldRuleGamerules.leaseMatches(server, zone.id(), rule.gamerule().key(), write.value())) {
                active.put(zone.id(), write);
            }
        }
        boolean changed = WorldRuleGamerules.reconcile(server, active::containsKey);
        for (var entry : active.entrySet()) {
            var rule = WorldRuleCatalog.get(global.get(entry.getKey()).rule());
            changed |= WorldRuleGamerules.ensure(server, entry.getKey(), rule.gamerule().key(),
                    entry.getValue().value(), starting);
        }
        if (changed) resync(server);
    }

    private static boolean gameruleEnabled(MinecraftServer server, Settings current, WorldRuleZone zone,
            @Nullable WorldRuleDefinition definition) {
        if (definition == null || !definition.enabled() || definition.gamerule() == null || !current.allowGamerules()
                || !current.enabled() || !current.masterEnabled() && !current.disabledKeepsEnforcing()
                || current.blockedDimensions().contains(zone.dimension().location())) return false;
        var policy = WorldRuleCatalog.gameruleSettings();
        String key = definition.gamerule().key();
        if (policy.excluded(key)) return false;
        var player = server.getPlayerList().getPlayer(zone.owner());
        var profile = new GameProfile(zone.owner(), zone.ownerName());
        boolean admin = player != null ? isAdmin(player) : server.getProfilePermissions(profile) >= 2
                || server.isSingleplayerOwner(profile);
        return allowed(current.gameruleRules(), admin) && allowed(current.universeRules(), admin)
                && allowed(current.inscribedRules(), admin) && (!policy.adminOnly(key) || admin);
    }

    private static void collectHeld(List<HeldRule> rules, ServerLevel storedIn, WorldRuleSavedData data) {
        for (long id : data.heldIds()) {
            WorldRuleZone zone = data.get(id);
            WorldRuleSavedData.Held held = data.held(id);
            if (zone != null && held != null) rules.add(new HeldRule(storedIn, data, zone, held));
        }
    }

    private static void tickHeld(MinecraftServer server, Settings current) {
        var rules = new ArrayList<HeldRule>();
        collectHeld(rules, server.overworld(), global(server));
        for (ServerLevel level : server.getAllLevels()) collectHeld(rules, level, WorldRuleSavedData.local(level));
        rules.sort(Comparator.comparingLong((HeldRule rule) -> rule.zone().createdAt())
                .thenComparingLong(rule -> rule.zone().id()));
        var grades = new HashMap<UUID, Limits>();
        var remaining = new HashMap<UUID, Long>();
        List<WorldRuleZone> allZones = null;
        for (HeldRule entry : rules) {
            var zone = entry.zone();
            var held = entry.held();
            ServerPlayer owner = held.owner();
            WorldRuleDefinition rule = WorldRuleCatalog.get(zone.rule());
            if (!current.masterEnabled() || !current.enabled() || rule == null || !rule.enabled()
                    || current.blockedDimensions().contains(zone.dimension().location())
                    || owner == null || !owner.isAlive() || !owner.level().dimension().equals(zone.dimension())
                    || zone.realm() != null && !zone.realm().equals(realms.session(owner))) {
                remove(entry.storedIn(), entry.data(), zone);
                continue;
            }
            Long slots = null;
            if (!automaticRealmRule(zone)) {
                Limits grade = grades.computeIfAbsent(zone.owner(), ignored -> limits(owner));
                var request = new Request(zone.rule(), zone.option(), zone.scope(), zone.form(), zone.radius());
                if (checkProgress(owner, rule, request, grade) != Code.OK) {
                    remove(entry.storedIn(), entry.data(), zone);
                    continue;
                }
                if (zone.form() == Form.HELD && grade.maxActive() != Integer.MAX_VALUE) {
                    if (allZones == null) allZones = allZones(server);
                    slots = remaining.get(zone.owner());
                    if (slots == null) {
                        long written = allZones.stream().filter(candidate -> candidate.form() == Form.INSCRIBED
                                && candidate.owner().equals(zone.owner())).count();
                        slots = grade.maxActive() - written;
                    }
                    if (slots <= 0) {
                        remove(entry.storedIn(), entry.data(), zone);
                        continue;
                    }
                }
            }
            long now = owner.serverLevel().getGameTime();
            boolean expired = zone.holdEndsAt() != 0 && now >= zone.holdEndsAt();
            // Settle the final full second on its boundary. Never collect a missed bill after expiry.
            long due = expired && now > zone.holdEndsAt() ? 0 : held.due(now);
            if (due > 0 && !TwohSoulEnergy.trySpend(owner, due)) {
                remove(entry.storedIn(), entry.data(), zone);
            } else if (expired) {
                stop(owner, zone.id());
            } else if (slots != null) {
                remaining.put(zone.owner(), slots - 1);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !enforcing(level)
                || !level.getData(ModDataAttachmentTypes.TIME_STOP.get()).getInstances().isEmpty()) return;

        WorldRuleZone weather = newest(level, Handler.WEATHER_HOLD);
        if (weather != null && level.dimensionType().hasSkyLight()) {
            applySky(level, Handler.WEATHER_HOLD, weather.option(), 0, true);
        }
        WorldRuleZone time = newest(level, Handler.TIME_HOLD);
        if (time != null) applySky(level, Handler.TIME_HOLD, "", time.fixedTime(), true);
    }

    static boolean enforcing(ServerLevel level) {
        // Every creature asks several times a tick, and reading the settings builds them anew.
        if (!anyAwake(WorldRuleSavedData.local(level)) && !anyAwake(global(level.getServer()))) {
            return false;
        }
        Settings active = settings.get();
        return active.enabled() && (active.masterEnabled() || active.disabledKeepsEnforcing())
                && !active.blockedDimensions().contains(level.dimension().location());
    }

    // A rule of somebody's own heaven sleeps in the book of all worlds until that heaven opens.
    private static boolean anyAwake(WorldRuleSavedData data) {
        for (WorldRuleZone zone : data.entries()) {
            if (!zone.dormantRealmInscription()) return true;
        }
        return false;
    }

    static @Nullable WorldRuleZone newest(ServerLevel level, Handler handler) {
        WorldRuleZone newest = null;
        for (WorldRuleZone zone : WorldRuleSavedData.local(level).entries()) {
            if (zone.scope() != Scope.DIMENSION) continue;
            WorldRuleDefinition rule = WorldRuleCatalog.get(zone.rule());
            if (rule != null && rule.enabled() && rule.handler() == handler
                    && (newest == null || zone.id() > newest.id())) newest = zone;
        }
        return newest;
    }

    private static String currentWeather(ServerLevel level) {
        var data = level.getLevelData();
        return data.isThundering() ? "thunder" : data.isRaining() ? "rain" : "clear";
    }

    private static void applySky(ServerLevel level, Handler handler, String option, long fixedTime, boolean hold) {
        switch (handler) {
            case WEATHER_SET, WEATHER_HOLD -> {
                if (level.getLevelData() instanceof WorldRuleDimensionSky local) local.twoh$enableLocalWeather();
                boolean clear = option.equals("clear");
                int duration = hold ? 2 : 6000;
                level.setWeatherParameters(clear ? duration : 0, clear ? 0 : duration, !clear, option.equals("thunder"));
            }
            case TIME_SET -> {
                int time = switch (option) {
                    case "noon" -> 6000;
                    case "sunset" -> 12000;
                    case "midnight" -> 18000;
                    default -> 0;
                };
                setDayTime(level, level.getDayTime() - Math.floorMod(level.getDayTime(), 24000) + time);
            }
            case TIME_HOLD -> setDayTime(level, fixedTime);
            default -> throw new IllegalArgumentException("Not a sky rule: " + handler);
        }
    }

    private static void setDayTime(ServerLevel level, long time) {
        if (level.getLevelData() instanceof WorldRuleDimensionSky local) local.twoh$setLocalDayTime(time);
        else level.setDayTime(time);
    }

    private static boolean globalScope(Scope scope) {
        return scope == Scope.UNIVERSE || scope == Scope.SERVER;
    }

    private static WorldRuleSavedData store(ServerLevel level, Scope scope) {
        return globalScope(scope) ? global(level.getServer()) : WorldRuleSavedData.local(level);
    }

    private static WorldRuleSavedData global(MinecraftServer server) {
        return WorldRuleSavedData.global(server.overworld());
    }
}
