package rotp.addons.oasis;

/** The numbers of the design page of 2026-12-28. Lengths in blocks, times in ticks, stamina as the core counts it. */
public final class OasisSpec {
    public static final double POWER = 14;
    public static final double SPEED = 14;
    public static final double RANGE_BLOCKS = 3;
    public static final double DURABILITY = 16;
    public static final double PRECISION = 3;

    // The suit
    public static final double ARMOR_BONUS = 8;
    /** The suit adds nothing to armour that is at this or above it. */
    public static final double ARMOR_WITH_WORN = 20;
    public static final double WALK_BONUS = 0.4;
    /** Added to vanilla's 0.42: a jump of 2.5 blocks. */
    public static final double JUMP_BONUS = 0.2;
    public static final double SAFE_FALL_BONUS_BLOCKS = 3;

    // Blows. What is not here follows from the stats by the core's formulas.
    public static final double REACH_BLOCKS = 3.5;
    public static final double ELBOW_REACH_BLOCKS = 4.5;
    /** How much of the wearer has to be in soft ground for the elbow. */
    public static final double ELBOW_SHARE_IN_GROUND = 0.5;
    public static final float ELBOW_DAMAGE_FACTOR = 1.5F;
    /** The core takes 4; the design says 6. */
    public static final float BARRAGE_EXTRA_STAMINA_PER_TICK = 2;
    public static final int CHARGE_TICKS = 20;
    public static final double SHOCK_RADIUS_BLOCKS = 6;
    public static final double SHOCK_DAMAGE_MIDDLE = 14;
    public static final double SHOCK_DAMAGE_RIM = 7;
    public static final int SHOCK_SOFT_TICKS = 60;
    public static final int SHOCK_RECOVERY_TICKS = 10;
    public static final float SHOCK_STAMINA = 100;
    public static final int SHOCK_COOLDOWN_TICKS = 120;

    // The hand
    public static final int GRAB_TICKS = 60;
    public static final float GRAB_STAMINA_PER_TICK = 5;
    public static final int GRAB_COOLDOWN_TICKS = 80;
    public static final float GRAB_DAMAGE_PER_SECOND = 3;
    public static final int GRAB_HURTS_EVERY_TICKS = 10;
    public static final float GRAB_BROKEN_BY_DAMAGE = 4;
    /** How far the held one may get from the hand before it slips. */
    public static final double GRAB_SLACK_BLOCKS = 1;
    /** How far below the surface the head is taken. */
    public static final double GRAB_UNDER_BLOCKS = 0.1;
    public static final double GRAB_BLOCKS_PER_TICK = 0.15;
    /** What melts by itself near him while he is in the ground. */
    public static final double MELTS_NEAR_BLOCKS = 4;
    public static final float MELTS_NEAR_DAMAGE_PER_SECOND = 1;

    // Drag Under. The ticks count from the moment it goes off: he has dived, they are under, beaten, driven out, over.
    public static final int DRAG_DIVED_TICK = 8;
    public static final int DRAG_UNDER_TICK = 20;
    public static final int DRAG_BEATEN_TICK = 44;
    public static final int DRAG_DRIVEN_TICK = 52;
    public static final int DRAG_TICKS = 64;
    public static final double DRAG_DEPTH_BLOCKS = 2.5;
    public static final float DRAG_UNDER_DAMAGE = 4;
    public static final int DRAG_PUNCHES = 10;
    public static final float DRAG_PUNCH_DAMAGE = 3;
    public static final float DRAG_DRIVEN_DAMAGE = 20;
    /** Up for about five blocks. */
    public static final double DRAG_DRIVEN_BLOCKS_PER_TICK = 0.95;
    public static final float DRAG_FALL_FORGIVEN_BLOCKS = 6;
    public static final float DRAG_BROKEN_BY_DAMAGE = 8;
    public static final double DRAG_ASIDE_BLOCKS = 0.9;
    /** Where the hands of the clip meet the ankles: so far aside, so deep when he takes hold, so far below their feet once they are under. */
    public static final double DRAG_GRIP_ASIDE_BLOCKS = 0.4;
    public static final double DRAG_DIVE_BLOCKS = 1.55;
    public static final double DRAG_PULL_BLOCKS = 1.15;
    public static final double DRAG_BELOW_BLOCKS = 1.5;
    public static final double DRAG_SHAKEN_BLOCKS = 0.15;
    public static final float DRAG_STAMINA = 450;
    public static final int DRAG_COOLDOWN_TICKS = 600;

    // What he spits
    public static final int STONES = 3;
    public static final int STONES_FOR_EACH = 2;
    public static final float STONES_APART_DEGREES = 2;
    public static final float STONE_DAMAGE = 3;
    public static final double STONE_RANGE_BLOCKS = 24;
    public static final double STONE_BLOCKS_PER_TICK = 1.6;
    /** How near a shot has to pass to be met, and how wide it may be to be turned back. */
    public static final double STONE_MEETS_BLOCKS = 0.4;
    public static final double STONE_TURNS_UP_TO_BLOCKS = 0.75;
    public static final float SPIT_STAMINA = 15;
    public static final int SPIT_COOLDOWN_TICKS = 10;
    public static final int SPIT_RECOVERY_TICKS = 4;

