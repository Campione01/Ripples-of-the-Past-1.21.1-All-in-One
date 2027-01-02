package rotp.core.gametest;

/** Gametest batch names. */
final class GameTestBatches {
	/**
	 * A batch runs its tests side by side (8 per row, 6 blocks apart, up to 50) and batches run one after another.
	 * A time stop started by another test of the same batch (1-2 chunks around it, held for several ticks) freezes
	 * every test cell it covers: a frozen user's action does not tick and a frozen target does not tick. Tests that
	 * need their user, action or target to tick in normal time run in this batch, which starts no time stop.
	 * The default (unnamed) batch is time-stop-free: every test that puts a TimeStopState instance or starts
	 * TimeStopAbility (via tryPutInstance, startTimeStopAfterHold or new TimeStopState.Instance) must instead
	 * carry batch = GameTestBatches.TIME_STOP or its specifically pinned isolated batch, so it cannot freeze a
	 * neighbour cell in the default batch.
	 * GameTestBatchSourcePinGameTests checks this rule.
	 */
	static final String NO_TIME_STOP = "jojo_ripples_no_time_stop";

	/**
	 * Batch for tests that put a TimeStopState instance or start TimeStopAbility; keeps them off the default batch.
	 * Its tests share the level's time stops, so none of them may keep a stop over its test cells past the tick that
	 * put it: a stop held there through later ticks froze the neighbour cells' mobs and beams, which then failed
	 * depending on where the random test grid fell. A test that holds its stop in place runs in an exact batch of its
	 * own; one that only needs a stop to run its course moves it far away (TimeStopState.Instance.withArea).
	 */
	static final String TIME_STOP = "jojo_ripples_time_stop";

	/**
	 * Batch for tests that put an absolute stop over their own cells. The start of an absolute stop drops the held keys,
	 * queued presses and pending double presses of every entity it holds, and that loss outlasts the stop: one put and
	 * ended in the same tick in TIME_STOP still wiped a neighbour cell's first press, depending on where the random test
	 * grid fell. Only such tests run here, each one within its own tick, so none of them waits on an input another one
	 * drops. A test that moves its absolute stop far from every test cell (TimeStopState.Instance.withArea) stays in
	 * TIME_STOP; one that builds its stop on a far chunk runs here too: the source pin cannot see where that chunk is.
	 */
	static final String ABSOLUTE_TIME_STOP = "jojo_ripples_absolute_time_stop";

	/** The heavy-pulse suite needs normal-time inputs between its own stopped-target cases. */
	static final String DETACHED_HEAVY_TIME_STOP = "jojo_ripples_detached_heavy_time_stop";

	/** The frozen boat's stop stays over its cell until The World's heavy punch lands. */
	static final String HELD_TIME_STOP_BOAT = "jojo_ripples_held_time_stop_boat";

	/** The eye beam scenes hold their stops over their cells for several ticks, one scene at a time. */
	static final String HELD_TIME_STOP_EYE_BEAM = "jojo_ripples_held_time_stop_eye_beam";

	// What stopped time does to the world: each cell holds its own circuit until the last covering stop ends.
	static final String WORLD_RANDOM_TICKS = "jojo_ripples_time_stop_world_random_ticks";
	static final String WORLD_RANGE_COST = "jojo_ripples_time_stop_range_cost";
	static final String WORLD_DIRTY_DATA = "jojo_ripples_time_stop_dirty_data";
	static final String WORLD_VIEWER_LEFT = "jojo_ripples_time_stop_viewer_left";
	static final String WORLD_START_END_COST = "jojo_ripples_time_stop_start_end_cost";
	static final String WORLD_PISTONS = "jojo_ripples_time_stop_world_pistons";
	static final String WORLD_LEVER = "jojo_ripples_time_stop_world_lever";
	static final String WORLD_BUTTON = "jojo_ripples_time_stop_world_button";
	static final String WORLD_BUILDING = "jojo_ripples_time_stop_world_building";
	static final String WORLD_ENDS = "jojo_ripples_time_stop_world_ends";
	static final String WORLD_MOVEMENT_GRANTS = "jojo_ripples_time_stop_movement_grants";
	static final String WORLD_QUEUE = "jojo_ripples_time_stop_world_queue";

	/** The stop GameTestTimeStops holds with no user stays over its cells for several ticks. */
	static final String HELD_TIME_STOP_NO_USER = "jojo_ripples_held_time_stop_no_user";

	/** The world-history rewind beside two stops held over its cells; a whole-world rewind acts on every level. */
	static final String HELD_TIME_STOP_WORLD_HISTORY = "jojo_ripples_world_history_time_stop";

	/** The same rewind behind a creature that turned in a stop held over its cells. */
	static final String HELD_TIME_STOP_TURNING = "jojo_ripples_creature_turning_time_stop";

	/** A fate ledger's node waiting for a subject that a held stop keeps frozen over its cells. */
	static final String HELD_TIME_STOP_FATE_LEDGER = "jojo_ripples_fate_ledger_time_stop";
	static final String HELD_TIME_STOP_FATE_WINDOW = "jojo_ripples_fate_window_time_stop";
	static final String HELD_TIME_STOP_FATE_DODGE = "jojo_ripples_fate_dodge_time_stop";
	static final String HELD_TIME_STOP_FATE_HIT = "jojo_ripples_fate_hit_time_stop";

	/** The world-history rewind beside a stop a creature keeps up over its cells. */
	static final String KEPT_UP_TIME_STOP_WORLD_HISTORY = "jojo_ripples_world_history_kept_up_time_stop";

	/** A place that goes back to a moment while a stop is held over it from before the moment to after the write. */
	static final String HELD_TIME_STOP_AREA_HISTORY = "jojo_ripples_area_history_time_stop";

	/** The scene takes its listed players out at its end, and the last one to leave ends every stop of every level. */
	static final String TIME_STOP_SOUL_RESPAWN = "jojo_ripples_soul_respawn_time_stop";

	/** The plants' meadow under fast time: its stop reaches four chunks round it, over the cells beside. */
	static final String TIME_STOP_NATURAL_FLORA = "jojo_ripples_natural_flora_time_stop";

	/** The arms' mode charges a time stop while an arm rests, some ticks after its blow. */
	static final String TIME_STOP_ARMS_MODE = "jojo_ripples_arms_mode_time_stop";

	/** A cart's rider gets off some ticks after the stop began, and the cart waits in it for some more. */
	static final String TIME_STOP_MOVING_CART = "jojo_ripples_moving_cart_time_stop";

	/** A level's tick rates act on the whole level, so the test that sets them runs alone. */
	static final String LEVEL_TICK_RATES = "jojo_ripples_level_tick_rates";

	/** The motion-rate scenes build columns and ladders above their cells and time their pigs to the tick. */
	static final String MOTION_TIME_RATES = "jojo_ripples_motion_time_rates";

	private GameTestBatches() {}
}
