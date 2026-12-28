package rotp.addons.spin.config;

import java.util.Arrays;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public class SpinConfig {
    public static final ModConfigSpec SPEC;
    public static final DoubleValue ENERGY_MAX;
    public static final DoubleValue ENERGY_REGEN_PER_TICK;
    public static final DoubleValue LEAP_STRENGTH;
    public static final IntValue LEAP_COOLDOWN_TICKS;
    public static final DoubleValue LEAP_ENERGY_COST;
    public static final BooleanValue LEAP_IGNORE_SLOWNESS;
    public static final DoubleValue LEAP_FALL_REDUCTION;
    public static final IntValue BRACE_WINDUP_TICKS;
    public static final DoubleValue BRACE_ENERGY_PER_TICK;
    public static final DoubleValue BRACE_DAMAGE_REDUCTION;
    public static final DoubleValue BRACE_ENERGY_PER_DAMAGE;
    public static final DoubleValue BRACE_ATTACKER_KNOCKBACK;
    public static final BooleanValue BRACE_NO_KNOCKBACK;
    public static final IntValue BRACE_SLOWNESS_AMPLIFIER;
    public static final IntValue BRACE_COOLDOWN_TICKS;
    public static final DoubleValue STEER_ENERGY_PER_TICK;
    public static final DoubleValue STEER_TURN_RATE;
    public static final DoubleValue STEER_MIN_SPEED;
    public static final DoubleValue STEER_AIM_DISTANCE;
    public static final DoubleValue STEER_SEARCH_RANGE;
    public static final DoubleValue HIJACK_ENERGY_COST;
    public static final DoubleValue HIJACK_REACH;
    public static final IntValue HIJACK_STUN_TICKS;
    public static final IntValue HIJACK_COOLDOWN_TICKS;
    public static final BooleanValue HIJACK_FORCED_ACTION;
    public static final DoubleValue HIJACK_FORCED_RANGE;
    public static final BooleanValue HIJACK_DISARM_PLAYERS;
    public static final DoubleValue STRIKE_ENERGY_COST;
    public static final DoubleValue STRIKE_REACH;
    public static final DoubleValue STRIKE_DAMAGE;
    public static final DoubleValue STRIKE_KNOCKBACK;
    public static final DoubleValue STRIKE_LIFT;
    public static final IntValue STRIKE_COOLDOWN_TICKS;
    public static final DoubleValue STRIKE_CHIPPED_MULTIPLIER;
    public static final BooleanValue CHARGE_ENABLED;
    public static final IntValue CHARGE_MAX_TICKS;
    public static final DoubleValue CHARGE_MAX_VELOCITY_MULTIPLIER;
    public static final DoubleValue CHARGE_MAX_DAMAGE_MULTIPLIER;
    public static final DoubleValue CHARGE_ENERGY_PER_TICK;
    public static final IntValue CHARGE_SLOWNESS_AMPLIFIER;
    public static final DoubleValue CHARGE_CHIPPED_MAX;
    public static final IntValue CHARGE_COOLDOWN_TICKS;
    public static final DoubleValue ITEM_SPIN_ENERGY_COST;
    public static final DoubleValue ITEM_SPIN_DAMAGE;
    public static final DoubleValue ITEM_SPIN_VELOCITY;
    public static final IntValue ITEM_SPIN_COOLDOWN_TICKS;
    public static final DoubleValue BLOCK_SPIN_ENERGY_COST;
    public static final DoubleValue BLOCK_SPIN_DAMAGE;
    public static final DoubleValue BLOCK_SPIN_VELOCITY;
    public static final IntValue BLOCK_SPIN_COOLDOWN_TICKS;
    public static final DoubleValue BLOCK_SPIN_REACH;
    public static final BooleanValue LESSONS_ENABLED;
    public static final BooleanValue AUTO_CLAIM_MIGRATED_SKILLS;
    public static final BooleanValue CANON_SCAN_REQUIRES_RIGHT_EYE;
    public static final IntValue LESSON2_BALL_HITS;
    public static final IntValue LESSON3_HIJACKS;
    public static final IntValue LESSON4_GOLDEN_HITS;
    public static final IntValue LESSON5_GOLDEN_HITS;
    public static final DoubleValue GOLDEN_MULT_4;
    public static final DoubleValue GOLDEN_MULT_5;
    public static final DoubleValue GOLDEN_CHIPPED_RETENTION;
    public static final DoubleValue GOLDEN_HORSE_GALLOP_SPEED;
    public static final ConfigValue<List<? extends String>> GOLDEN_DEAD_CATEGORIES;
    public static final BooleanValue GOLDEN_SNOWFALL_CALIBRATES;
    public static final IntValue HAND_FRAME_HOLD_TICKS;
    public static final IntValue HAND_FRAME_DURATION_TICKS;
    public static final DoubleValue HAND_FRAME_ENERGY_PER_TICK;
    public static final IntValue HAND_FRAME_COOLDOWN_TICKS;
    public static final DoubleValue SUPER_SPIN_MULT;
    public static final IntValue SUPER_SPIN_GALLOP_TICKS;
    public static final IntValue SUPER_SPIN_GRACE_TICKS;
    public static final DoubleValue SUPER_SPIN_CRASH_STOP_FRACTION;
    public static final DoubleValue SUPER_SPIN_HORSE_MIN_HEALTH;
    public static final BooleanValue SUPER_SPIN_DETOUR_ENABLED;
    public static final DoubleValue SUPER_SPIN_DETOUR_RANGE;
    public static final IntValue SUPER_SPIN_DETOUR_DURATION_TICKS;
    public static final DoubleValue SUPER_SPIN_DETOUR_KICK_DAMAGE;
    public static final DoubleValue HEALING_ENERGY_PER_TICK;
    public static final IntValue HEALING_INTERVAL_TICKS;
    public static final DoubleValue HEALING_AMOUNT;
    public static final DoubleValue HEALING_TARGET_REACH;
    public static final BooleanValue HEALING_CURES_HARMFUL;
    public static final IntValue HEALING_XRAY_WATER_RADIUS;
    public static final DoubleValue HEALING_XRAY_AMOUNT_MULT;
    public static final DoubleValue BALL_SPIN_COST;
    public static final DoubleValue BALL_SPIN_DAMAGE;
    public static final DoubleValue BALL_PLAIN_DAMAGE;
    public static final DoubleValue BALL_SPIN_VELOCITY;
    public static final DoubleValue BALL_PLAIN_VELOCITY;
    public static final DoubleValue BALL_INACCURACY;
    public static final IntValue BALL_COOLDOWN_TICKS;
    public static final IntValue BALL_RETURN_AFTER_TICKS;
    public static final IntValue BALL_MAX_RETURN_TICKS;
    public static final DoubleValue BALL_RETURN_ACCELERATION;
    public static final DoubleValue BALL_DAMAGED_CHANCE_ON_BLOCK_HIT;
    public static final DoubleValue BALL_DAMAGED_MULTIPLIER;
    public static final IntValue BALL_RICOCHET_MAX_BOUNCES;
    public static final DoubleValue BALL_RICOCHET_SPEED_RETENTION;
    public static final DoubleValue BALL_RICOCHET_MIN_SPEED;
    public static final BooleanValue FRICTION_BARK_STRIPPING;
    public static final DoubleValue FRICTION_BARK_MIN_SPEED;
    public static final DoubleValue FRICTION_BARK_SPEED_RETENTION;
    public static final BooleanValue FRICTION_BULLET_CUTTING;
    public static final DoubleValue FRICTION_BULLET_MIN_SPEED;
    public static final IntValue FRICTION_BULLETS_PER_CUT;
    public static final IntValue FRICTION_BULLET_NUGGETS_PER_BLOCK;
    public static final DoubleValue FRICTION_BULLET_SPEED_RETENTION;
    public static final BooleanValue ROPE_ENABLED;
    public static final IntValue ROPE_MAX_TICKS;
    public static final DoubleValue ROPE_PULL_STRENGTH;
    public static final DoubleValue ROPE_MAX_SPEED;
    public static final DoubleValue ROPE_RELEASE_DISTANCE;
    public static final DoubleValue ROPE_MAX_LENGTH;
    public static final ConfigValue<String> BALL_REPAIR_MATERIAL;
    public static final IntValue BALL_REPAIR_LEVEL_COST;
    public static final IntValue HOLSTER_CAPACITY;
    public static final DoubleValue BALL_BREAKER_TOUCH_DAMAGE;
    public static final DoubleValue BALL_BREAKER_TOUCH_RANGE;
    public static final DoubleValue BALL_BREAKER_TOUCH_STAMINA;
    public static final IntValue BALL_BREAKER_SENESCENCE_DURATION;
    public static final IntValue BALL_BREAKER_SENESCENCE_INTERVAL;
    public static final DoubleValue BALL_BREAKER_SENESCENCE_DAMAGE;
    public static final DoubleValue BALL_BREAKER_SPIN_DAMAGE_MULT;
    public static final BooleanValue BALL_BREAKER_MANIFEST_ENABLED;
    public static final IntValue BALL_BREAKER_MANIFEST_MIN_LESSON;
    public static final BooleanValue BALL_BREAKER_MANIFEST_SUMMON;
    public static final DoubleValue BALL_BREAKER_CHIPPED_RETENTION;
    public static final IntValue BALL_BREAKER_MAX_STACKS;
    public static final DoubleValue BALL_BREAKER_STAND_STAMINA_DRAIN;
    public static final DoubleValue BALL_BREAKER_HEALTH_PER_STACK;
    public static final DoubleValue BALL_BREAKER_SPEED_PER_STACK;
    public static final DoubleValue BALL_BREAKER_ATTACK_PER_STACK;
    public static final BooleanValue BALL_BREAKER_AURA_ENABLED;
    public static final IntValue BALL_BREAKER_AURA_SPARKS;
    public static final DoubleValue BALL_BREAKER_AURA_RADIUS;
    public static final DoubleValue BALL_BREAKER_AURA_ARC_CHANCE;
    public static final IntValue BALL_BREAKER_AURA_ARC_SEGMENTS;
    public static final DoubleValue BALL_BREAKER_AURA_ARC_JITTER;
    public static final BooleanValue SQUEEZE_ENABLED;
    public static final IntValue SQUEEZE_MIN_LESSON;
    public static final DoubleValue SQUEEZE_LEG_HEIGHT;
    public static final DoubleValue SQUEEZE_HEAD_HEIGHT;
    public static final IntValue SQUEEZE_LIMB_TICKS;
    public static final IntValue SQUEEZE_LIMB_AMPLIFIER;
    public static final IntValue SQUEEZE_DRY_TICKS;
    public static final DoubleValue SQUEEZE_DRY_EXHAUSTION_PER_TICK;
    public static final DoubleValue SQUEEZE_WATER_MOB_BONUS_DAMAGE;
    public static final BooleanValue RESONANCE_ENABLED;
    public static final DoubleValue RESONANCE_RADIUS;
    public static final DoubleValue RESONANCE_DAMAGE_PER_SOURCE;
    public static final DoubleValue RESONANCE_MAX_MULTIPLIER;
    public static final IntValue RESONANCE_MAX_SOURCES;
    public static final IntValue RESONANCE_EXTRA_FLIGHT_TICKS_PER_SOURCE;
    public static final IntValue WRECKING_SATELLITES;
    public static final IntValue WRECKING_RELEASE_AFTER_TICKS;
    public static final DoubleValue WRECKING_SATELLITE_DAMAGE;
    public static final DoubleValue WRECKING_SATELLITE_SPEED;
    public static final DoubleValue WRECKING_SATELLITE_RANGE;
    public static final IntValue WRECKING_SATELLITE_LIFETIME;
    public static final DoubleValue WRECKING_SHOCKWAVE_RADIUS;
    public static final DoubleValue WRECKING_SHOCKWAVE_DAMAGE;
    public static final IntValue WRECKING_NEGLECT_DURATION;
    public static final BooleanValue WRECKING_NEGLECT_BLOCKS_RETARGET;
    public static final DoubleValue WRECKING_NEGLECT_VEER_DEGREES;
    public static final DoubleValue WRECKING_NEGLECT_VEIL_OPACITY;
    public static final DoubleValue WRECKING_NEGLECT_VEIL_FADE_WIDTH;
    public static final IntValue WRECKING_NEGLECT_VEIL_FADE_OUT_TICKS;
    public static final BooleanValue MASTER_NATURAL_SPAWN;
    public static final IntValue MASTER_SPAWN_WEIGHT;
    public static final DoubleValue MASTER_NATURAL_CHANCE;
    public static final DoubleValue MASTER_TEACHING_RANGE;
    public static final DoubleValue MASTER_HEALTH;
    public static final DoubleValue MASTER_MOVEMENT_SPEED;
    public static final DoubleValue MASTER_STROLL_SPEED;
    public static final DoubleValue MASTER_LOOK_RANGE;
    public static final ConfigValue<List<? extends String>> MASTER_BIOME_CATEGORIES;
    public static final DoubleValue MASTER_UNIQUE_RADIUS;
    public static final IntValue MASTER_MIN_LIGHT;
    public static final BooleanValue MASTER_VILLAGE_SPAWN;
    public static final ConfigValue<List<? extends String>> MASTER_VILLAGE_BIOME_CATEGORIES;
    public static final IntValue MASTER_VILLAGE_CHECK_INTERVAL;
    public static final DoubleValue MASTER_VILLAGE_SPAWN_CHANCE;
    public static final DoubleValue MASTER_VILLAGE_RADIUS;
    public static final IntValue MASTER_VILLAGE_SPAWN_SPREAD;
    public static final IntValue MASTER_VILLAGE_SPAWN_ATTEMPTS;
    public static final BooleanValue MASTER_SPAWN_WITH_HORSE;
    public static final DoubleValue MASTER_HORSE_OFFSET;
    public static final BooleanValue COMPAT_CURIOS_ENABLED;
    public static final BooleanValue SAIL_ENABLED;
    public static final DoubleValue SAIL_MIN_FALL_DISTANCE;
    public static final DoubleValue SAIL_MAX_FALL_SPEED;
    public static final DoubleValue SAIL_FORWARD_PUSH;
    public static final DoubleValue SAIL_MAX_HORIZONTAL_SPEED;
    public static final DoubleValue SAIL_COST_PER_TICK;
    public static final DoubleValue SAIL_START_ENERGY;
    public static final BooleanValue COMPAT_D4C_ENABLED;
    public static final BooleanValue COMPAT_TUSK_ENABLED;
    public static final IntValue COMPAT_TUSK_CHARGE_4;
    public static final IntValue COMPAT_TUSK_CHARGE_5;
    public static final BooleanValue COMPAT_TUSK_HERBS_ENABLED;
    public static final IntValue COMPAT_TUSK_HERB_DURATION;
    public static final IntValue COMPAT_TUSK_HERB_INTERVAL;
    public static final IntValue COMPAT_TUSK_HERB_MAX_STACK;
    public static final BooleanValue COMPAT_TUSK_INFINITE_ENABLED;
    public static final IntValue COMPAT_TUSK_INFINITE_LESSON;
    public static final BooleanValue COMPAT_TUSK_COUNTER_ENABLED;
    public static final BooleanValue COMPAT_TUSK_COUNTER_NEEDS_SUPER_SPIN;

    static {
        Builder b = new Builder();
        b.push("spin_energy");
        ENERGY_MAX = b.comment("Maximum Spin energy a player can hold.").defineInRange("max", 100.0, 1.0, 10000.0);
        ENERGY_REGEN_PER_TICK = b.comment("Spin energy restored per tick (20 ticks = 1 second).").defineInRange("regenPerTick", 0.25, 0.0, 1000.0);
        b.pop();
        b.push("spin_leap");
        LEAP_STRENGTH = b.comment("Lesson 1 \"If there is a will, do it\": strength of the Spin leap (Sneak + Jump on the ground). RotP's Hamon leap is 1.4.")
            .defineInRange("strength", 1.3, 0.0, 10.0);
        LEAP_COOLDOWN_TICKS = b.comment("Cooldown between Spin leaps, in ticks.")
            .translation("rotp_spin.configuration.spin_leap.cooldownTicks")
            .defineInRange("cooldownTicks", 30, 0, 1200);
        LEAP_ENERGY_COST = b.comment("Spin energy consumed by a leap.")
            .translation("rotp_spin.configuration.spin_leap.energyCost")
            .defineInRange("energyCost", 25.0, 0.0, 10000.0);
        LEAP_IGNORE_SLOWNESS = b.comment("The leap is driven by will, not by the legs: slowness does not weaken it (speed boosts still help).")
            .define("ignoreSlowness", true);
        LEAP_FALL_REDUCTION = b.comment(
                "Fall distance (blocks) forgiven to a Spin user. Replaces RotP's generic leap bonus (~19 blocks): Spin does not make the body superhuman."
            )
            .defineInRange("fallDistanceReduction", 0.0, 0.0, 256.0);
        b.pop();
        b.push("body_brace");
        BRACE_WINDUP_TICKS = b.comment(
                "Ability \"Spin Body Brace\" (hold, lesson 1): ticks of holding before the spinning body becomes rigid (Gyro withstood a bullet and a bomb blast, SBR ch. 22, 25, 54)."
            )
            .defineInRange("windupTicks", 5, 0, 200);
        BRACE_ENERGY_PER_TICK = b.comment("Spin energy consumed per tick while holding the stance.")
            .translation("rotp_spin.configuration.body_brace.energyPerTick")
            .defineInRange("energyPerTick", 0.4, 0.0, 1000.0);
        BRACE_DAMAGE_REDUCTION = b.comment(
                "Share of a kinetic blow (projectile, explosion, melee) the rigid body passes on. Capped at 0.95 in code: temporary toughness, not invulnerability."
            )
            .defineInRange("damageReduction", 0.7, 0.0, 0.95);
        BRACE_ENERGY_PER_DAMAGE = b.comment("Spin energy spent per absorbed damage point; with too little energy only part of the blow is absorbed.")
            .defineInRange("energyPerAbsorbedDamage", 4.0, 0.0, 1000.0);
        BRACE_ATTACKER_KNOCKBACK = b.comment(
                "Knockback strength a melee attacker receives: the energy of the blow is passed back (Wekapipo, ch. 54). 0 disables."
            )
            .defineInRange("attackerKnockback", 1.0, 0.0, 5.0);
        BRACE_NO_KNOCKBACK = b.comment("The rigid body is not knocked back while the stance is held (Gyro stood his ground against a bullet and a blast).")
            .define("noOwnKnockback", true);
        BRACE_SLOWNESS_AMPLIFIER = b.comment("Slowness amplifier while the body is rigid (-1 disables).")
            .translation("rotp_spin.configuration.body_brace.slownessAmplifier")
            .defineInRange("slownessAmplifier", 1, -1, 5);
        BRACE_COOLDOWN_TICKS = b.comment("Cooldown after releasing a completed stance, in ticks.")
            .translation("rotp_spin.configuration.body_brace.cooldownTicks")
            .defineInRange("cooldownTicks", 40, 0, 1200);
        b.pop();
        b.push("ball_steer");
        STEER_ENERGY_PER_TICK = b.comment("Ability \"Steel Ball Control\" (hold): Spin energy consumed per tick while steering a ball in flight.")
            .translation("rotp_spin.configuration.ball_steer.energyPerTick")
            .defineInRange("energyPerTick", 0.5, 0.0, 1000.0);
        STEER_TURN_RATE = b.comment("How sharply the ball turns towards the aim point each tick (0 = no turn, 1 = instant).")
            .defineInRange("turnRate", 0.25, 0.0, 1.0);
        STEER_MIN_SPEED = b.comment("A steered ball keeps at least this speed (blocks per tick), so its rotation does not fade while it is held.")
            .defineInRange("minSpeed", 1.2, 0.0, 10.0);
        STEER_AIM_DISTANCE = b.comment("The ball flies towards the point this many blocks ahead along the user's look.")
            .defineInRange("aimDistance", 32.0, 1.0, 256.0);
        STEER_SEARCH_RANGE = b.comment("Only the user's own spinning ball within this distance can be steered.").defineInRange("searchRange", 48.0, 1.0, 256.0);
        b.pop();
        b.push("muscle_hijack");
        HIJACK_ENERGY_COST = b.comment("Lesson 2 \"Use your muscles\": Spin energy consumed by sending rotation into a touched body.")
            .translation("rotp_spin.configuration.muscle_hijack.energyCost")
            .defineInRange("energyCost", 30.0, 0.0, 10000.0);
        HIJACK_REACH = b.comment("Maximum distance to the target (blocks): the technique needs a touch.")
            .translation("rotp_spin.configuration.muscle_hijack.reach")
            .defineInRange("reach", 3.0, 0.5, 16.0);
        HIJACK_STUN_TICKS = b.comment("How long the target's muscles stay seized (RotP stun), in ticks.").defineInRange("stunTicks", 60, 1, 1200);
        HIJACK_COOLDOWN_TICKS = b.comment("Cooldown of the technique, in ticks.")
            .translation("rotp_spin.configuration.muscle_hijack.cooldownTicks")
            .defineInRange("cooldownTicks", 100, 0, 6000);
        HIJACK_FORCED_ACTION = b.comment(
                "Before the muscles seize, the hijacked mob makes one forced move: a ranged mob shoots, a melee mob strikes the nearest other creature (never the Spin user)."
            )
            .define("forcedAction", true);
        HIJACK_FORCED_RANGE = b.comment("How far (blocks) from the hijacked mob a creature can be to become the target of its forced move.")
            .defineInRange("forcedActionRange", 6.0, 1.0, 32.0);
        HIJACK_DISARM_PLAYERS = b.comment("A hijacked player's hand opens: the main hand item is dropped.").define("disarmPlayers", true);
        b.pop();
        b.push("ball_strike");
        STRIKE_ENERGY_COST = b.comment(
                "Lesson 1: Spin energy consumed by striking a target point-blank with the spinning steel ball held in the hand (the ball stays in the hand)."
            )
            .translation("rotp_spin.configuration.ball_strike.energyCost")
            .defineInRange("energyCost", 20.0, 0.0, 10000.0);
        STRIKE_REACH = b.comment("Maximum distance to the target (blocks): the rotation is passed on by a touch.")
            .translation("rotp_spin.configuration.ball_strike.reach")
            .defineInRange("reach", 3.0, 0.5, 16.0);
        STRIKE_DAMAGE = b.comment("Damage of the strike.")
            .translation("rotp_spin.configuration.ball_strike.damage")
            .defineInRange("damage", 4.0, 0.0, 1000.0);
        STRIKE_KNOCKBACK = b.comment(
                "Knockback strength: the rotation's energy throws the touched body away from the user (vanilla knockback units, a sword hit is 0.4)."
            )
            .defineInRange("knockback", 2.0, 0.0, 20.0);
        STRIKE_LIFT = b.comment("The target is lifted to at least this vertical speed (blocks per tick); 0 = no lift.").defineInRange("lift", 0.35, 0.0, 5.0);
        STRIKE_COOLDOWN_TICKS = b.comment("Cooldown of the strike, in ticks.")
            .translation("rotp_spin.configuration.ball_strike.cooldownTicks")
            .defineInRange("cooldownTicks", 30, 0, 6000);
        STRIKE_CHIPPED_MULTIPLIER = b.comment("A chipped (imperfect) ball gives only this share of damage, knockback and lift.")
            .defineInRange("chippedMultiplier", 0.5, 0.0, 1.0);
        b.pop();
        b.push("ball_charge");
        CHARGE_ENABLED = b.comment(
                "Ability \"Spin Charge\" (hold, lesson 1): wind up the rotation of an ordinary steel ball in the hand, the ball is thrown on release (Spin raises a projectile's destructive power, SBR ch. 9). The Wrecking Ball cannot be charged."
            )
            .translation("rotp_spin.configuration.ball_charge.enabled")
            .define("enabled", true);
        CHARGE_MAX_TICKS = b.comment("Ticks of holding to reach the full charge.").defineInRange("maxChargeTicks", 40, 0, 1200);
        CHARGE_MAX_VELOCITY_MULTIPLIER = b.comment("Throw speed multiplier at full charge (spinning throw only; grows linearly with the charge).")
            .defineInRange("maxVelocityMultiplier", 1.5, 1.0, 3.0);
        CHARGE_MAX_DAMAGE_MULTIPLIER = b.comment("Base damage multiplier at full charge, on top of the speed gain (spinning throw only).")
            .defineInRange("maxDamageMultiplier", 1.6, 1.0, 5.0);
        CHARGE_ENERGY_PER_TICK = b.comment(
                "Spin energy consumed per tick of charging. The throw cost (steel_ball spin cost) stays reserved: the charge stops growing instead of using it."
            )
            .translation("rotp_spin.configuration.ball_charge.energyPerTick")
            .defineInRange("energyPerTick", 1.0, 0.0, 1000.0);
        CHARGE_SLOWNESS_AMPLIFIER = b.comment("Slowness amplifier while charging: the user concentrates on the rotation (-1 disables).")
            .translation("rotp_spin.configuration.ball_charge.slownessAmplifier")
            .defineInRange("slownessAmplifier", 2, -1, 5);
        CHARGE_CHIPPED_MAX = b.comment("Highest charge share a chipped (imperfect) ball can take: it fails the higher rotation (SBR ch. 84).")
            .defineInRange("chippedMaxCharge", 0.5, 0.0, 1.0);
        CHARGE_COOLDOWN_TICKS = b.comment(
                "Cooldown after a fully charged throw, in ticks; a shorter charge gives a proportionally shorter cooldown. The steel ball's own throw cooldown applies as usual."
            )
            .translation("rotp_spin.configuration.ball_charge.cooldownTicks")
            .defineInRange("cooldownTicks", 20, 0, 6000);
        b.pop();
        b.push("item_spin");
        ITEM_SPIN_ENERGY_COST = b.comment("Lesson 3 \"Believe in the rotation\": Spin energy consumed by throwing a held item (not a steel ball) with rotation.")
            .translation("rotp_spin.configuration.item_spin.energyCost")
            .defineInRange("energyCost", 15.0, 0.0, 10000.0);
        ITEM_SPIN_DAMAGE = b.comment("Base damage of a spinning item (multiplied by its velocity, like an arrow).")
            .translation("rotp_spin.configuration.item_spin.damage")
            .defineInRange("damage", 3.0, 0.0, 1000.0);
        ITEM_SPIN_VELOCITY = b.comment("Launch velocity of a spinning item (blocks per tick).")
            .translation("rotp_spin.configuration.item_spin.velocity")
            .defineInRange("velocity", 1.4, 0.1, 10.0);
        ITEM_SPIN_COOLDOWN_TICKS = b.comment("Cooldown of the technique, in ticks.")
            .translation("rotp_spin.configuration.item_spin.cooldownTicks")
            .defineInRange("cooldownTicks", 20, 0, 1200);
        b.pop();
        b.push("block_spin");
        BLOCK_SPIN_ENERGY_COST = b.comment("Lesson 3 \"Believe in the rotation\" for blocks: Spin energy consumed by ripping out and throwing the aimed block.")
            .translation("rotp_spin.configuration.block_spin.energyCost")
            .defineInRange("energyCost", 15.0, 0.0, 10000.0);
        BLOCK_SPIN_DAMAGE = b.comment("Base damage of a spinning block (multiplied by its velocity, like an arrow). Crude matter gets no Golden bonus.")
            .translation("rotp_spin.configuration.block_spin.damage")
            .defineInRange("damage", 3.0, 0.0, 1000.0);
        BLOCK_SPIN_VELOCITY = b.comment("Launch velocity of a spinning block (blocks per tick).")
            .translation("rotp_spin.configuration.block_spin.velocity")
            .defineInRange("velocity", 1.4, 0.1, 10.0);
        BLOCK_SPIN_COOLDOWN_TICKS = b.comment("Cooldown of the technique, in ticks.")
            .translation("rotp_spin.configuration.block_spin.cooldownTicks")
            .defineInRange("cooldownTicks", 20, 0, 1200);
        BLOCK_SPIN_REACH = b.comment("How far (blocks) the aimed block may be to be ripped out.")
            .translation("rotp_spin.configuration.block_spin.reach")
            .defineInRange("reach", 6.0, 1.0, 32.0);
        b.pop();
        b.push("lessons");
        LESSONS_ENABLED = b.comment("The five Spin lessons unlock the techniques step by step. false = everything is available at once.")
            .translation("rotp_spin.configuration.lessons.enabled")
            .define("enabled", true);
        AUTO_CLAIM_MIGRATED_SKILLS = b.comment("Learn eligible techniques on login after migrating a save from before Spin Mastery.")
            .define("autoClaimMigratedSkills", false);
        LESSON2_BALL_HITS = b.comment("Lesson 2 \"Use your muscles\" is learned after this many hits on creatures with a spinning steel ball.")
            .defineInRange("lesson2BallHits", 10, 0, 10000);
        LESSON3_HIJACKS = b.comment("Lesson 3 \"Believe in the rotation\" is learned after this many successful Muscle Hijacks.")
            .defineInRange("lesson3Hijacks", 5, 0, 10000);
        LESSON4_GOLDEN_HITS = b.comment(
                "Lesson 4 \"Pay tribute. Spin the bullets in the golden ratio\" is learned after this many hits on creatures with a spinning steel ball at lesson 3."
            )
            .defineInRange("lesson4GoldenHits", 15, 0, 10000);
        LESSON5_GOLDEN_HITS = b.comment(
                "Lesson 5 \"The shortest route is the detour\" (Super Spin) is learned after this many spinning ball hits in total at lesson 4+ (cumulative with the lesson 4 counter)."
            )
            .defineInRange("lesson5GoldenHits", 30, 0, 10000);
        b.pop();
        b.push("scan");
        CANON_SCAN_REQUIRES_RIGHT_EYE = b.comment("With D4C installed, reserve sensing for Spin users carrying, wearing, or having absorbed the Right Eye. Disable to also allow training Vibration Sense.")
            .define("canonScanRequiresRightEye", true);
        b.pop();
        b.push("golden_spin");
        GOLDEN_MULT_4 = b.comment(
                "Lesson 4 Golden Spin: damage multiplier of a spinning steel ball while calibrated (living biome, falling snow or calibration buckle in the inventory)."
            )
            .defineInRange("multiplier4", 1.5, 1.0, 100.0);
        GOLDEN_MULT_5 = b.comment("Lesson 5 Super Spin: damage multiplier of a spinning steel ball, everywhere, no calibration needed.")
            .defineInRange("multiplier5", 2.0, 1.0, 100.0);
        GOLDEN_CHIPPED_RETENTION = b.comment(
                "A chipped (imperfect) ball keeps only this share of the Golden bonus above x1 (Ball Breaker was incomplete with a damaged ball)."
            )
            .translation("rotp_spin.configuration.golden_spin.chippedRetention")
            .defineInRange("chippedRetention", 0.5, 0.0, 1.0);
        GOLDEN_HORSE_GALLOP_SPEED = b.comment(
                "Lesson 5 \"The shortest route is the detour\": a ridden horse moving at least this fast (blocks per tick, horizontal, smoothed over a few ticks) gives Super Spin without calibration, from lesson 4."
            )
            .defineInRange("horseGallopSpeed", 0.2, 0.0, 5.0);
        GOLDEN_DEAD_CATEGORIES = b.comment(
                "Biome categories with no natural golden-ratio markers (frozen strait, desert, void): Golden Spin needs the calibration buckle there. Names of Biome.Category."
            )
            .defineList("deadBiomeCategories", Arrays.asList("NETHER", "THEEND", "ICY", "DESERT", "NONE"), entry -> entry instanceof String);
        GOLDEN_SNOWFALL_CALIBRATES = b.comment(
                "Falling snow on the thrower (open sky, snowy weather) is a golden-ratio reference even in a dead biome: snowflakes saved Gyro on the frozen strait (SBR ch. 54)."
            )
            .define("snowfallCalibrates", true);
        b.push("hand_frame");
        HAND_FRAME_HOLD_TICKS = b.comment(
                "Ability \"Golden Rectangle\" (hold, lesson 4, empty hands): ticks of holding needed to frame the golden rectangle with both hands. A hit breaks the framing (Wekapipo struck Gyro's hands, SBR ch. 51-54)."
            )
            .defineInRange("holdTicks", 30, 1, 1200);
        HAND_FRAME_DURATION_TICKS = b.comment("How long the framed rectangle calibrates Golden Spin, in ticks (anywhere, including dead biomes).")
            .defineInRange("durationTicks", 600, 1, 72000);
        HAND_FRAME_ENERGY_PER_TICK = b.comment("Spin energy consumed per tick while framing.")
            .translation("rotp_spin.configuration.golden_spin.hand_frame.energyPerTick")
            .defineInRange("energyPerTick", 0.5, 0.0, 1000.0);
        HAND_FRAME_COOLDOWN_TICKS = b.comment("Cooldown after a completed framing, in ticks.")
            .translation("rotp_spin.configuration.golden_spin.hand_frame.cooldownTicks")
            .defineInRange("cooldownTicks", 400, 0, 72000);
        b.pop();
        b.push("super_spin");
        SUPER_SPIN_MULT = b.comment(
                "Super Spin (natural gallop or the lesson 5 detour): damage multiplier of a spinning steel ball. Never lowers the multiplier the user already has."
            )
            .defineInRange("multiplier", 3.0, 1.0, 100.0);
        SUPER_SPIN_GALLOP_TICKS = b.comment(
                "Ticks of gallop (see horseGallopSpeed) before the horse's energy flows into the throw. A crash into an obstacle, a hit on the horse or on the rider resets it (SBR ch. 80, 85); fall damage from rough ground does not."
            )
            .defineInRange("gallopTicks", 60, 1, 12000);
        SUPER_SPIN_GRACE_TICKS = b.comment(
                "The horse may drop below gallop speed for this many ticks in a row (a hill, a turn, a jump, a lag spike) without losing the build-up. It does not grow meanwhile."
            )
            .defineInRange("graceTicks", 20, 0, 1200);
        SUPER_SPIN_CRASH_STOP_FRACTION = b.comment(
                "A collision is a crash only if the horse's speed in that tick falls below this share of its gallop speed (a real stop against an obstacle). Sliding along a wall or stepping up a block is not a crash. 0 disables crashes."
            )
            .defineInRange("crashStopFraction", 0.35, 0.0, 1.0);
        SUPER_SPIN_HORSE_MIN_HEALTH = b.comment("The horse must be healthy: its health share must be at least this.")
            .defineInRange("horseMinHealth", 0.5, 0.0, 1.0);
        SUPER_SPIN_DETOUR_ENABLED = b.comment(
                "Lesson 5 \"The shortest route is the detour\" (SBR ch. 85): a spinning ball hitting your own horse makes it kick you and hands over Super Spin. A chipped ball fails."
            )
            .define("detourEnabled", true);
        SUPER_SPIN_DETOUR_RANGE = b.comment("The user must be this close to the horse (blocks) to be kicked.").defineInRange("detourRange", 4.0, 0.5, 32.0);
        SUPER_SPIN_DETOUR_DURATION_TICKS = b.comment("How long the energy of the kick stays in the user, in ticks.")
            .defineInRange("detourDurationTicks", 200, 1, 72000);
        SUPER_SPIN_DETOUR_KICK_DAMAGE = b.comment("Damage of the hoof kick to the user.").defineInRange("detourKickDamage", 2.0, 0.0, 100.0);
        b.pop();
        b.pop();
        b.push("zeppeli_healing");
        HEALING_ENERGY_PER_TICK = b.comment("Ability \"Zeppeli Medicine\" (hold): Spin energy consumed per tick of treatment.")
            .translation("rotp_spin.configuration.zeppeli_healing.energyPerTick")
            .defineInRange("energyPerTick", 0.4, 0.0, 1000.0);
        HEALING_INTERVAL_TICKS = b.comment("Health is restored once per this many ticks of holding.").defineInRange("intervalTicks", 20, 1, 1200);
        HEALING_AMOUNT = b.comment("Health restored per interval (2 = one heart).").defineInRange("amount", 1.0, 0.0, 100.0);
        HEALING_TARGET_REACH = b.comment("While the Skill variation key is held, the entity under the crosshair within this distance is treated instead of the user.")
            .defineInRange("targetReach", 3.0, 0.5, 16.0);
        HEALING_CURES_HARMFUL = b.comment("Each interval also removes poison, wither and RotP bleeding.").define("curesHarmfulEffects", true);
        HEALING_XRAY_WATER_RADIUS = b.comment(
                "\"X-ray\": water (a pool or a filled cauldron) within this many blocks of the patient shows the ripples of the rotation: the healer sees the hidden ailments and the treatment is more precise. 0 disables."
            )
            .defineInRange("xrayWaterRadius", 2, 0, 8);
        HEALING_XRAY_AMOUNT_MULT = b.comment("\"X-ray\": health restored per interval is multiplied by this while the water shows the ripples.")
            .defineInRange("xrayAmountMultiplier", 1.5, 1.0, 10.0);
        b.pop();
        b.push("steel_ball");
        BALL_SPIN_COST = b.comment("Spin energy consumed by a throw with Spin. Without enough energy the ball is thrown plainly: no return, lower damage.")
            .defineInRange("spinCost", 20.0, 0.0, 10000.0);
        BALL_SPIN_DAMAGE = b.comment("Base damage of a spinning ball (multiplied by its velocity, like an arrow).").defineInRange("spinDamage", 4.0, 0.0, 1000.0);
        BALL_PLAIN_DAMAGE = b.comment("Base damage of a ball thrown without Spin.").defineInRange("plainDamage", 2.0, 0.0, 1000.0);
        BALL_SPIN_VELOCITY = b.comment("Launch velocity of a spinning ball (blocks per tick).").defineInRange("spinVelocity", 1.6, 0.1, 10.0);
        BALL_PLAIN_VELOCITY = b.comment("Launch velocity of a ball thrown without Spin.").defineInRange("plainVelocity", 1.0, 0.1, 10.0);
        BALL_INACCURACY = b.comment("Throw inaccuracy (vanilla arrow semantics).").defineInRange("inaccuracy", 0.5, 0.0, 10.0);
        BALL_COOLDOWN_TICKS = b.comment("Item cooldown after a throw, in ticks.")
            .translation("rotp_spin.configuration.steel_ball.cooldownTicks")
            .defineInRange("cooldownTicks", 10, 0, 1200);
        BALL_RETURN_AFTER_TICKS = b.comment("A spinning ball starts returning to the thrower after this many ticks of flight (or earlier, on hit).")
            .defineInRange("returnAfterTicks", 20, 1, 1200);
        BALL_MAX_RETURN_TICKS = b.comment("If the ball has not reached the thrower within this many ticks of returning, it loses its rotation and drops.")
            .defineInRange("maxReturnTicks", 200, 1, 6000);
        BALL_RETURN_ACCELERATION = b.comment("How strongly a returning ball is pulled towards the thrower each tick.")
            .defineInRange("returnAcceleration", 0.15, 0.01, 2.0);
        BALL_DAMAGED_CHANCE_ON_BLOCK_HIT = b.comment("Chance (0..1) for the ball to become damaged when it hits a block. A damaged ball is imperfect and weaker.")
            .defineInRange("damagedChanceOnBlockHit", 0.05, 0.0, 1.0);
        BALL_DAMAGED_MULTIPLIER = b.comment("Damage multiplier of a damaged (imperfect) ball.").defineInRange("damagedDamageMultiplier", 0.7, 0.0, 1.0);
        BALL_RICOCHET_MAX_BOUNCES = b.comment("A spinning ball ricochets off blocks this many times before it starts returning (0 = no ricochet).")
            .defineInRange("ricochetMaxBounces", 2, 0, 16);
        BALL_RICOCHET_SPEED_RETENTION = b.comment("Share of the speed kept after a ricochet.").defineInRange("ricochetSpeedRetention", 0.7, 0.05, 1.0);
        BALL_RICOCHET_MIN_SPEED = b.comment("Below this speed (blocks per tick) after a ricochet the ball stops bouncing and returns.")
            .defineInRange("ricochetMinSpeed", 0.4, 0.0, 10.0);
        BALL_REPAIR_MATERIAL = b.comment("Anvil: a damaged steel ball + this item (one per ball) restores the perfect sphere.")
            .define("repairMaterial", "minecraft:iron_ingot");
        BALL_REPAIR_LEVEL_COST = b.comment("Experience levels the anvil repair costs.").defineInRange("repairLevelCost", 1, 0, 39);
        b.push("friction");
        FRICTION_BARK_STRIPPING = b.comment(
                "A spinning steel ball strips the bark off a log it hits, like an axe (SBR ch. 30). Needs the thrower's permission to use items at that spot."
            )
            .define("barkStripping", true);
        FRICTION_BARK_MIN_SPEED = b.comment("Minimum ball speed (blocks per tick) to strip bark.").defineInRange("barkMinSpeed", 0.8, 0.0, 10.0);
        FRICTION_BARK_SPEED_RETENTION = b.comment("Share of speed the ball keeps after stripping bark (friction against the trunk).")
            .defineInRange("barkSpeedRetention", 0.7, 0.0, 1.0);
        FRICTION_BULLET_CUTTING = b.comment(
                "A spinning steel ball cuts bullets (iron nuggets) out of an iron block it hits (SBR ch. 44), once per flight. Needs the thrower's permission to use items at that spot."
            )
            .define("bulletCutting", true);
        FRICTION_BULLET_MIN_SPEED = b.comment("Minimum ball speed (blocks per tick) to cut bullets in metal.").defineInRange("bulletMinSpeed", 1.0, 0.0, 10.0);
        FRICTION_BULLETS_PER_CUT = b.comment("Iron nuggets cut out per hit.").defineInRange("bulletsPerCut", 3, 1, 64);
        FRICTION_BULLET_NUGGETS_PER_BLOCK = b.comment(
                "Nuggets an iron block is worth: the block is used up with chance bulletsPerCut / this, so carving never yields more iron than crafting."
            )
            .defineInRange("bulletNuggetsPerBlock", 81, 1, 1000);
        FRICTION_BULLET_SPEED_RETENTION = b.comment("Share of speed the ball keeps after cutting the metal.")
            .defineInRange("bulletSpeedRetention", 0.5, 0.0, 1.0);
        b.pop();
        b.push("rope");
        ROPE_ENABLED = b.comment("Hold the Skill variation key and throw a spinning ball: it weaves a rope (SBR ch. 55), anchors in the first block it hits and pulls the thrower to it.")
            .translation("rotp_spin.configuration.steel_ball.rope.enabled")
            .define("enabled", true);
        ROPE_MAX_TICKS = b.comment("Longest pull in ticks, then the rope lets go and the ball returns.").defineInRange("maxTicks", 60, 1, 1200);
        ROPE_PULL_STRENGTH = b.comment("Velocity added to the thrower towards the anchor each tick (blocks per tick).")
            .defineInRange("pullStrength", 0.25, 0.0, 5.0);
        ROPE_MAX_SPEED = b.comment("Speed cap of the pulled thrower (blocks per tick).").defineInRange("maxSpeed", 1.2, 0.0, 10.0);
        ROPE_RELEASE_DISTANCE = b.comment("The rope lets go when the thrower is this close to the anchor (blocks).")
            .defineInRange("releaseDistance", 2.0, 0.0, 64.0);
        ROPE_MAX_LENGTH = b.comment("The ball anchors only this close to the thrower (blocks); farther it just returns.")
            .defineInRange("maxLength", 32.0, 1.0, 256.0);
        b.pop();
        b.pop();
        b.push("holster");
        HOLSTER_CAPACITY = b.comment("How many steel balls the holster holds (Gyro's belt has two side holsters).").defineInRange("capacity", 2, 1, 16);
        b.pop();
        b.push("ball_breaker");
        BALL_BREAKER_TOUCH_DAMAGE = b.comment("Senescence Touch: direct armor-piercing damage in the touched zone.")
            .defineInRange("touchDamage", 8.0, 0.0, 1000.0);
        BALL_BREAKER_TOUCH_RANGE = b.comment("Senescence Touch: radius around the Stand in which everything ages.").defineInRange("touchRange", 3.0, 0.5, 16.0);
        BALL_BREAKER_TOUCH_STAMINA = b.comment("Senescence Touch: stamina cost.").defineInRange("touchStamina", 30.0, 0.0, 1000.0);
        BALL_BREAKER_SENESCENCE_DURATION = b.comment("How long (ticks) the aging lasts after a touch.").defineInRange("senescenceDurationTicks", 120, 10, 6000);
        BALL_BREAKER_SENESCENCE_INTERVAL = b.comment("Aging wounds once per this many ticks.").defineInRange("senescenceIntervalTicks", 10, 1, 1200);
        BALL_BREAKER_SENESCENCE_DAMAGE = b.comment("Aging damage per interval (ignores armor, like the canon bypass).")
            .defineInRange("senescenceDamage", 1.0, 0.0, 100.0);
        BALL_BREAKER_SPIN_DAMAGE_MULT = b.comment(
                "Ball Breaker summoned + Golden Spin calibrated: damage multiplier of the thrower's spinning steel balls (the visualization amplifies the Spin itself)."
            )
            .defineInRange("spinDamageMultiplier", 1.5, 1.0, 100.0);
        BALL_BREAKER_CHIPPED_RETENTION = b.comment(
                "Imperfect sphere (SBR ch. 84): with a chipped steel ball in the master's hand, Senescence Touch keeps this share of its damage and aging duration."
            )
            .translation("rotp_spin.configuration.ball_breaker.chippedRetention")
            .defineInRange("chippedRetention", 0.5, 0.0, 1.0);
        b.push("aging");
        BALL_BREAKER_MAX_STACKS = b.comment(
                "The victim ages within seconds (SBR ch. 83-84): every new touch (or Golden throw under Ball Breaker) deepens senescence by one level, up to this many."
            )
            .defineInRange("maxStacks", 3, 1, 10);
        BALL_BREAKER_STAND_STAMINA_DRAIN = b.comment(
                "Its Stand ages too (ch. 84): Stand stamina a Stand user loses per senescence level on each touch. A touch on a Stand's figure ages its user. 0 disables."
            )
            .defineInRange("standStaminaDrain", 60.0, 0.0, 10000.0);
        BALL_BREAKER_HEALTH_PER_STACK = b.comment(
                "Aged body (game form): max health lost per senescence level while it lasts. Lost health is not given back when it ends. 0 disables."
            )
            .defineInRange("maxHealthPerStack", 2.0, 0.0, 20.0);
        BALL_BREAKER_SPEED_PER_STACK = b.comment("Aged body: share of movement speed lost per senescence level.").defineInRange("speedPerStack", 0.1, 0.0, 0.3);
        BALL_BREAKER_ATTACK_PER_STACK = b.comment("Aged body: attack damage lost per senescence level.").defineInRange("attackPerStack", 1.0, 0.0, 10.0);
        b.pop();
        b.push("manifestation");
        BALL_BREAKER_MANIFEST_ENABLED = b.comment(
                "Ball Breaker manifests (it never comes from a Stand Arrow) when a master throws with the perfect Golden Spin: Super Spin from a galloping horse (SBR ch. 83) or a perfect, unchipped steel ball, either one alone (the gallop counts with any ball). Users who already have a Stand are not affected."
            )
            .translation("rotp_spin.configuration.ball_breaker.manifestation.enabled")
            .define("enabled", true);
        BALL_BREAKER_MANIFEST_MIN_LESSON = b.comment("Lesson the master must have reached for the manifestation.")
            .translation("rotp_spin.configuration.ball_breaker.manifestation.minLesson")
            .defineInRange("minLesson", 5, 1, 5);
        BALL_BREAKER_MANIFEST_SUMMON = b.comment("The Stand appears at once with the throw that manifested it, as in the manga.")
            .define("summonOnManifest", true);
        b.pop();
        b.push("aura");
        BALL_BREAKER_AURA_ENABLED = b.comment(
                "Cloud of Spin energy resembling electrostatic discharges around the summoned Stand (SBR ch. 83). Visual only, seen by those who can see Stands."
            )
            .translation("rotp_spin.configuration.ball_breaker.aura.enabled")
            .define("enabled", true);
        BALL_BREAKER_AURA_SPARKS = b.comment("Energy specks around the body per tick (scaled by the summon fade-in).").defineInRange("sparksPerTick", 6, 0, 64);
        BALL_BREAKER_AURA_RADIUS = b.comment("Horizontal radius of the cloud around the body, blocks.")
            .translation("rotp_spin.configuration.ball_breaker.aura.radius")
            .defineInRange("radius", 0.6, 0.1, 4.0);
        BALL_BREAKER_AURA_ARC_CHANCE = b.comment("Chance (0..1) per tick of a discharge arc across the cloud.").defineInRange("arcChance", 0.25, 0.0, 1.0);
        BALL_BREAKER_AURA_ARC_SEGMENTS = b.comment("Joints of one discharge arc.").defineInRange("arcSegments", 5, 1, 16);
        BALL_BREAKER_AURA_ARC_JITTER = b.comment("How far (blocks) an arc joint may zigzag off the straight line.").defineInRange("arcJitter", 0.12, 0.0, 1.0);
        b.pop();
        b.pop();
        b.push("wrecking_ball");
        WRECKING_SATELLITES = b.comment("How many satellite balls a Wrecking Ball carries (canon: 14; the model always shows 14 sockets).")
            .defineInRange("satellites", 14, 0, 14);
        WRECKING_RELEASE_AFTER_TICKS = b.comment("Ticks of flight before the satellites fly out.").defineInRange("releaseAfterTicks", 8, 1, 200);
        WRECKING_SATELLITE_DAMAGE = b.comment("Base damage of one satellite (like an arrow, multiplied by its velocity).")
            .defineInRange("satelliteDamage", 1.0, 0.0, 1000.0);
        WRECKING_SATELLITE_SPEED = b.comment("Launch velocity of a satellite (blocks per tick).").defineInRange("satelliteSpeed", 1.2, 0.1, 10.0);
        WRECKING_SATELLITE_RANGE = b.comment("The satellites aim at the nearest living victim within this distance; with none near, they fan out.")
            .defineInRange("satelliteRange", 8.0, 1.0, 64.0);
        WRECKING_SATELLITE_LIFETIME = b.comment("Ticks before a spent satellite discards itself.").defineInRange("satelliteLifetime", 60, 10, 1200);
        WRECKING_SHOCKWAVE_RADIUS = b.comment("Even a miss raises a shockwave: living victims within this radius are wounded and disoriented.")
            .defineInRange("shockwaveRadius", 4.0, 0.0, 32.0);
        WRECKING_SHOCKWAVE_DAMAGE = b.comment("Base damage of the miss shockwave.").defineInRange("shockwaveDamage", 3.0, 0.0, 1000.0);
        WRECKING_NEGLECT_DURATION = b.comment("How long (ticks) the shockwave's hemispatial neglect lasts: victims ignore their left side.")
            .defineInRange("neglectDurationTicks", 100, 10, 6000);
        WRECKING_NEGLECT_BLOCKS_RETARGET = b.comment(
                "A neglected mob cannot pick a new target on its left side either (canon: Wekapipo hid himself and allies this way)."
            )
            .define("neglectBlocksRetarget", true);
        WRECKING_NEGLECT_VEER_DEGREES = b.comment(
                "A neglected rider's horse keeps drifting to the right by this many degrees per tick (canon: Wekapipo made horses turn right). 0 disables."
            )
            .defineInRange("neglectVeerDegreesPerTick", 2.0, 0.0, 45.0);
        WRECKING_NEGLECT_VEIL_OPACITY = b.comment(
                "How dark the left half of a neglected player's screen gets (0 = no veil, 1 = black): the victim loses sight on the left."
            )
            .defineInRange("neglectVeilOpacity", 0.9, 0.0, 1.0);
        WRECKING_NEGLECT_VEIL_FADE_WIDTH = b.comment("Share of the screen width, left of the centre line, over which the veil fades into clear sight.")
            .defineInRange("neglectVeilFadeWidth", 0.1, 0.0, 0.5);
        WRECKING_NEGLECT_VEIL_FADE_OUT_TICKS = b.comment("During the last ticks of the neglect the veil lifts gradually.")
            .defineInRange("neglectVeilFadeOutTicks", 20, 0, 1200);
        b.pop();
        b.push("squeeze");
        SQUEEZE_ENABLED = b.comment(
                "A hit with a spinning steel ball squeezes the target (SBR ch. 2/20: it flattens limbs and wrings water out of the body). Legs: Slowness, body and arms: Weakness, head: no limb effect. Every squeezed target also gets Desiccation."
            )
            .translation("rotp_spin.configuration.squeeze.enabled")
            .define("enabled", true);
        SQUEEZE_MIN_LESSON = b.comment("Lowest Spin lesson of the thrower for the squeeze to work (0 = any Spin user).")
            .translation("rotp_spin.configuration.squeeze.minLesson")
            .defineInRange("minLesson", 0, 0, 5);
        SQUEEZE_LEG_HEIGHT = b.comment("A hit below this share of the target's height lands on the legs.").defineInRange("legHeight", 0.5, 0.0, 1.0);
        SQUEEZE_HEAD_HEIGHT = b.comment("A hit at or above this share of the target's height lands on the head (between legHeight and this: body and arms).")
            .defineInRange("headHeight", 0.85, 0.0, 1.0);
        SQUEEZE_LIMB_TICKS = b.comment(
                "Duration (ticks) of Slowness / Weakness from a flattened limb. A chipped ball multiplies it by steel_ball damagedMultiplier."
            )
            .defineInRange("limbTicks", 60, 0, 6000);
        SQUEEZE_LIMB_AMPLIFIER = b.comment("Amplifier of Slowness / Weakness (0 = level I).").defineInRange("limbAmplifier", 0, 0, 4);
        SQUEEZE_DRY_TICKS = b.comment("Duration (ticks) of Desiccation. A chipped ball multiplies it by steel_ball damagedMultiplier. 0 disables Desiccation.")
            .defineInRange("dryTicks", 100, 0, 6000);
        SQUEEZE_DRY_EXHAUSTION_PER_TICK = b.comment(
                "Extra food exhaustion per tick of Desiccation for players (vanilla sprinting is 0.1 per block). Desiccation also puts out fire."
            )
            .defineInRange("dryExhaustionPerTick", 0.05, 0.0, 4.0);
        SQUEEZE_WATER_MOB_BONUS_DAMAGE = b.comment(
                "Extra damage to water creatures (drowned, guardians, squid and other water mobs) when the water is wrung out of them."
            )
            .defineInRange("waterMobBonusDamage", 3.0, 0.0, 100.0);
        b.pop();
        b.push("resonance");
        RESONANCE_ENABLED = b.comment(
                "Spin resonance (SBR ch. 23): spinning projectiles near the thrower amplify a new spinning steel ball throw and extend its range."
            )
            .translation("rotp_spin.configuration.resonance.enabled")
            .define("enabled", true);
        RESONANCE_RADIUS = b.comment(
                "Spinning projectiles (steel balls, spun items and blocks, any owner; satellites excluded) within this distance of the thrower count as sources."
            )
            .translation("rotp_spin.configuration.resonance.radius")
            .defineInRange("radius", 8.0, 0.0, 64.0);
        RESONANCE_DAMAGE_PER_SOURCE = b.comment("Damage bonus per source: multiplier = 1 + sources * this.").defineInRange("damagePerSource", 0.15, 0.0, 10.0);
        RESONANCE_MAX_MULTIPLIER = b.comment("Upper limit of the resonance damage multiplier.").defineInRange("maxMultiplier", 1.5, 1.0, 100.0);
        RESONANCE_MAX_SOURCES = b.comment("At most this many sources count.").defineInRange("maxSources", 3, 0, 64);
        RESONANCE_EXTRA_FLIGHT_TICKS_PER_SOURCE = b.comment("Extra ticks of forward flight per source before the ball turns back (longer range).")
            .defineInRange("extraFlightTicksPerSource", 5, 0, 200);
        b.pop();
        b.push("cloak_sail");
        SAIL_ENABLED = b.comment(
                "A Spin user falling with a steel ball in hand holds a cloak as a sail (SBR ch. 11): slow descent, a glide forward, no fall damage. The cloak is any item in tag rotp_spin:spin_sails (default: rotp_spin:gyros_cloak and elytra) in the chest slot or, with Curios, in any curio slot."
            )
            .translation("rotp_spin.configuration.cloak_sail.enabled")
            .define("enabled", true);
        SAIL_MIN_FALL_DISTANCE = b.comment("Blocks of free fall before the sail opens (an ordinary jump costs nothing).")
            .defineInRange("minFallDistance", 1.5, 0.0, 64.0);
        SAIL_MAX_FALL_SPEED = b.comment("Descent speed cap under the sail (blocks per tick).").defineInRange("maxFallSpeed", 0.12, 0.0, 4.0);
        SAIL_FORWARD_PUSH = b.comment("Horizontal push along the look direction each tick (blocks per tick).").defineInRange("forwardPush", 0.03, 0.0, 1.0);
        SAIL_MAX_HORIZONTAL_SPEED = b.comment("Horizontal speed cap under the sail (blocks per tick).").defineInRange("maxHorizontalSpeed", 0.5, 0.0, 4.0);
        SAIL_COST_PER_TICK = b.comment("Spin energy spent per tick of sailing (regeneration keeps running).").defineInRange("costPerTick", 0.75, 0.0, 100.0);
        SAIL_START_ENERGY = b.comment(
                "Spin energy needed to open the sail (keeping it open needs only costPerTick), so an exhausted user falls instead of flickering."
            )
            .defineInRange("startEnergy", 10.0, 0.0, 100.0);
        b.pop();
        b.push("spin_master");
        MASTER_NATURAL_SPAWN = b.comment("Allow lone Spin Masters in the creature spawn list. Reopen the world after changing this.")
            .define("naturalSpawn", true);
        MASTER_SPAWN_WEIGHT = b.comment("Relative weight among creatures, before the separate chance roll. Reopen the world to apply.")
            .defineInRange("spawnWeight", 1, 1, 100);
        MASTER_NATURAL_CHANCE = b.comment("Probability per valid natural placement attempt, including chunk generation (0 to 1).")
            .defineInRange("naturalSpawnChance", 0.02, 0.0, 1.0);
        MASTER_BIOME_CATEGORIES = b.comment("Natural spawn categories, e.g. PLAINS or SAVANNA. Reopen the world to apply.")
            .defineList("biomeCategories", Arrays.asList("PLAINS", "SAVANNA"), entry -> entry instanceof String);
        MASTER_UNIQUE_RADIUS = b.comment("Minimum spacing from all past Spin Master spawn sites in this dimension, in horizontal blocks.",
                "The boundary is excluded. Death, movement and chunk unloading never clear a site. Zero disables exclusion but keeps recording sites.")
            .defineInRange("uniqueRadius", 4096.0, 0.0, 60000000.0);
        MASTER_MIN_LIGHT = b.comment("Minimum local brightness for natural placement (0 to 15).")
            .defineInRange("minLight", 9, 0, 15);
        MASTER_VILLAGE_SPAWN = b.comment("Allow a Spin Master to visit a village occupied by a non-spectator player.")
            .define("villageSpawn", true);
        MASTER_VILLAGE_BIOME_CATEGORIES = b.comment("Eligible village centre categories, e.g. PLAINS, SAVANNA or DESERT.")
            .defineList("villageBiomeCategories", Arrays.asList("PLAINS", "SAVANNA", "DESERT"), entry -> entry instanceof String);
        MASTER_VILLAGE_CHECK_INTERVAL = b.comment("Ticks between village checks. Each occupied village rolls once per interval.")
            .defineInRange("villageCheckIntervalTicks", 6000, 20, 72000);
        MASTER_VILLAGE_SPAWN_CHANCE = b.comment("Arrival probability per eligible village check (0 to 1), independent of natural spawn chance.")
            .defineInRange("villageSpawnChance", 0.01, 0.0, 1.0);
        MASTER_VILLAGE_RADIUS = b.comment("Local check for a living master near the village centre, in blocks. Historical spacing still applies.")
            .defineInRange("villageRadius", 64.0, 1.0, 512.0);
        MASTER_VILLAGE_SPAWN_SPREAD = b.comment("Maximum offset on each horizontal axis from the village centre, in blocks.")
            .defineInRange("villageSpawnSpread", 8, 0, 64);
        MASTER_VILLAGE_SPAWN_ATTEMPTS = b.comment("Candidate positions tried after one successful village roll.")
            .defineInRange("villageSpawnAttempts", 8, 1, 64);
        MASTER_SPAWN_WITH_HORSE = b.comment("Natural and village masters bring a saddled, untamed horse on a lead. Eggs and commands summon the master alone.")
            .define("spawnWithHorse", true);
        MASTER_HORSE_OFFSET = b.comment("Distance in blocks to the horse along the X axis, staying in the same chunk.")
            .defineInRange("horseOffset", 1.5, 0.0, 8.0);
        MASTER_TEACHING_RANGE = b.comment("Maximum distance in blocks for learning skills from a Spin Master or a tagged teacher.")
            .defineInRange("teachingRange", 8.0, 0.0, 128.0);
        MASTER_HEALTH = b.comment("Maximum health in hit points for new Spin Masters.")
            .defineInRange("masterHealth", 40.0, 1.0, 1024.0);
        MASTER_MOVEMENT_SPEED = b.comment("Base movement speed attribute for new Spin Masters.")
            .defineInRange("masterMovementSpeed", 0.25, 0.0, 1024.0);
        MASTER_STROLL_SPEED = b.comment("Walking speed multiplier while a Spin Master wanders.")
            .defineInRange("masterStrollSpeed", 1.0, 0.0, 32.0);
        MASTER_LOOK_RANGE = b.comment("Distance in blocks at which a Spin Master looks at a player.")
            .defineInRange("masterLookRange", 8.0, 0.0, 128.0);
        b.pop();
        b.push("compat");
        b.push("curios");
        COMPAT_CURIOS_ENABLED = b.comment(
                "If Curios is installed, a cloak (tag rotp_spin:spin_sails) in any curio slot works as a sail. A holster worn in the belt slot is used first whether this is on or off. No effect without Curios."
            )
            .translation("rotp_spin.configuration.compat.curios.enabled")
            .define("enabled", true);
        b.pop();
        b.push("tusk");
        COMPAT_TUSK_ENABLED = b.comment(
                "If the Tusk stand addon (rotp_t) is installed, a calibrated Golden Spin charges the nails with rotation. No effect without rotp_t."
            )
            .translation("rotp_spin.configuration.compat.tusk.enabled")
            .define("enabled", true);
        COMPAT_TUSK_CHARGE_4 = b.comment("Lesson 4 Golden Spin: spin charge added to Tusk nails (+damage, opens Tusk's own wormhole on break).")
            .defineInRange("charge4", 2, 0, 20);
        COMPAT_TUSK_CHARGE_5 = b.comment("Lesson 5 Super Spin: spin charge added to Tusk nails.").defineInRange("charge5", 4, 0, 20);
        COMPAT_TUSK_HERBS_ENABLED = b.comment(
                "Tusk user chewing a herb from the rotp_spin:tusk_nail_herbs tag (mint and chamomile, SBR ch. 45; default: oxeye daisy) gets a herbal infusion that grows extra nails."
            )
            .define("herbsEnabled", true);
        COMPAT_TUSK_HERB_DURATION = b.comment("Herbal infusion duration per herb, ticks.").defineInRange("herbDurationTicks", 1200, 20, 24000);
        COMPAT_TUSK_HERB_INTERVAL = b.comment("While the infusion lasts, one extra nail grows every this many ticks (on top of Tusk's own regrowth).")
            .defineInRange("herbIntervalTicks", 100, 1, 6000);
        COMPAT_TUSK_HERB_MAX_STACK = b.comment("Infusion can be stacked up to this many herb durations.").defineInRange("herbMaxStack", 3, 1, 20);
        COMPAT_TUSK_INFINITE_ENABLED = b.comment(
                "Spin user with Tusk on ACT4 who holds Super Spin (natural gallop or the lesson 5 detour kick, SBR ch. 85) gets Tusk's infinite rotation charge. Tusk's own unlock route stays as is."
            )
            .define("infiniteRotationEnabled", true);
        COMPAT_TUSK_INFINITE_LESSON = b.comment("Minimum Spin lesson for the infinite rotation charge and for counter-rotation.")
            .defineInRange("infiniteRotationLesson", 5, 1, 5);
        COMPAT_TUSK_COUNTER_ENABLED = b.comment(
                "A spinning steel ball removes Tusk's infinite rotation from the target it hits (counter-rotation, SBR ch. 86-87)."
            )
            .define("counterRotationEnabled", true);
        COMPAT_TUSK_COUNTER_NEEDS_SUPER_SPIN = b.comment(
                "Counter-rotation needs the thrower to hold Super Spin (and an unchipped ball); otherwise any lesson-gated spinning ball works."
            )
            .define("counterRotationNeedsSuperSpin", true);
        b.pop();
        b.push("d4c");
        COMPAT_D4C_ENABLED = b.comment(
                "If the D4C stand addon (rotp_d4c) is installed, Ball Breaker (Golden throw under the summoned Stand, the senescence touch and its aging) pierces Love Train (SBR ch. 83-84). No effect without rotp_d4c."
            )
            .translation("rotp_spin.configuration.compat.d4c.enabled")
            .define("enabled", true);
        b.pop();
        b.pop();
        ChollaConfig.define(b);
        SPEC = b.build();
    }
}
