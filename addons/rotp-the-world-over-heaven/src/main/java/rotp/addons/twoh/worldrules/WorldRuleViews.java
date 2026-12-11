package rotp.addons.twoh.worldrules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.WorldZonesPayload;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.DynamicBooleanGamerule;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.DynamicIntegerGamerule;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.stand.WorldEffects;

public final class WorldRuleViews {

    private WorldRuleViews() {}

    public record PriceDefinition(ResourceLocation rule, Handler handler, double globalBaseCost) {}

    public record PricingSettings(double realmCostFactor, double costMultiplier) {}

    /** A stored personal Heaven inscription outside the active zone list has {@code active == false}. */
    public record ZoneRestore(long zoneId, long price, Code status, boolean active) {}

    public record WorldEffect(WorldEffects.Key key, String type, String ownerName,
            @Nullable WorldEffects.Magnitude magnitude, boolean cancelable, boolean alterable,
            @Nullable WorldEffects.Bounds bounds) {}

    public record WorldPage(List<OverwriteWire.WorldZone> zones, List<OverwriteWire.WorldRuleAvailability> rules,
            int dimensionCount, List<ZoneRestore> restores, List<WorldEffect> effects, int ownRules,
            PricingSettings pricing, long revision) {
        public WorldPage {
            zones = List.copyOf(zones);
            rules = List.copyOf(rules);
            restores = List.copyOf(restores);
            effects = List.copyOf(effects);
        }
    }

    public static List<OverwriteWire.WorldRuleDefinition> definitions() {
        var snapshot = WorldRuleCatalog.snapshot();
        return snapshot.definitions().stream().map(rule -> definition(snapshot, rule)).toList();
    }

    @Nullable
    public static OverwriteWire.WorldRuleDefinition definition(ResourceLocation id) {
        var snapshot = WorldRuleCatalog.snapshot();
        var rule = snapshot.byId().get(id);
        return rule == null ? null : definition(snapshot, rule);
    }

    private static OverwriteWire.WorldRuleDefinition definition(WorldRuleCatalog.Snapshot snapshot,
            WorldRuleDefinition rule) {
        var scopes = rule.scopes().stream().map(WorldRuleViews::scope).toList();
        var forms = rule.forms().stream().map(WorldRuleViews::form).toList();
        var original = new OverwriteWire.WorldRuleDefinition(rule.id(), rule.group(), rule.options(), scopes, forms,
                rule.baseCost());
        if (rule.gamerule() == null && !rule.handler().adapter()) return original;
        String key = rule.gamerule() == null ? null : rule.gamerule().key();
        var source = key == null ? adapterSource(rule.handler()) : snapshot.sources().get(key);
        var registered = key == null ? null : snapshot.registered().get(key);
        String name = original.nameKey();
        String description = original.descriptionKey();
        String group = original.groupKey();
        var input = original.inputKind();
        OverwriteWire.IntegerBounds bounds = null;
        Integer initial = null;
        if (rule.gamerule() instanceof DynamicBooleanGamerule toggle) {
            input = OverwriteWire.InputKind.BOOLEAN;
            initial = toggle.defaultValue() ? 1 : 0;
        } else if (rule.gamerule() instanceof DynamicIntegerGamerule number) {
            input = OverwriteWire.InputKind.INTEGER;
            bounds = new OverwriteWire.IntegerBounds(number.min(), number.max());
            initial = number.defaultValue();
        }
        if (registered != null && (input == OverwriteWire.InputKind.BOOLEAN || input == OverwriteWire.InputKind.INTEGER)) {
            name = registered.key().getDescriptionId();
            description = name + ".description";
            group = registered.key().getCategory().getDescriptionId();
        }
        return new OverwriteWire.WorldRuleDefinition(rule.id(), rule.group(), rule.options(), scopes, forms,
                rule.baseCost(), name, description, group, source == null ? null : source.id(),
                source == null ? null : bounded(source.name()), key, input, bounds, initial);
    }

    private static String bounded(String name) {
        return name.length() <= WorldRuleDefinition.MAX_WIRE_TEXT
                ? name : name.substring(0, WorldRuleDefinition.MAX_WIRE_TEXT);
    }