    public static final int SPIKES = 12;
    public static final int SPIKES_FOR_EACH = 3;
    public static final float SPIKE_DAMAGE = 7;
    public static final double SPIKES_AIM_BLOCKS = 20;
    public static final double SPIKES_RADIUS_BLOCKS = 4;
    /** They are down a second and a half after he spat: so long up there, and so long falling. */
    public static final int SPIKES_WAIT_TICKS = 20;
    public static final int SPIKES_FALL_TICKS = 10;
    public static final double SPIKES_HIGH_BLOCKS = 16;
    public static final int SPIKES_STAND_TICKS = 60;
    public static final float SPIKES_STAMINA = 150;
    public static final int SPIKES_COOLDOWN_TICKS = 240;
    public static final int SPIKES_RECOVERY_TICKS = 10;

    // What he hears
    public static final double HEARS_BLOCKS = 16;
    public static final double HEARS_IN_GROUND_BLOCKS = 32;
    public static final float LISTEN_STAMINA_PER_TICK = 1;
    public static final double DEAFENED_WITHIN_BLOCKS = 8;
    public static final int DEAF_TICKS = 200;
    public static final int HEARD_RING_TICKS = 20;

    // Soft ground
    public static final double SOFT_RADIUS_BLOCKS = 8;
    public static final int SOFTEN_COOLDOWN_TICKS = 20;
    public static final float SOFTEN_STAMINA = 20;
    public static final float SOFT_STAMINA_PER_TICK = 1;
    public static final float IN_GROUND_STAMINA_PER_TICK = 4;
    /** The ground hardens once its wearer has been off it for this long. */
    public static final int OFF_GROUND_TICKS = 40;
    public static final double SWIM_BLOCKS_PER_TICK = 0.4;
    public static final double SWIM_VERTICAL_BLOCKS_PER_TICK = 0.25;
    public static final int SWIM_SOUND_EVERY_TICKS = 10;

    public static final double SINK_SHARE_OF_HEIGHT = 0.5;
    public static final double SINK_MAX_BLOCKS = 0.9;
    public static final double SINK_BLOCKS_PER_TICK = 0.06;
    public static final double RISE_BLOCKS_PER_TICK = 0.1;
    /** What is left of the walking speed of somebody who has sunk. */
    public static final double SUNK_WALK_SHARE = 0.4;
    public static final int CLIMB_TICKS = 20;
    public static final int CLIMBED_OUT_TICKS = 40;

    // Things that lie on it
    public static final double ITEM_SINK_BLOCKS_PER_TICK = 0.03;
    /** How far below the surface the upper side of a thing comes to rest: its picture stands this much higher than its box. */
    public static final double ITEM_UNDER_BLOCKS = 0.5;

    // The domain. How long it lasts is in OasisConfig.
    public static final int DOMAIN_SIDE_BLOCKS = 40;
    /** How far above and below its middle it reaches. */
    public static final int DOMAIN_UP_BLOCKS = 16;
    public static final int DOMAIN_DOWN_BLOCKS = 8;
    public static final int DOMAIN_CHARGE_TICKS = 100;
    public static final int DOMAIN_RECOVERY_TICKS = 10;
    public static final float DOMAIN_STAMINA = 400;
    public static final int DOMAIN_COOLDOWN_TICKS = 1200;
    /** How far below the surface the eyes are taken. */
    public static final double DOMAIN_UNDER_BLOCKS = 0.1;
    /** How far above it they are while a player holds the key for jumping. */
    public static final double DOMAIN_HEAD_OUT_BLOCKS = 0.25;
    /** The wearer's own side sinks this deep in it, and that is all it feels. */
    public static final double DOMAIN_OWN_SIDE_BLOCKS = 0.15;
    /** Each time the air is gone, as often as under water: once a second. */
    public static final float DOMAIN_SMOTHER_DAMAGE = 2;

    // Buildings in it
    public static final int BUILDING_STEP_TICKS = 200;
    public static final int BUILDING_HEIGHT_BLOCKS = 16;
    /** Written in one tick, in one domain, down and up. */
    public static final int BUILDING_WRITES_PER_TICK = 400;

    // Liquefied things
    public static final int LIQUEFY_ITEMS = 5;
    public static final int LIQUEFY_COOLDOWN_TICKS = 10;
    public static final float LIQUEFIED_DAMAGE_FACTOR = 0.5F;
    /** Added to the wear of each blow. */
    public static final int LIQUEFIED_EXTRA_WEAR = 2;

    // Melting
    public static final int MELT_STEPS = 5;
    /** One step wears off after each of these. */
    public static final int MELT_STEP_TICKS = 100;
    public static final double MELT_HEALTH_SHARE_PER_STEP = 0.08;
    public static final double MELT_MINING_SHARE_PER_STEP = 0.15;
    /** Of the whole durability of each piece of armour, and never the last of it. */
    public static final double MELT_ARMOR_WEAR_SHARE = 0.05;
    /** So often at most does the guard melt the same one. */
    public static final int GUARD_MELTS_EVERY_TICKS = 10;

    // Loud sounds
    public static final double EARS_WITHIN_BLOCKS = 10;
    public static final int EARS_COOLDOWN_TICKS = 40;
    /** From more health than this a burst leaves this much; at this or less it kills. */
    public static final float EARS_LEAVE_HEALTH = 1;
    public static final double EARS_THROWN_BLOCKS_PER_TICK = 0.6;

    /** Whoever has more Hamon than this is not taken by the ground. */
    public static final float HAMON_STANDS_ON_TOP_ENERGY = 200;

    private OasisSpec() {}
}
