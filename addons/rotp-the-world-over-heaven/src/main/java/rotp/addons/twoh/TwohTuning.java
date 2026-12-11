package rotp.addons.twoh;

public final class TwohTuning {
    public static final int TIME_STOP_TICKS = 200;
    public static final int ENHANCED_TIME_STOP_TICKS = 360;
    public static final float TIME_STOP_LEARNING = 0.25F;
    public static final int REALM_DEFAULT_SECONDS = 30;
    public static final int REALM_SELF_COST = 50;
    public static final int REALM_TARGET_BASE_COST = 30;
    public static final double REALM_DRAIN_FACTOR = 0.1;
    public static final int REALM_DURATION_STEP_SECONDS = 10;

    static final int REALM_COOLDOWN = 30 * 20;
    static final int FALL_RESCUE_COOLDOWN = 60 * 20;
    static final int SAFE_GROUND_INTERVAL = 20;

    public static final int TAKEDOWN_STUN_TICKS = 16;
    static final float TAKEDOWN_KNOCKBACK = 2.0F;
    static final float TAKEDOWN_PITCH = 28.0F;
    static final float TAKEDOWN_ARMOR_PIERCING = 0.015F;

    public static final int RUSH_COOLDOWN = 8 * 20;
    public static final int RUSH_VULNERABLE_TICKS = 6 * 20;
    public static final float VULNERABLE_DAMAGE_MULTIPLIER = 1.2F;
    static final int RUSH_WINDUP = 6;
    static final int RUSH_PERFORM_TICKS = 24;
    static final int RUSH_RECOVERY = 7;
    static final int RUSH_HIT_INTERVAL = 3;
    static final double RUSH_DASH_DISTANCE = 3.0;
    static final double RUSH_SHOCKWAVE_REACH = 4.0;
    static final float RUSH_KNOCKBACK = 1.0F;
    static final float RUSH_LAUNCH_PITCH = -28.0F;

    public static final int KNIFE_CHARGES = 4;
    public static final int KNIFE_RECHARGE = 2 * 20;
    public static final int VOLLEY_COOLDOWN = 10 * 20;
    static final int KNIFE_WINDUP = 3;
    static final int KNIFE_RECOVERY = 3;
    static final int KNIFE_VOLLEY_INTERVAL = 4;
    static final int KNIFE_FLIGHT_TICKS = 60;
    static final double KNIFE_AIM_RANGE = 24.0;
    static final double KNIFE_HOMING_WEIGHT = 0.16;
    static final float KNIFE_SPEED = 1.65F;
    static final double KNIFE_BASE_DAMAGE = 3.0;
    static final int KNIFE_SLOWNESS_TICKS = 60;
    static final int KNIFE_SLOWNESS_AMPLIFIER = 1;
    static final int KNIFE_TIME_STOP_FLIGHT_TICKS = 5;

    public static final int DARK_ENERGY_COOLDOWN = 10 * 20;
    public static final int DARK_TORNADO_COOLDOWN = 20 * 20;
    static final int DARK_WINDUP = 7;
    static final int DARK_RECOVERY = 4;
    static final int DARK_TRAVEL_TICKS = 30;
    static final double DARK_SPEED = 0.18;
    static final double DARK_TRAP_RADIUS = 2.5;
    static final double DARK_TRAP_RADIUS_PER_PART = 0.25;
    static final int EROSION_TICKS = 10 * 20;
    static final int EROSION_TICKS_PER_PART = 20;
    static final int DARK_PARALYSIS_TICKS = 50;
    static final int DARK_SLOWNESS_AMPLIFIER = 3;
    static final int DARK_FATIGUE_AMPLIFIER = 1;
    static final int DARK_POISON_TICKS = 100;
    static final int DARK_TORNADO_DELAY = 12;
    static final int DARK_TORNADO_STUN_TICKS = DARK_TORNADO_DELAY - 1;
    static final double DARK_TORNADO_RADIUS = 2.5;
    static final int DARK_TORNADO_BLINDNESS_TICKS = 60;
    static final float DARK_TORNADO_KNOCKBACK = 1.1F;
    static final float DARK_TORNADO_LAUNCH_PITCH = -65.0F;

    public static final int LIGHTNING_COOLDOWN = 20 * 20;
    public static final int LIGHTNING_BOLT_COUNT = 8;
    public static final float LIGHTNING_DAMAGE = 8.0F;
    public static final double LIGHTNING_AIM_RANGE = 24.0;
    public static final double LIGHTNING_AREA_RADIUS = 4.0;
    public static final double LIGHTNING_HIT_RADIUS = 1.5;
    static final int LIGHTNING_WINDUP = 10;
    static final int LIGHTNING_BOLT_INTERVAL = 5;
    static final int LIGHTNING_RECOVERY = 5;
    static final int LIGHTNING_VISUAL_TICKS = 18;

    private TwohTuning() {}
}