    private static WorldRuleGameruleOrigins.Source adapterSource(Handler handler) {
        return handler == Handler.ECLIPTIC_SEASON_SET
                ? new WorldRuleGameruleOrigins.Source("eclipticseasons", "Ecliptic Seasons")
                : new WorldRuleGameruleOrigins.Source("eternal_starlight", "Eternal Starlight");
    }

    /** The extra pricing fields in the same catalogue order as definitions(). */
    public static List<PriceDefinition> priceDefinitions() {
        return WorldRuleCatalog.definitions().stream()
                .map(rule -> new PriceDefinition(rule.id(), rule.handler(), rule.globalBaseCost())).toList();
    }

    public static WorldZonesPayload payload(ServerLevel level) {
        var snapshot = WorldRuleCatalog.snapshot();
        return new WorldZonesPayload(zones(level, snapshot.definitions()), snapshot.revision());
    }

    public static OverwriteWire.WorldView view(ServerPlayer player) {
        var snapshot = WorldRuleCatalog.snapshot();
        var rules = snapshot.definitions();
        var level = player.serverLevel();
        return new OverwriteWire.WorldView(zones(level, rules), availability(player, rules),
                level.getServer().levelKeys().size(), List.of(), List.of(), 0, new PricingSettings(0.1, 1.0),
                List.of(), snapshot.revision());
    }

    /** The crosshair target comes from the server's page session and has already passed its reach check. */
    public static WorldPage worldPage(ServerPlayer player, @Nullable BlockPos validatedTarget) {
        var snapshot = WorldRuleCatalog.snapshot();
        var rules = snapshot.definitions();
        ServerLevel level = player.serverLevel();
        var server = level.getServer();
        List<OverwriteWire.WorldZone> zones = new ArrayList<>();
        List<ZoneRestore> restores = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (WorldRuleZone zone : TwohWorldRules.zones(level)) {
            if (zone.realm() != null && !TwohWorldRules.realmContains(level, player.blockPosition(), zone.realm())) {
                continue;
            }
            var row = zoneView(zone, rules);
            if (row == null) continue;
            zones.add(row);
            seen.add(zone.id());
            if (zone.form() == Form.INSCRIBED) {
                restores.add(restoreView(player, zone, validatedTarget));
            }
        }
        for (WorldRuleZone zone : TwohWorldRules.ownRealmInscriptions(player)) {
            if (!seen.add(zone.id())) continue;
            var row = zoneView(zone, rules);
            // Keep the stored inscription reachable even if its datapack definition disappears.
            zones.add(row != null ? row : new OverwriteWire.WorldZone(zone.id(), -1, -1,
                    OverwriteWire.RuleScope.REALM, null, 0, zone.ownerName(), OverwriteWire.RuleForm.INSCRIBED));
            var quote = TwohWorldRules.quoteRestoreForView(player, zone.id());
            restores.add(new ZoneRestore(zone.id(), price(quote), quote.status(), false));
        }
        var settings = TwohWorldRules.settings();
        var pricing = new PricingSettings(settings.realmCostFactor(), settings.costMultiplier());
        int ownRules = (int) Math.min(Integer.MAX_VALUE, TwohWorldRules.ownedCount(server, player.getUUID()));
        return new WorldPage(zones, availability(player, rules), server.levelKeys().size(), restores,
                effects(player), ownRules, pricing, snapshot.revision());
    }

    private static ZoneRestore restoreView(ServerPlayer player, WorldRuleZone zone, @Nullable BlockPos target) {
        if (target != null) {
            var checked = TwohWorldRules.quoteRestore(player, zone.id(), target);
            if (checked.status() == Code.OK || checked.status() == Code.NO_PERMISSION) {
                return new ZoneRestore(zone.id(), price(checked), checked.status(), true);
            }
            var generic = TwohWorldRules.quoteRestoreForView(player, zone.id());
            return new ZoneRestore(zone.id(), price(generic), checked.status(), true);
        }
        var generic = TwohWorldRules.quoteRestoreForView(player, zone.id());
        Code status = generic.status() == Code.OK ? Code.TARGET_LOST : generic.status();
        return new ZoneRestore(zone.id(), price(generic), status, true);
    }

    private static long price(TwohWorldRules.Quote quote) {
        return quote.status() == Code.OK || quote.openingSouls() > 0 ? quote.openingSouls() : -1;
    }

