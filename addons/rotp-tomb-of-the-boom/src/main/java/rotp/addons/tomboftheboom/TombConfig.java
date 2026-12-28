package rotp.addons.tomboftheboom;

import java.util.EnumMap;
import java.util.Map;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;
import rotp.addons.tomboftheboom.TombAbility.Move;

/** Server gameplay values. The core's Stand stats and progression stay in its own tuning system. */
public final class TombConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final Map<Move, DoubleValue> COSTS = new EnumMap<>(Move.class);
    private static final Map<Move, IntValue> COOLDOWNS = new EnumMap<>(Move.class);

    record Tier(DoubleValue pull, DoubleValue radius, DoubleValue lowHit, DoubleValue highHit,
                DoubleValue effective, DoubleValue range) {
        Tier(int level, double force, double metal, double low, double high, double full, double max) {
            this(labeled("tier" + level + ".pull", force), labeled("tier" + level + ".metalRadius", metal),
                    labeled("tier" + level + ".minDamage", low), labeled("tier" + level + ".maxDamage", high),
                    labeled("tier" + level + ".effectiveRange", full), labeled("tier" + level + ".maxRange", max));
        }
    }

    private static final Tier[] TIERS = {
            new Tier(0, 1.0, 6, 2, 4, 13, 20),
            new Tier(1, 1.35, 9, 3, 5, 15, 22),
            new Tier(2, 1.75, 12, 4, 6.5, 17, 25),
            new Tier(3, 2.25, 15, 5, 8, 19.5, 28)
    };

    private static final IntValue MARKS = BUILDER.defineInRange("magnetism.maxTargets", 4, 1, 4);
    static final DoubleValue PAIR_COST = value("magnetism.dryPairStaminaPerTick", 0.25);
    static final DoubleValue PAIR_POWER = value("magnetism.pullPerTick", 0.1);
    static final DoubleValue PAIR_BONUS = value("magnetism.bothMarkedBonus", 0.25);
    static final DoubleValue FORCE_CAP = value("magnetism.pairMultiplierCap", 2.5);
    static final DoubleValue ENTITY_SPEED = value("magnetism.maxEntitySpeed", 1.5);
    static final DoubleValue ARMOR_BONUS = value("magnetism.bonusPerArmorPiece", 0.1);
    static final DoubleValue ARMOR_CAP = value("magnetism.maxArmorBonus", 0.4);
    static final DoubleValue ARMOR_PULL = value("magnetism.armorAttraction", 0.15);
    static final DoubleValue METAL_SPEED = BUILDER.defineInRange("magnetism.maxMetalSpeed", 1.1, 0.01, Double.MAX_VALUE);
    static final DoubleValue BLOCK_WEIGHT = value("magnetism.blockWeight", 2);
    static final DoubleValue ITEM_ACCEL = value("magnetism.itemAcceleration", 0.18);
    static final DoubleValue SHOT_ACCEL = value("magnetism.projectileAcceleration", 0.6);
    static final DoubleValue SHOT_TURN = BUILDER.defineInRange("magnetism.projectileTurn", 0.8, 0.0, 1.0);
    static final DoubleValue GUIDANCE = value("magnetism.steering", 0.22);
    static final DoubleValue MIN_IMPACT = value("magnetism.minimumImpactSpeed", 0.12);
    static final IntValue IMPACT_INTERVAL = ticks("magnetism.itemHitInterval", 15);
    static final DoubleValue HEAVY = value("magnetism.heavyImpact", 6.0);
    static final IntValue BLEED_TICKS = ticks("magnetism.heavyImpactBleedingTicks", 60);
    static final DoubleValue PAIR_XP = value("magnetism.pairExperience", 0.001);
    static final IntValue COATING_LIMIT = BUILDER.defineInRange("field.maxCoatings", 3, 1, 3);
    static final DoubleValue COATING_RANGE = value("field.coatingRange", 20);
    static final DoubleValue COATING_COST = value("field.coatingStaminaPerTick", 0.2);
    static final DoubleValue GRIND_COST = value("field.grindStaminaPerTick", 0.4);
    static final DoubleValue SLASH_DAMAGE = value("claw.damage", 4);
    static final DoubleValue SLASH_RANGE = labeled("claw.range", 3.5);
    static final IntValue TOUCH_TICKS = ticks("claw.markTicks", 80);
    static final DoubleValue CHASE_RANGE = labeled("chase.range", 16);
    static final DoubleValue CHASE_SPEED = value("chase.speedMultiplier", 1.25);
    static final DoubleValue CATCH_RANGE = value("chase.contactRadius", 0.5);
    static final DoubleValue BLOOD_CATCH = value("chase.bloodContactBonus", 1.5);
    static final DoubleValue CATCH_DAMAGE = value("chase.catchDamage", 2);
    static final IntValue CHASE_TICKS = labeledTicks("chase.durationTicks", 120);
    static final DoubleValue DISGUISE_RANGE = value("controls.disguiseAimRange", 20);
    public static final ModConfigSpec SPEC;

    static {
        for (Move move : Move.values()) {
            if (move.cost > 0) COSTS.put(move, labeled("costs." + move.key, move.cost));
            if (move.cooldown > 0) COOLDOWNS.put(move, labeledTicks("cooldowns." + move.key, move.cooldown));
        }
        BloodConfig.define(BUILDER);
        IronConfig.define(BUILDER);
        VolleyConfig.define(BUILDER);
        ChainConfig.define(BUILDER);
        ArmorConfig.define(BUILDER);
        SPEC = BUILDER.build();
    }

    private static IntValue ticks(String key, int initial) {
        return BUILDER.defineInRange(key, initial, 0, Integer.MAX_VALUE);
    }

    private static DoubleValue value(String key, double initial) {
        return BUILDER.defineInRange(key, initial, 0.0, Double.MAX_VALUE);
    }

    // For a setting whose last name segment another setting shares: its label key is its whole path.
    private static IntValue labeledTicks(String key, int initial) {
        BUILDER.translation(TombOfTheBoomAddon.MOD_ID + ".configuration." + key);
        return ticks(key, initial);
    }

    private static DoubleValue labeled(String key, double initial) {
        BUILDER.translation(TombOfTheBoomAddon.MOD_ID + ".configuration." + key);
        return value(key, initial);
    }

    private TombConfig() {}

    static float cost(Move move) {
        return move.cost == 0 || !SPEC.isLoaded() ? move.cost : COSTS.get(move).get().floatValue();
    }

    static int cooldown(Move move) {
        return move.cooldown == 0 || !SPEC.isLoaded() ? move.cooldown : COOLDOWNS.get(move).get();
    }

    static Tier tier(int tier) { return TIERS[tier]; }
    public static int maxMarks() { return MARKS.get(); }
    public static double coatingRange() { return COATING_RANGE.get(); }
    public static double magnetRange() { return TIERS[0].range().get(); }
    public static double slashReach() { return SLASH_RANGE.get(); }
}
