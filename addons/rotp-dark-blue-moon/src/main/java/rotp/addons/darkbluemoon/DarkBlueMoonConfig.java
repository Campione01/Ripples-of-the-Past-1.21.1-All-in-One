package rotp.addons.darkbluemoon;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

/** 1.16 DarkBlueMoonConfig: the same keys, translation keys, defaults and ranges, registered as SERVER; the comments say what each does. */
public final class DarkBlueMoonConfig {
    public static final String FILE_NAME = "darkbluemoon-server.toml";

    public static final ModConfigSpec SPEC;
    public static final DoubleValue CHOP_WATER_DAMAGE;
    public static final DoubleValue CHOP_LAND_DAMAGE;
    public static final DoubleValue CHOP_WATER_RADIUS;
    public static final DoubleValue CHOP_LAND_RADIUS;
    public static final DoubleValue CHOP_WATER_KNOCKBACK;
    public static final DoubleValue CHOP_LAND_KNOCKBACK;
    public static final BooleanValue CHOP_BREAK_BLOCKS;
    public static final IntValue CHOP_BREAK_BLOCK_RADIUS;
    public static final DoubleValue CHOP_BLOCK_BREAK_DOT;
    public static final IntValue CHOP_BLOCK_BREAK_MAX_Y;
    public static final BooleanValue CHOP_BREAK_HARD_BLOCKS;
    public static final IntValue CHOP_DAMAGE_DELAY_TICKS;
    public static final IntValue BARNACLE_BIND_DURATION;
    public static final IntValue BARNACLE_TRAP_DURATION;
    public static final DoubleValue BARNACLE_BIND_RADIUS;
    public static final IntValue BARNACLE_MAX_COUNT;
    public static final IntValue SCALE_SHOT_COUNT;
    public static final DoubleValue SCALE_SHOT_WATER_DAMAGE;
    public static final DoubleValue SCALE_SHOT_LAND_DAMAGE;
    public static final IntValue SCALE_SHOT_WATER_LIFESPAN;
    public static final IntValue SCALE_SHOT_LAND_LIFESPAN;
    public static final IntValue SCALE_SHOT_MAX_AMMO;
    public static final IntValue SCALE_SHOT_REGEN_INTERVAL;
    public static final IntValue SCALE_SHOT_REGEN_AMOUNT;
    public static final IntValue WHIRLPOOL_CHARGE_TIME;
    public static final IntValue WHIRLPOOL_LIFESPAN;
    public static final DoubleValue WHIRLPOOL_RADIUS;
    public static final DoubleValue WHIRLPOOL_PULL_SPEED;
    public static final DoubleValue WHIRLPOOL_MIN_DAMAGE;
    public static final DoubleValue WHIRLPOOL_MAX_DAMAGE;
    public static final IntValue WHIRLPOOL_WATER_CHECK_RADIUS;
    public static final IntValue WHIRLPOOL_REQUIRED_WATER;
    public static final IntValue BARNACLE_MIN_COST;
    public static final IntValue BARNACLE_MAX_COST;
    public static final IntValue BARNACLE_NECKLACE_COST_DIVISOR;

    private static final String KEY = "darkbluemoon.configuration.darkbluemoon.";

