package rotp.addons.twoh.overwrite;

import java.util.Set;

import org.slf4j.Logger;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;

/** Numbers shared by the server and the price preview. Config multipliers are supplied by the caller. */
public record OverwriteTuning(
        Living living, Block block, Erase erase, Form form, Item item, Vital vital, Restore restore,
        Negation negation, World world, Scarcity scarcity, Income income, Revive revive, BlackHole blackHole,
        int overHeavenChargeTicks
) {
    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Fields of earlier versions, which a data pack may still carry. */
    private static final Set<String> RETIRED = Set.of("charge", "world_charge", "world.realm_charge_ticks",
            "income.reduced_factor", "vital.revive_base");

    public static final OverwriteTuning DEFAULT = new OverwriteTuning(
            new Living(8, 6, 4, 2, 1.5, 1, 1, 20, 0.5, 2),
            new Block(0.5, 4, 0.5, 13, 1.25),
            new Erase(90, 30, 0.25, 0.75, 4, 10, 5),
            new Form(4, 1, 1.5, 2, 2, 3, 1),
            new Item(1, 1.5, 2.5, 4, 5, 0.02, 250, 20, 8, 20, 2),
            new Vital(5),
            new Restore(0, 0),
            new Negation(10, 50, 8, 2, 5, 1, 10, 2, 1.5),
            new World(0.25, 1, 4, 16, 40, 2, 10, 0.2, 600),
            new Scarcity(1, 1000, 12, 2, 300, 4, 4, 500, 1, 2, 4, 8, 5, 11, 200, 100, 3, 5, 20, 4, 25, 10, 3, 0.5, 32),
            new Income(1, 16, 24, 0, 20, 40, 40, 100, 0.25, 1.5),
            new Revive(0.5, 262144, 6000),
            new BlackHole(0.02, 0.16, 2, 0.5, 0.25, 1, 1, 2, Integer.MAX_VALUE, 6, 6, 5, 30, 1.2),
            60);

    public static OverwriteTuning fromJson(JsonObject overrides) {
        JsonObject values = DEFAULT.toJson();
        applyOverrides(values, overrides, "");
        OverwriteTuning tuning = GSON.fromJson(values, OverwriteTuning.class);
        tuning.validate();
        return tuning;
    }

    public JsonObject toJson() {
        return GSON.toJsonTree(this).getAsJsonObject();
    }

    private static void applyOverrides(JsonObject values, JsonObject overrides, String path) {
        for (var entry : overrides.entrySet()) {
            String field = path + entry.getKey();
            JsonElement value = entry.getValue();
            JsonElement expected = values.get(entry.getKey());
            if (expected == null && RETIRED.contains(field)) {
                LOGGER.warn("Overwrite tuning field {} is not used any more and was ignored", field);
                continue;
            }
            if (expected == null) {
                throw new IllegalArgumentException("Unknown tuning field " + field);
            }
            if (expected.isJsonObject() && value.isJsonObject()) {
                applyOverrides(expected.getAsJsonObject(), value.getAsJsonObject(), field + ".");
                continue;
            }
            if (!expected.isJsonPrimitive() || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException("Invalid tuning value for " + field);
            }
            JsonPrimitive number = value.getAsJsonPrimitive();
            double numericValue = number.getAsDouble();
            if (!Double.isFinite(numericValue) || numericValue < 0) {
                throw new IllegalArgumentException("Expected a nonnegative finite number for " + field);
            }
            Number expectedNumber = expected.getAsNumber();
            try {
                if (expectedNumber instanceof Integer) {
                    number.getAsBigDecimal().intValueExact();
                }
                else if (expectedNumber instanceof Long) {
                    number.getAsBigDecimal().longValueExact();
                }
            }
            catch (ArithmeticException ex) {
                throw new IllegalArgumentException("Expected a whole number in range for " + field, ex);
            }
            values.add(entry.getKey(), value);
        }
    }

    private void validate() {
        positive("living.mass_reference", living.massReference);
        range("living.mass", living.massMin, living.massMax);
        positive("block.hardness_divisor", block.hardnessDivisor);
        range("block.hardness", block.hardnessMin, block.hardnessMax);
        positive("negation.field_radius_reference", negation.fieldRadiusReference);
        positive("world.universe_divisor", world.universeDivisor);
        positive("world.seconds_divisor", world.secondsDivisor);
        range("scarcity", scarcity.minimum, scarcity.maximum);
        range("scarcity.ore", scarcity.oreMin, scarcity.oreMax);
        range("scarcity.loot", scarcity.lootMin, scarcity.lootMax);
        positive("scarcity.hardness_divisor", scarcity.hardnessDivisor);
        positive("scarcity.entity_health_reference", scarcity.entityHealthReference);
        positive("scarcity.recipe_passes", scarcity.recipePasses);
        positive("income.health_reference", income.healthReference);
        positive("income.armor_divisor", income.armorDivisor);
        positive("income.attack_divisor", income.attackDivisor);
        positive("income.stand_power_divisor", income.standPowerDivisor);
        positive("over_heaven_charge_ticks", overHeavenChargeTicks);
        positive("revive.snapshot_max_bytes", revive.snapshotMaxBytes);
        positive("revive.snapshot_refresh_ticks", revive.snapshotRefreshTicks);
        if (revive.minHealthFraction <= 0 || revive.minHealthFraction > 1) {
            throw new IllegalArgumentException("Expected revive.min_health_fraction in (0, 1]");
        }
    }

    private static void positive(String field, double value) {
        if (value <= 0) {
            throw new IllegalArgumentException("Expected a positive value for " + field);
        }
    }

    private static void range(String field, double min, double max) {
        if (min > max) {
            throw new IllegalArgumentException("Minimum exceeds maximum for " + field);
        }
    }

    public record Living(
            double boss, double standUser, double player, double humanoid, double monster, double other,
            double beneficial, double massReference, double massMin, double massMax
    ) {}

    public record Block(
            double hardnessBase, double hardnessDivisor, double hardnessMin, double hardnessMax,
            double multiBlockFactor
    ) {}

    public record Erase(
            double livingBase, double ordinaryLivingBase, double healthBase, double healthScale, double blockBase, double entityBase,
            double itemBase
    ) {}

    public record Form(
            double base, double sameKind, double matterItem, double voidOther, double objectOther,
            double lifeOther, double minResultFactor
    ) {}

    public record Item(
            double common, double uncommon, double rare, double epic, double repairBase,
            double repairPerDurability, double unbreakable, double uncurse, double enchantBase,
            double enchantRemove, double enchantExponent
    ) {}

    public record Vital(
            double restoreFullExtra
    ) {}

    public record Restore(
            double ownFactor, long ownMinimum
    ) {}

    public record Negation(
            double self, double fieldBase, double fieldRadiusReference, double fieldExponent,
            double attacksOpening, double attacksPerSecond, double attackBase, double attackPerDamage,
            double standAttackerFactor
    ) {}

    public record World(
            double radius16, double radius32, double radius64, double radius128, double dimension,
            double universeDivisor, double inscribed, double opening, double secondsDivisor
    ) {}

    public record Scarcity(
            double minimum, double maximum, double oreConstant, double oreMin, double oreMax,
            double lootConstant, double lootMin, double lootMax, double intrinsicCommon,
            double intrinsicUncommon, double intrinsicRare, double intrinsicEpic, double hardnessDivisor,
            double hardnessMax, double unbreakableHardnessFactor, double unobtainableFactor,
            double missingItemValue, double objectValue, double entityHealthReference,
            double nonNaturalSpawnFactor, double entityBossFactor, double enchantWeightReference,
            double enchantTreasureFactor, double enchantCurseFactor, int recipePasses
    ) {}

    public record Income(
            long otherFloor, long humanoidFloor, long sinnerFloor, long constructFloor,
            double healthReference, double armorDivisor, double attackDivisor, double standPowerDivisor,
            double resolvePerLevel, double overwriteFactor
    ) {}

    public record Revive(
            double minHealthFraction, int snapshotMaxBytes, int snapshotRefreshTicks
    ) {}

    public record BlackHole(
            double pullBase, double pullScale, double pullExponent, double knockbackResistanceScale,
            double bossPullFactor, double maxPullSpeed, double swallowRadius, int blocksPerTick, int blockCap,
            double blockRadius, double maxHardness, double burstRadius, double burstDamage, double burstSpeed
    ) {}
}
