package rotp.addons.twoh.worldrules;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;

import com.google.common.hash.Hashing;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameRules.Category;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.DynamicBooleanGamerule;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.DynamicIntegerGamerule;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.GameruleParameter;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/** GameRules IDs are strings, not registry ResourceLocations. Keep the registered key throughout. */
public final class WorldRuleGameRuleIndex {
    public static final Set<String> TECHNICAL = Set.of("commandBlockOutput", "logAdminCommands", "sendCommandFeedback",
            "reducedDebugInfo", "disableElytraMovementCheck", "spectatorsGenerateChunks",
            "commandModificationBlockLimit", "maxCommandChainLength", "maxCommandForkCount", "spawnChunkRadius",
            "randomTickSpeed", "spawnRadius");
    static final Map<String, String> COVERED = Map.of("fallDamage", "no_fall_damage", "fireDamage", "no_fire_damage",
            "keepInventory", "keep_inventory", "mobGriefing", "no_mob_griefing", "doFireTick", "no_fire_spread",
            "naturalRegeneration", "no_natural_regen");
    private static final Map<Category, Double> COSTS = Map.of(Category.PLAYER, 300.0, Category.MOBS, 350.0,
            Category.SPAWNING, 350.0, Category.DROPS, 500.0, Category.UPDATES, 180.0, Category.CHAT, 100.0,
            Category.MISC, 300.0);
    private static final Bounds FALLBACK = new Bounds(-4096, 4096);
    private static final Map<String, Bounds> VANILLA_BOUNDS = Map.ofEntries(
            Map.entry("playersNetherPortalCreativeDelay", new Bounds(1, 1200)),
            Map.entry("playersNetherPortalDefaultDelay", new Bounds(1, 1200)),
            Map.entry("playersSleepingPercentage", new Bounds(0, 101)),
            Map.entry("maxEntityCramming", new Bounds(0, 64)),
            Map.entry("snowAccumulationHeight", new Bounds(0, 8)),
            Map.entry("spawnRadius", new Bounds(0, 32)),
            Map.entry("spawnChunkRadius", new Bounds(0, 32)),
            Map.entry("randomTickSpeed", new Bounds(0, 16)),
            Map.entry("commandModificationBlockLimit", new Bounds(1, 32768)),
            Map.entry("maxCommandChainLength", new Bounds(1, 65536)),
            Map.entry("maxCommandForkCount", new Bounds(1, 65536)));

    private WorldRuleGameRuleIndex() {}

    public record Bounds(int min, int max) {
        public Bounds {
            if (min > max) throw new IllegalArgumentException("Reversed gamerule interval");
        }

        int clamp(int value) {
            return Math.clamp(value, min, max);
        }
    }

    public record Settings(Set<String> excluded, Set<String> adminAllowed, Map<Category, Double> costs,
            Map<String, Bounds> integerBounds, Map<String, String> sourceOverrides) {
        public static final Settings DEFAULT = new Settings(Set.of(), Set.of(), Map.of(), Map.of(), Map.of());

        public Settings {
            excluded = Set.copyOf(excluded);
            adminAllowed = Set.copyOf(adminAllowed);
            var merged = new EnumMap<Category, Double>(Category.class);
            merged.putAll(COSTS);
            merged.putAll(costs);
            if (merged.values().stream().anyMatch(value -> !Double.isFinite(value) || value < 0)) {
                throw new IllegalArgumentException("Gamerule costs must be finite and nonnegative");
            }
            costs = Map.copyOf(merged);
            integerBounds = Map.copyOf(integerBounds);
            sourceOverrides = Map.copyOf(sourceOverrides);
        }

        boolean excluded(String key) {
            return hardExcluded(key) || excluded.contains(key) || TECHNICAL.contains(key) && !adminAllowed.contains(key);
        }

        boolean adminOnly(String key) {
            return TECHNICAL.contains(key) || adminAllowed.contains(key);
        }

        @Nullable Bounds interval(Registered<?> rule) {
            String id = rule.key().getId();
            Bounds vanilla = VANILLA_BOUNDS.get(id);
            Bounds configured = vanilla != null ? vanilla : integerBounds.getOrDefault(id, FALLBACK);
            if (rule.type().createArgument("value").getType() instanceof IntegerArgumentType parser) {
                int min = Math.max(configured.min(), parser.getMinimum());
                int max = Math.min(configured.max(), parser.getMaximum());
                return min <= max ? new Bounds(min, max) : null;
            }
            return configured;
        }
    }

    public static boolean validKey(String key) {
        return !key.isBlank() && key.length() <= WorldRuleDefinition.MAX_WIRE_TEXT - "gamerule..description".length()
                && key.codePoints().noneMatch(c -> Character.isISOControl(c) || Character.isWhitespace(c));
    }

    static boolean hardExcluded(String key) {
        return GameRules.RULE_DAYLIGHT.getId().equals(key) || GameRules.RULE_WEATHER_CYCLE.getId().equals(key);
    }

    public static double defaultCost(Category category) {
        return COSTS.getOrDefault(category, 300.0);
    }

    public static ResourceLocation id(String rawId) {
        return ResourceLocation.fromNamespaceAndPath("rotp_twoh",
                "auto_gamerule/" + Hashing.sha256().hashString(rawId, StandardCharsets.UTF_8));
    }

    static Map<String, Registered<?>> collect() {
        Map<String, Registered<?>> rules = new TreeMap<>();
        GameRules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor() {
            @Override
            public <T extends GameRules.Value<T>> void visit(GameRules.Key<T> key, GameRules.Type<T> type) {
                if (!validKey(key.getId())) return;
                T initial = type.createRule();
                if (initial instanceof GameRules.BooleanValue || initial instanceof GameRules.IntegerValue) {
                    rules.put(key.getId(), new Registered<>(key, type, initial));
                }
            }
        });
        return rules;
    }

    record Registered<T extends GameRules.Value<T>>(GameRules.Key<T> key, GameRules.Type<T> type, T initial) {
        T value(GameRules rules) {
            return rules.getRule(key);
        }

        @Nullable WorldRuleDefinition definition(Settings settings) {
            String name = key.getId();
            GameruleParameter parameter;
            List<String> options;
            if (initial instanceof GameRules.BooleanValue toggle) {
                parameter = new DynamicBooleanGamerule(name, toggle.get());
                options = List.of("false", "true");
            } else {
                Bounds interval = settings.interval(this);
                if (interval == null) return null;
                parameter = new DynamicIntegerGamerule(name, ((GameRules.IntegerValue) initial).get(),
                        interval.min(), interval.max());
                options = List.of();
            }
            Category category = key.getCategory();
            return new WorldRuleDefinition(id(name), true, category.name().toLowerCase(Locale.ROOT), Handler.GAMERULE,
                    null, null, options, Set.of(Scope.SERVER), Set.of(Form.INSCRIBED),
                    settings.costs().getOrDefault(category, 300.0), parameter);
        }
    }
}
