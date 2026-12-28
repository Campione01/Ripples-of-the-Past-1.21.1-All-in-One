package rotp.addons.twoh.worldrules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload.Type;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class WorldRuleEnvironment {
    /**
     * Of two rules that contradict each other the first one here holds: the one with the narrower scope (the scope enum
     * lists them from most to least specific), then the one written later.
     */
    static final Comparator<WorldRuleZone> PRIORITY = Comparator.comparing(WorldRuleZone::scope)
            .thenComparing(Comparator.comparingLong(WorldRuleZone::id).reversed());

    public enum Weather {
        CLEAR, RAIN, THUNDER, SNOW;

        public boolean isRain() { return this == RAIN || this == THUNDER; }

        static Weather decode(String option) {
            return switch (option) {
                case "clear" -> CLEAR;
                case "rain" -> RAIN;
                case "thunder" -> THUNDER;
                case "snow" -> SNOW;
                default -> throw new IllegalArgumentException("Unknown environment weather: " + option);
            };
        }
    }

    public record Column(double cx, double cz, double radius) {
        public Column {
            if (!Double.isFinite(cx) || !Double.isFinite(cz) || !Double.isFinite(radius) || radius <= 0) {
                throw new IllegalArgumentException("Invalid environment column");
            }
        }

        public Column(BlockPos center, int radius) {
            this(center.getX() + 0.5, center.getZ() + 0.5, radius);
        }
    }

    private WorldRuleEnvironment() {}

    public static @Nullable Weather weather(ServerLevel level, BlockPos pos, @Nullable Entity entity) {
        var zone = at(level, pos, entity, Type.WEATHER, false);
        return zone == null ? null : Weather.decode(zone.option());
    }

    public static @Nullable Long localTime(ServerLevel level, BlockPos pos, @Nullable Entity entity) {
        var zone = at(level, pos, entity, Type.TIME, false);
        return zone == null ? null : dayTime(zone);
    }

    public static @Nullable Long localTimeForSunburn(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return null;
        var zone = at(level, entity.blockPosition(), entity, Type.TIME, true);
        return zone == null ? null : dayTime(zone);
    }

    public static double gravityMultiplier(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return 1;
        var zone = at(level, entity.blockPosition(), entity, Type.GRAVITY, true);
        return zone == null ? 1 : gravity(zone);
    }

    public static WorldRuleEnvironmentPayload payload(ServerPlayer viewer) {
        List<WorldRuleEnvironmentPayload.Zone> entries = new ArrayList<>();
        ServerLevel level = viewer.serverLevel();
        if (!WorldStateExemptions.isExempt(viewer)) {
            List<WorldRuleZone> zones = new ArrayList<>(TwohWorldRules.zones(level));
            zones.sort(PRIORITY);
            for (var zone : zones) {
                var rule = WorldRuleCatalog.get(zone.rule());
                if (rule == null || !validOption(rule, zone) || zone.dormantRealmInscription()
                        || zone.scope() != Scope.UNIVERSE && !zone.dimension().equals(level.dimension())) continue;
                Type type = environmentType(rule.handler(), zone.scope());
                if (type == null) continue;
                Column column = switch (zone.scope()) {
                    case AREA -> new Column(zone.center(), zone.radius());
                    case REALM -> TwohWorldRules.realmColumn(level, zone.realm());
                    default -> null;
                };
                if (zone.scope() == Scope.REALM && column == null
                        && (type == Type.TIME
                            || !TwohWorldRules.realmContains(level, viewer.blockPosition(), zone.realm()))) continue;
                boolean owner = zone.owner().equals(viewer.getUUID());
                double factor = type == Type.GRAVITY ? gravity(zone) : 1;
                entries.add(new WorldRuleEnvironmentPayload.Zone(zone.id(), type, zone.scope(), column,
                        type == Type.WEATHER ? Weather.decode(zone.option()) : Weather.CLEAR,
                        type == Type.TIME ? dayTime(zone) : 0,
                        type == Type.TIME && (rule.handler() == Handler.TIME_HOLD || zone.option().equals("freeze")),
                        factor, !owner || !harmfulGravity(factor)));
                if (entries.size() == WorldRuleEnvironmentPayload.MAX_ZONES) break;
            }
        }
        return new WorldRuleEnvironmentPayload(level.dimension(), entries);
    }

    static double optionGravity(String option) {
        return switch (option) {
            case "zero" -> 0;
            case "low" -> 0.5;
            case "heavy_1_5" -> 1.5;
            case "heavy_2" -> 2;
            case "heavy_3" -> 3;
            case "heavy_4" -> 4;
            default -> throw new IllegalArgumentException("Unknown environment gravity: " + option);
        };
    }

    static long selectedTime(long now, String option) {
        return switch (option) {
            case "sunrise" -> 23500;
            case "noon" -> 6000;
            case "sunset" -> 12500;
            case "midnight" -> 18000;
            case "freeze" -> now;
            default -> throw new IllegalArgumentException("Unknown environment time: " + option);
        };
    }

    private static long dayTime(WorldRuleZone zone) {
        return zone.option().isEmpty() ? zone.fixedTime() : selectedTime(zone.fixedTime(), zone.option());
    }

    private static @Nullable Type environmentType(Handler handler, Scope scope) {
        return switch (handler) {
            case ENV_WEATHER -> Type.WEATHER;
            case ENV_TIME -> Type.TIME;
            case TIME_SET, TIME_HOLD -> scope == Scope.REALM ? Type.TIME : null;
            case ENV_GRAVITY, GRAVITY -> Type.GRAVITY;
            default -> null;
        };
    }

    private static boolean validOption(WorldRuleDefinition rule, WorldRuleZone zone) {
        return switch (rule.handler()) {
            case ENV_WEATHER, ENV_TIME, ENV_GRAVITY, TIME_SET -> rule.options().contains(zone.option());
            case TIME_HOLD -> zone.option().isEmpty();
            default -> true;
        };
    }

    private static boolean harmfulGravity(double factor) {
        return factor == 0 || factor > 1;
    }

    private static double gravity(WorldRuleZone zone) {
        // The original low_gravity definition has no option and still contributes half gravity.
        return zone.option().isEmpty() ? 0.5 : optionGravity(zone.option());
    }

    private static @Nullable WorldRuleZone at(ServerLevel level, BlockPos pos, @Nullable Entity subject,
            Type type, boolean skipHarmfulOwner) {
        if (!TwohWorldRules.enforcing(level)) return null;
        var local = WorldRuleSavedData.local(level).entries();
        var global = WorldRuleSavedData.global(level.getServer().overworld()).entries();
        Entity owner = subject instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : subject;
        if (subject != null && WorldStateExemptions.isExempt(subject)
                || owner != null && owner != subject && WorldStateExemptions.isExempt(owner)) return null;
        WorldRuleZone best = bestOf(null, local, level, pos, owner, type, skipHarmfulOwner);
        return bestOf(best, global, level, pos, owner, type, skipHarmfulOwner);
    }

    private static @Nullable WorldRuleZone bestOf(@Nullable WorldRuleZone best, Iterable<WorldRuleZone> zones,
            ServerLevel level, BlockPos pos, @Nullable Entity subject, Type type, boolean skipHarmfulOwner) {
        for (WorldRuleZone zone : zones) {
            if (zone.dormantRealmInscription() || best != null && PRIORITY.compare(zone, best) >= 0
                    || !zone.covers(level.dimension(), pos)
                    || zone.realm() != null && !TwohWorldRules.realmContains(level, pos, zone.realm())) continue;
            var rule = WorldRuleCatalog.get(zone.rule());
            if (rule == null || !rule.enabled() || !validOption(rule, zone)
                    || environmentType(rule.handler(), zone.scope()) != type) continue;
            if (skipHarmfulOwner && subject != null && zone.owner().equals(subject.getUUID())
                    && (type == Type.TIME || harmfulGravity(gravity(zone)))) continue;
            best = zone;
        }
        return best;
    }
}