    static {
        Builder builder = new Builder();
        builder.comment("Dark Blue Moon Stand Settings").push("darkbluemoon");
        CHOP_WATER_DAMAGE = builder.comment("Damage of Chop while you are in water.")
                .translation(KEY + "chopWaterDamage")
                .defineInRange("chopWaterDamage", 30.0, 0.0, 1000.0);
        CHOP_LAND_DAMAGE = builder.comment("Damage of Chop while you are on land.")
                .translation(KEY + "chopLandDamage")
                .defineInRange("chopLandDamage", 10.0, 0.0, 1000.0);
        CHOP_WATER_RADIUS = builder.comment("How far Chop reaches in water, in blocks.")
                .translation(KEY + "chopWaterRadius")
                .defineInRange("chopWaterRadius", 3.0, 0.0, 32.0);
        CHOP_LAND_RADIUS = builder.comment("How far Chop reaches on land, in blocks.")
                .translation(KEY + "chopLandRadius")
                .defineInRange("chopLandRadius", 1.5, 0.0, 32.0);
        CHOP_WATER_KNOCKBACK = builder.comment("How hard Chop knocks targets back in water.")
                .translation(KEY + "chopWaterKnockback")
                .defineInRange("chopWaterKnockback", 2.5, 0.0, 32.0);
        CHOP_LAND_KNOCKBACK = builder.comment("How hard Chop knocks targets back on land.")
                .translation(KEY + "chopLandKnockback")
                .defineInRange("chopLandKnockback", 0.5, 0.0, 32.0);
        CHOP_BREAK_BLOCKS = builder.comment("Chop can break the blocks in front of the Stand.")
                .translation(KEY + "chopBreakBlocks")
                .define("chopBreakBlocks", true);
        CHOP_BREAK_BLOCK_RADIUS = builder.comment("How far around the Stand Chop breaks blocks, in blocks.")
                .translation(KEY + "chopBreakBlockRadius")
                .defineInRange("chopBreakBlockRadius", 2, 0, 32);
        CHOP_BLOCK_BREAK_DOT = builder.comment("How narrow the cone ahead is in which Chop breaks blocks.")
                .translation(KEY + "chopBlockBreakDot")
                .defineInRange("chopBlockBreakDot", 0.3, -1.0, 1.0);
        CHOP_BLOCK_BREAK_MAX_Y = builder.comment("How many blocks up and down Chop breaks blocks.")
                .translation(KEY + "chopBlockBreakMaxY")
                .defineInRange("chopBlockBreakMaxY", 1, -16, 16);
        CHOP_BREAK_HARD_BLOCKS = builder.comment("Chop also breaks blocks that are normally unbreakable.")
                .translation(KEY + "chopBreakHardBlocks")
                .define("chopBreakHardBlocks", false);
        CHOP_DAMAGE_DELAY_TICKS = builder.comment("How long after the swing Chop's damage lands, in ticks.")
                .translation(KEY + "chopDamageDelayTicks")
                .defineInRange("chopDamageDelayTicks", 10, 0, 200);
        BARNACLE_BIND_DURATION = builder.comment("How long a barnacle bind holds, in ticks.")
                .translation(KEY + "barnacleBindDuration")
                .defineInRange("barnacleBindDuration", 200, 0, 20000);
        BARNACLE_TRAP_DURATION = builder.comment("How long a barnacle trap lasts, in ticks.")
                .translation(KEY + "barnacleTrapDuration")
                .defineInRange("barnacleTrapDuration", 1200, 0, 20000);
        BARNACLE_BIND_RADIUS = builder.comment("How far ahead a barnacle bind finds a target, in blocks.")
                .translation(KEY + "barnacleBindRadius")
                .defineInRange("barnacleBindRadius", 3.0, 0.0, 32.0);
        BARNACLE_MAX_COUNT = builder.comment("Most barnacles that can cling to one bound target.")
                .translation(KEY + "barnacleMaxCount")
                .defineInRange("barnacleMaxCount", 50, 0, 500);
        SCALE_SHOT_COUNT = builder.comment("How many scales one use fires.")
                .translation(KEY + "scaleShotCount")
                .defineInRange("scaleShotCount", 5, 1, 100);
        SCALE_SHOT_WATER_DAMAGE = builder.comment("Damage of each scale fired in water.")
                .translation(KEY + "scaleShotWaterDamage")
                .defineInRange("scaleShotWaterDamage", 5.0, 0.0, 1000.0);
        SCALE_SHOT_LAND_DAMAGE = builder.comment("Damage of each scale fired on land.")
                .translation(KEY + "scaleShotLandDamage")
                .defineInRange("scaleShotLandDamage", 2.0, 0.0, 1000.0);
        SCALE_SHOT_WATER_LIFESPAN = builder.comment("How long a scale fired in water lasts, in ticks.")
                .translation(KEY + "scaleShotWaterLifespan")
                .defineInRange("scaleShotWaterLifespan", 100, 0, 20000);
        SCALE_SHOT_LAND_LIFESPAN = builder.comment("How long a scale fired on land lasts, in ticks.")
                .translation(KEY + "scaleShotLandLifespan")
                .defineInRange("scaleShotLandLifespan", 20, 0, 20000);
        SCALE_SHOT_MAX_AMMO = builder.comment("Most scales you can hold at once.")
                .translation(KEY + "scaleShotMaxAmmo")
                .defineInRange("scaleShotMaxAmmo", 20, 1, 10000);
        SCALE_SHOT_REGEN_INTERVAL = builder.comment("How often scales come back, in ticks.")
                .translation(KEY + "scaleShotRegenInterval")
                .defineInRange("scaleShotRegenInterval", 100, 1, 20000);
        SCALE_SHOT_REGEN_AMOUNT = builder.comment("How many scales come back each time.")
                .translation(KEY + "scaleShotRegenAmount")
                .defineInRange("scaleShotRegenAmount", 5, 1, 1000);
        WHIRLPOOL_CHARGE_TIME = builder.comment("How long the whirlpool gathers before it pulls, in ticks.")
                .translation(KEY + "whirlpoolChargeTime")
                .defineInRange("whirlpoolChargeTime", 200, 0, 20000);
        WHIRLPOOL_LIFESPAN = builder.comment("How long a whirlpool lasts, in ticks.")
                .translation(KEY + "whirlpoolLifespan")
                .defineInRange("whirlpoolLifespan", 1000, 1, 100000);
        WHIRLPOOL_RADIUS = builder.comment("How far a whirlpool reaches, in blocks.")
                .translation(KEY + "whirlpoolRadius")
                .defineInRange("whirlpoolRadius", 10.0, 0.0, 128.0);
        WHIRLPOOL_PULL_SPEED = builder.comment("Speed toward the centre added to each creature every tick, in blocks per tick.")
                .translation(KEY + "whirlpoolPullSpeed")
                .defineInRange("whirlpoolPullSpeed", 0.4, 0.0, 16.0);
        WHIRLPOOL_MIN_DAMAGE = builder.comment("The least damage a whirlpool deals.")
                .translation(KEY + "whirlpoolMinDamage")
                .defineInRange("whirlpoolMinDamage", 1.0, 0.0, 1000.0);
        WHIRLPOOL_MAX_DAMAGE = builder.comment("The most damage a whirlpool deals.")
                .translation(KEY + "whirlpoolMaxDamage")
                .defineInRange("whirlpoolMaxDamage", 5.0, 0.0, 1000.0);
        WHIRLPOOL_WATER_CHECK_RADIUS = builder.comment("How far around you a whirlpool looks for water, in blocks.")
                .translation(KEY + "whirlpoolWaterCheckRadius")
                .defineInRange("whirlpoolWaterCheckRadius", 10, 1, 128);
        WHIRLPOOL_REQUIRED_WATER = builder.comment("How many water blocks a whirlpool needs around you.")
                .translation(KEY + "whirlpoolRequiredWater")
                .defineInRange("whirlpoolRequiredWater", 200, 0, 100000);
        BARNACLE_MIN_COST = builder.comment("Fewest barnacles one skill costs on land.")
                .translation(KEY + "barnacleMinCost")
                .defineInRange("barnacleMinCost", 15, 0, 10000);
        BARNACLE_MAX_COST = builder.comment("Most barnacles one skill costs on land.")
                .translation(KEY + "barnacleMaxCost")
                .defineInRange("barnacleMaxCost", 20, 0, 10000);
        BARNACLE_NECKLACE_COST_DIVISOR = builder.comment("The barnacle cost is divided by this while you wear a Barnacle Necklace.")
                .translation(KEY + "barnacleNecklaceCostDivisor")
                .defineInRange("barnacleNecklaceCostDivisor", 3, 1, 100);
        builder.pop();
        SPEC = builder.build();
    }

    private DarkBlueMoonConfig() {}

    /**
     * A SERVER config is only loaded while a world runs (a client gets it on login), but a client's HUD asks the
     * conditions before that too; there the default is read.
     */
    public static <T> T get(ConfigValue<T> value) {
        try {
            return value.get();
        }
        catch (IllegalStateException notLoaded) {
            return value.getDefault();
        }
    }

    public static int getInt(IntValue value) {
        return get(value);
    }

    public static double getDouble(DoubleValue value) {
        return get(value);
    }

    public static boolean getBool(BooleanValue value) {
        return get(value);
    }
}
