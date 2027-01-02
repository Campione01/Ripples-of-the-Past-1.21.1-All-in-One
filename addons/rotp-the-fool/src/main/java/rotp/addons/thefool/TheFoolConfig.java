package rotp.addons.thefool;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

/** The donor's COMMON config, its sections, keys, defaults and ranges unchanged (rotp_the_fool-common.toml). */
public final class TheFoolConfig {
    public static final ModConfigSpec SPEC;
    public static final TheFoolConfig COMMON;

    public final IntValue unitsPerBlock;
    public final IntValue reservoirMax;
    public final IntValue worldRadius;
    public final BooleanValue creativeFree;
    public final BooleanValue useWorldSand;
    public final IntValue worldScanIntervalTicks;
    public final BooleanValue keepReservoirOnDeath;
    public final IntValue costSummon;
    public final IntValue costPunch;
    public final IntValue costBarrageHit;
    public final IntValue costBlockTick;
    public final IntValue costHeavyPunch;
    public final IntValue costBullet;
    public final IntValue costWall;
    public final IntValue costPrison;
    public final IntValue costGlideTick;
    public final IntValue costAnimalClone;
    public final IntValue costPlayerClone;
    public final IntValue costSpike;
    public final IntValue costSpikeField;
    public final IntValue costArmorTick;
    public final IntValue armorSandPer2Hp;
    public final DoubleValue bulletDamage;
    public final IntValue bulletRangeBlocks;
    public final IntValue barrageBulletsLv3;
    public final IntValue barrageBulletsLv4;
    public final IntValue barrageBulletsLv5;
    public final IntValue wallWidth;
    public final IntValue wallHeight;
    public final IntValue wallDurationTicks;
    public final IntValue maxConstructBlocksPerWorld;
    public final IntValue prisonDurationTicks;
    public final DoubleValue prisonBreakDamage;
    public final DoubleValue spikeRange;
    public final DoubleValue spikeDamage;
    public final DoubleValue spikeFieldRadius;
    public final IntValue cloneLifetimeTicks;
    public final IntValue cloneMax;
    public final DoubleValue cloneHealth;
    public final DoubleValue cloneDamageMin;
    public final DoubleValue cloneDamageMax;
    public final DoubleValue armorReduction;
    public final DoubleValue armorReductionImproved;
    public final DoubleValue armorKnockbackResist;
    public final DoubleValue armorKnockbackResistImproved;
    public final IntValue armorMaxTicks;
    public final DoubleValue glideFallSpeed;
    public final DoubleValue glideFallSpeedImproved;
    public final DoubleValue glideSpeed;
    public final DoubleValue glideSpeedImproved;