    private static List<WorldEffect> effects(ServerPlayer player) {
        return WorldEffects.list(player.serverLevel()).stream()
                .filter(entry -> entry.owner() == null || !entry.owner().getUUID().equals(player.getUUID()))
                .sorted(Comparator.comparing((WorldEffects.Entry entry) -> entry.key().modId())
                        .thenComparing(entry -> entry.key().effectId()))
                .map(WorldRuleViews::effectView)
                .toList();
    }

    private static WorldEffect effectView(WorldEffects.Entry entry) {
        String type = switch (entry.type()) {
            case TIME_ACCELERATION -> "acceleration";
            case PARALLEL_WORLD -> "other";
            default -> entry.type().name().toLowerCase(Locale.ROOT);
        };
        var owner = entry.owner();
        return new WorldEffect(entry.key(), type, owner == null ? "" : owner.getName().getString(),
                entry.magnitude(), entry.canCancel(), entry.canAlter(), entry.bounds());
    }

    private static List<OverwriteWire.WorldRuleAvailability> availability(ServerPlayer player,
            List<WorldRuleDefinition> rules) {
        List<OverwriteWire.WorldRuleAvailability> status = new ArrayList<>();
        for (int index = 0; index < rules.size(); index++) {
            var rule = rules.get(index);
            List<String> options = rule.options().isEmpty() ? List.of("") : rule.options();
            if (rule.gamerule() instanceof DynamicIntegerGamerule number) {
                options = List.of(Integer.toString(Math.clamp(number.defaultValue(), number.min(), number.max())));
            }
            Integer current = gameruleValue(player, rule);
            for (Scope scope : rule.scopes()) {
                for (Form form : rule.forms()) {
                    Code available = null;
                    for (String option : options) {
                        var request = new TwohWorldRules.Request(rule.id(), option, scope, form, scope == Scope.AREA ? 16 : 0);
                        Code result = TwohWorldRules.preview(player, request).status();
                        if (available == null || result == Code.OK) available = result;
                        if (result == Code.OK) break;
                    }
                    status.add(new OverwriteWire.WorldRuleAvailability(index, scope(scope), form(form), available, current));
                }
            }
        }
        return status;
    }

    @Nullable
    private static Integer gameruleValue(ServerPlayer player, WorldRuleDefinition rule) {
        if (rule.gamerule() == null) return null;
        var registered = WorldRuleCatalog.registered(rule.gamerule().key());
        if (registered == null) return null;
        var value = registered.value(player.getServer().getGameRules());
        if (value instanceof GameRules.BooleanValue toggle) return toggle.get() ? 1 : 0;
        return value instanceof GameRules.IntegerValue number ? number.get() : null;
    }

    private static List<OverwriteWire.WorldZone> zones(ServerLevel level, List<WorldRuleDefinition> rules) {
        var zones = new ArrayList<OverwriteWire.WorldZone>();
        for (WorldRuleZone zone : TwohWorldRules.zones(level)) {
            var row = zoneView(zone, rules);
            if (row != null) zones.add(row);
        }
        return zones;
    }

    private static @Nullable OverwriteWire.WorldZone zoneView(WorldRuleZone zone, List<WorldRuleDefinition> rules) {
        var definition = WorldRuleCatalog.get(zone.rule());
        if (definition == null) return null;
        int index = rules.indexOf(definition);
        if (index < 0) return null;
        BlockPos center = zone.scope() == Scope.AREA || zone.realm() != null ? zone.center() : null;
        Integer value = definition.gamerule() instanceof DynamicIntegerGamerule
                ? Integer.valueOf(zone.option()) : null;
        return new OverwriteWire.WorldZone(zone.id(), index, definition.options().indexOf(zone.option()),
                scope(zone.scope()), center, zone.radius(), zone.ownerName(), form(zone.form()), value);
    }

    private static OverwriteWire.RuleScope scope(Scope scope) {
        return switch (scope) {
            case AREA -> OverwriteWire.RuleScope.RADIUS;
            case DIMENSION -> OverwriteWire.RuleScope.DIMENSION;
            case REALM -> OverwriteWire.RuleScope.REALM;
            case UNIVERSE, SERVER -> OverwriteWire.RuleScope.UNIVERSE;
        };
    }

    private static OverwriteWire.RuleForm form(Form form) {
        return form == Form.HELD ? OverwriteWire.RuleForm.MAINTAINED : OverwriteWire.RuleForm.INSCRIBED;
    }
}
