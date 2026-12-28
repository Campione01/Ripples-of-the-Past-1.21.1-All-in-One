package rotp.addons.spin.config;

import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class ChollaConfig {
    public static BooleanValue ENABLED;
    public static IntValue ACTIVE_RADIUS;
    public static IntValue SCAN_TICKS;
    public static IntValue MAX_NEEDLES;
    public static IntValue VOLLEY;
    public static IntValue COOLDOWN;
    public static IntValue REGROW_TICKS;
    public static IntValue REGROW_COUNT;
    public static IntValue TELL;
    public static BooleanValue DUST;
    public static DoubleValue SPREAD;
    public static IntValue FAST;
    public static IntValue WALK;
    public static BooleanValue VIBRATION;
    public static IntValue VIBRATION_RANGE;
    public static BooleanValue SPIN;
    public static BooleanValue HAMON;
    public static BooleanValue DIRECT_HIT;
    public static BooleanValue PROJECTILE_HIT;
    public static DoubleValue SPEED;
    public static DoubleValue MIN_SPEED;
    public static IntValue INSECT;
    public static IntValue WIND;
    public static DoubleValue GUST_SPEED;
    public static IntValue BLAST;
    public static IntValue WIND_BURST;
    public static IntValue WILD_RANGE;
    public static BooleanValue SPIN_ENABLED;
    public static IntValue GROUND;
    public static IntValue FLYBY;
    public static IntValue PULSE;
    public static IntValue TARGET;
    public static DoubleValue CONE;
    public static BooleanValue DUMP;
    public static IntValue RESONANCE;
    public static IntValue MAX_BONUS;
    public static IntValue GOLD_COUNT;
    public static IntValue SUPER_RADIUS;
    public static BooleanValue SUPER_DUMP;
    public static BooleanValue NAILS;
    public static IntValue NAIL_RANGE;
    public static IntValue NAIL_TARGET;

    private ChollaConfig() {}

    static void define(Builder b) {
        b.push("cholla_cactus");
        ChollaWorldgenConfig.define(b);
        b.push("behavior");
        ENABLED = b.comment("Allow Cholla plants to respond to motion, Spin and wind.")
                .define("airflowEnabled", true);
        ACTIVE_RADIUS = b.comment("Distance from a non-spectating player in blocks within which Cholla senses and regrows. Zero suspends activity.")
                .defineInRange("activePlayerRadius", 48, 0, 256);
        SCAN_TICKS = b.comment("Ticks between shared ambient movement scans in an occupied area. Projectile impacts are immediate.")
                .defineInRange("scanIntervalTicks", 4, 1, 200);
        MAX_NEEDLES = b.comment("Needles stored by each plant. The four visible stages follow the remaining fraction.")
                .defineInRange("maxNeedles", 12, 1, 64);
        VOLLEY = b.comment("Needles in an ordinary burst. Zero suppresses ordinary bursts.")
                .defineInRange("needlesPerVolley", 3, 0, 64);
        COOLDOWN = b.comment("Minimum ticks after firing before the next reaction.")
                .defineInRange("fireCooldownTicks", 10, 0, 24000);
        REGROW_TICKS = b.comment("Active ticks per natural recharge. Zero stops natural regrowth.")
                .defineInRange("regrowStepTicks", 300, 0, 24000);
        REGROW_COUNT = b.comment("Needles restored per natural step. Zero stops natural regrowth.")
                .defineInRange("regrowNeedles", 3, 0, 64);
        TELL = b.comment("Ticks of swirling dust before a burst. Zero fires immediately.")
                .translation("rotp_spin.configuration.cholla_cactus.behavior.windupTicks")
                .defineInRange("windupTicks", 5, 0, 200);
        DUST = b.comment("Show the sand ring before firing. Spin changes the ring to green or gold.")
                .define("dustRingEnabled", true);
        SPREAD = b.comment("Angle in degrees between successive needles in a directed fan.")
                .defineInRange("volleySpreadDegrees", 7.0, 0.0, 180.0);
        FAST = b.comment("Range in blocks for sprinting, galloping, gliding and fast projectiles. Zero disables.")
                .defineInRange("fastAirflowRadius", 12, 0, 32);
        WALK = b.comment("Range in blocks for walking. Sneaking and wool suppress ordinary footfalls. Zero disables.")
                .defineInRange("walkRadius", 2, 0, 32);
        SPEED = b.comment("Horizontal speed in blocks per tick for fast motion. Flying projectiles use total speed.")
                .defineInRange("fastSpeedThreshold", 0.22, 0.05, 2.0);
        MIN_SPEED = b.comment("Minimum speed in blocks per tick for ordinary motion or buzzing.")
                .defineInRange("movementThreshold", 0.003, 0.0, 1.0);
        INSECT = b.comment("Distance in blocks for a moving bee, bat, endermite or silverfish to startle the plant. Zero disables.")
                .defineInRange("insectTriggerRadius", 4, 0, 32);
        WIND = b.comment("Range in blocks for breezes, passing wind charges and directional gusts. Zero disables.")
                .defineInRange("windRadius", 8, 0, 32);
        GUST_SPEED = b.comment("Horizontal velocity in blocks per tick for a strong external impulse to sweep downwind. Zero disables.")
                .defineInRange("gustSpeedThreshold", 0.8, 0.0, 10.0);
        BLAST = b.comment("Range in blocks for non-destructive explosions. Zero disables.")
                .defineInRange("explosionRadius", 10, 0, 48);
        WIND_BURST = b.comment("Needles per strong gust or wind charge impact.")
                .defineInRange("windBurstNeedles", 6, 0, 64);
        WILD_RANGE = b.comment("Nearest living target range in blocks after an insect or fast projectile passes.")
                .defineInRange("wildTargetRadius", 12, 0, 64);
        b.pop();
        b.push("triggers");
        VIBRATION = b.comment("React to game events such as footsteps, impacts and explosions.")
                .define("vibration", true);
        VIBRATION_RANGE = b.comment("Vibration range in blocks. Zero disables vibration sensing.")
                .defineInRange("vibrationRange", 2, 0, 16);
        SPIN = b.comment("Let Spin strikes and spinning projectiles guide a volley.")
                .translation("rotp_spin.configuration.cholla_cactus.triggers.spin")
                .define("spin", true);
        HAMON = b.comment("Let Hamon contact guide a volley.").define("hamon", true);
        DIRECT_HIT = b.comment("Fire at attackers and fast-moving bodies.").define("directHit", true);
        PROJECTILE_HIT = b.comment("React to projectiles touching the plant.").define("projectileHit", true);
        b.pop();
        b.push("spin");
        SPIN_ENABLED = b.comment("Let spinning steel balls and tagged nail projectiles guide needle bursts.")
                .define("spinTriggerEnabled", true);
        GROUND = b.comment("Range in blocks for a spinning impact or a ball turning on the ground. Zero disables.")
                .defineInRange("spinGroundVibrationRadius", 16, 0, 48);
        FLYBY = b.comment("Range in blocks for airborne steel balls. Zero disables flyby guidance.")
                .defineInRange("spinFlybyRadius", 8, 0, 48);
        PULSE = b.comment("Ticks between pulses from a ball spinning on the ground. Zero stops repeated pulses.")
                .defineInRange("spinGroundPulseIntervalTicks", 12, 0, 100);
        TARGET = b.comment("Range in blocks for finding a target around the spinning ball.")
                .defineInRange("spinTargetRadius", 16, 0, 100);
        CONE = b.comment("Full width of the forward target cone, in degrees. Also used for directional gusts.")
                .defineInRange("spinConeDegrees", 60.0, 0.0, 360.0);
        DUMP = b.comment("Empty the whole plant when a spinning ball crosses its crown.")
                .define("spinDirectHitFullDump", true);
        RESONANCE = b.comment("Extra ground reach in blocks for each resonance source. Zero disables the bonus.")
                .defineInRange("spinResonanceRadiusPerSource", 2, 0, 8);
        MAX_BONUS = b.comment("Maximum total bonus to ground reach in blocks.")
                .defineInRange("spinResonanceRadiusCap", 6, 0, 48);
        GOLD_COUNT = b.comment("Needles per calibrated Golden Spin or golden nail volley.")
                .defineInRange("spinGoldenVolleyNeedles", 6, 0, 64);
        SUPER_RADIUS = b.comment("Whole-patch Super Spin reach in blocks. Zero disables the surge.")
                .defineInRange("spinSuperSpinRadius", 20, 0, 100);
        SUPER_DUMP = b.comment("Empty each affected plant during Super Spin.")
                .define("spinSuperSpinFullDump", true);
        NAILS = b.comment("Respond to moving entities tagged rotp_spin_nail or rotp_golden_spin.")
                .define("tuskCompatEnabled", true);
        NAIL_RANGE = b.comment("Wake radius in blocks for tagged spinning nails and moving wormholes. Zero disables.")
                .defineInRange("nailTriggerRadius", 6, 0, 48);
        NAIL_TARGET = b.comment("Target search range in blocks for a spinning nail wake.")
                .defineInRange("nailTargetRadius", 14, 0, 100);
        ChollaLessonConfig.define(b);
        b.pop();
        b.push("harvest");
        ChollaHarvestConfig.define(b);
        b.pop();
        b.push("needle");
        ChollaNeedleConfig.define(b);
        b.pop();
        ChollaThrowConfig.define(b);
        b.pop();
    }
}