    private TheFoolConfig(ModConfigSpec.Builder b) {
        b.push("sand");
        unitsPerBlock = b.comment("Sand units given by one Sand / Red Sand block").defineInRange("unitsPerBlock", 100, 1, 10000);
        reservoirMax = b.comment("Capacity shown on the HUD and the hard cap of the internal reservoir")
                .defineInRange("reservoirMax", 100, 100, 100000);
        worldRadius = b.comment("Radius (blocks) in which sand blocks of the world can be used").defineInRange("worldRadius", 8, 1, 16);
        useWorldSand = b.comment("Allow using sand blocks around the owner (they really disappear)").define("useWorldSand", true);
        creativeFree = b.comment("Creative players use abilities without spending sand").define("creativeFree", true);
        worldScanIntervalTicks = b.comment("How often (ticks) the server re-scans the surroundings for the HUD / upkeep")
                .defineInRange("worldScanIntervalTicks", 20, 5, 200);
        keepReservoirOnDeath = b.comment("The sand stored in the internal reservoir survives the death of the owner")
                .define("keepReservoirOnDeath", true);
        b.pop();
        b.push("costs");
        costSummon = b.defineInRange("summon", 50, 0, 100000);
        costPunch = b.defineInRange("punch", 2, 0, 100000);
        costBarrageHit = b.comment("per hit").defineInRange("barrageHit", 2, 0, 100000);
        costBlockTick = b.comment("per tick while blocking").defineInRange("blockPerTick", 2, 0, 100000);
        costHeavyPunch = b.defineInRange("heavyPunch", 20, 0, 100000);
        costBullet = b.comment("per bullet (also each bullet of the barrage)").defineInRange("bullet", 10, 0, 100000);
        costWall = b.defineInRange("wall", 200, 0, 100000);
        costPrison = b.defineInRange("prison", 300, 0, 100000);
        costGlideTick = b.comment("per tick while gliding").defineInRange("glidePerTick", 2, 0, 100000);
        costAnimalClone = b.defineInRange("animalClone", 150, 0, 100000);
        costPlayerClone = b.defineInRange("playerClone", 300, 0, 100000);
        costSpike = b.defineInRange("spike", 150, 0, 100000);
        costSpikeField = b.defineInRange("spikeField", 300, 0, 100000);
        costArmorTick = b.comment("per tick while the armor is active").defineInRange("armorPerTick", 5, 0, 100000);
        armorSandPer2Hp = b.comment("extra sand per 2 HP of damage absorbed by the armor").defineInRange("armorSandPer2Hp", 10, 0, 100000);
        b.pop();
        b.push("abilities");
        bulletDamage = b.defineInRange("bulletDamage", 4.0, 0.0, 1000.0);
        bulletRangeBlocks = b.defineInRange("bulletRangeBlocks", 20, 2, 100);
        barrageBulletsLv3 = b.comment("bullets of the Bullet Barrage at the first level it is available")
                .defineInRange("barrageBulletsLv3", 5, 1, 64);
        barrageBulletsLv4 = b.defineInRange("barrageBulletsLv4", 8, 1, 64);
        barrageBulletsLv5 = b.defineInRange("barrageBulletsLv5", 12, 1, 64);
        wallWidth = b.defineInRange("wallWidth", 5, 1, 15);
        wallHeight = b.defineInRange("wallHeight", 3, 1, 10);
        wallDurationTicks = b.defineInRange("wallDurationTicks", 200, 20, 6000);
        maxConstructBlocksPerWorld = b.comment("Safety limit of temporary sand blocks per dimension")
                .defineInRange("maxConstructBlocksPerWorld", 4096, 64, 100000);
        prisonDurationTicks = b.defineInRange("prisonDurationTicks", 100, 20, 1200);
        prisonBreakDamage = b.comment("A single hit of another Stand with at least this damage breaks the prison")
                .defineInRange("prisonBreakDamage", 10.0, 1.0, 1000.0);
        spikeRange = b.defineInRange("spikeRange", 15.0, 2.0, 64.0);
        spikeDamage = b.defineInRange("spikeDamage", 8.0, 0.0, 1000.0);
        spikeFieldRadius = b.defineInRange("spikeFieldRadius", 4.0, 1.0, 12.0);
        cloneLifetimeTicks = b.defineInRange("cloneLifetimeTicks", 600, 20, 12000);
        cloneMax = b.defineInRange("cloneMax", 3, 1, 12);
        cloneHealth = b.defineInRange("cloneHealth", 10.0, 1.0, 200.0);
        cloneDamageMin = b.defineInRange("cloneDamageMin", 2.0, 0.0, 100.0);
        cloneDamageMax = b.defineInRange("cloneDamageMax", 4.0, 0.0, 100.0);
        armorReduction = b.defineInRange("armorReduction", 0.3, 0.0, 0.95);
        armorReductionImproved = b.defineInRange("armorReductionImproved", 0.4, 0.0, 0.95);
        armorKnockbackResist = b.defineInRange("armorKnockbackResist", 0.5, 0.0, 1.0);
        armorKnockbackResistImproved = b.defineInRange("armorKnockbackResistImproved", 0.7, 0.0, 1.0);
        armorMaxTicks = b.defineInRange("armorMaxTicks", 400, 20, 6000);
        glideFallSpeed = b.comment("Maximum falling speed (blocks/tick) while gliding").defineInRange("glideFallSpeed", 0.12, 0.01, 0.5);
        glideFallSpeedImproved = b.defineInRange("glideFallSpeedImproved", 0.08, 0.01, 0.5);
        glideSpeed = b.comment("Horizontal gliding speed (blocks/tick)").defineInRange("glideSpeed", 0.55, 0.1, 1.5);
        glideSpeedImproved = b.defineInRange("glideSpeedImproved", 0.75, 0.1, 1.5);
        b.pop();
    }

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        COMMON = new TheFoolConfig(builder);
        SPEC = builder.build();
    }

    /** The fastest fall of whoever glides, in blocks per tick. */
    public double glideFall(boolean improved) {
        return (improved ? glideFallSpeedImproved : glideFallSpeed).get();
    }

    public static int i(IntValue value) {
        return value.get();
    }

    public static double d(DoubleValue value) {
        return value.get();
    }
}
