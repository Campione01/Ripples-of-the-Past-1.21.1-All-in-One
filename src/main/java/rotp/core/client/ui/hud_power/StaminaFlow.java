package rotp.core.client.ui.hud_power;

import rotp.core.client.ui.hud_power.BarSprites.Shaft;

/**
 * What moves in the stamina bar of the R775 look. In every ordinary state its body lies still: only the end glides after the
 * real amount, by whole columns, and its shape goes with the way it has gone, not with time. In resolve mode the body itself
 * churns, waves run through it and discharges flash in it, until the mode's last seconds calm it.
 *
 * <p>{@link #tick} brings what is so in the game, once per unpaused client tick; {@link #advance} goes on to the frame about
 * to be drawn, and {@link StaminaPaint} paints what is there then. Time is the game's own and stands still with the player.
 * One thread, the render thread. Amounts are shares of the bar, 0 to 1; columns are the trough's, rows its five. Nothing here
 * makes an object after the constructor. Free of the game's classes.
 */
final class StaminaFlow {
	static final int TICK_MILLIS = 50;
	/** For {@link #tick}: no resolve mode, and one whose end is not known. */
	static final int NO_RESOLVE = -1;
	static final int ENDLESS = Integer.MAX_VALUE;

	/** The shown amount closes in on the real one: after this time 37 % of the way are left. */
	private static final double GLIDE_MILLIS = 75;
	/** Under this the way is over: less than a tenth of a column. */
	private static final double THERE_SHARE = 0.0004;
	/** What is lost at once from this share on goes in a slide of its own, fast first and slow at its end. */
	private static final float BIG_LOSS_SHARE = 0.1F;
	static final double BIG_LOSS_MILLIS = 300;
	private static final double BIG_LOSS_POWER = 2.2;
	/** Longer without a frame and the bar shows what is there at once: it was out of sight, or the game hung. */
	private static final double OUT_OF_SIGHT_MILLIS = 500;
	/** Longer frames are worked out in steps, so that a slow machine sees the same. */
	private static final double STEP_MILLIS = 20;

	/** The end takes its shape at rest after so long without a step. */
	static final double REST_MILLIS = 90;
	/** The end takes its next shape after so many columns. */
	static final int SHAPE_COLUMNS = 2;
	/** A fill of this many columns or fewer ends straight: single pixels would be left of it. */
	static final int STRAIGHT_COLUMNS = 3;
	/** How far each row of the end stands out or back, in columns. */
	private static final int[] AT_REST = {0, 0, 0, 0, -1};
	private static final int[][] FALLING = {
			{-1, -1, -2, -1, 0}, {1, 0, -1, -1, -2}, {1, 0, -1, -2, -1}, {0, 0, -1, -2, -2},
			{-2, -1, 0, 0, -1}, {-1, 0, 0, -1, 1}, {0, -1, -2, -2, -1}, {-1, -1, 0, -1, -2}
	};
	private static final int[][] RISING = {
			{0, 1, 1, 0, -1}, {1, 1, 0, 0, -1}, {0, 0, 1, 1, -1}, {1, 0, 1, 0, -1}, {0, 1, 2, 1, 0}, {-1, 1, 1, 1, 0}
	};
	private static final int[][] CHURNING = {{0, 1, 0, 0, -1}, {1, 0, 1, -1, -1}, {0, 1, 1, 0, -1}, {-1, 0, 1, 0, -1}};
	private static final int CHURNING_SHAPE_MILLIS = 130;

	/** The bar cracks further from each of these shares down. */
	private static final float[] CRACK_SHARES = {0.32F, BarLook.LOW_SHARE, 0.15F};
	/** A crack closes so far over the share it opened at: regeneration and use around that share do not open and close it. */
	private static final float HEAL_MARGIN = 0.01F;
	static final double HEAL_GLOW_MILLIS = 100;

	static final double SPARK_MILLIS = 200;
	private static final int ORDINARY_SPARKS = 2;
	static final int SPARKS = 3;
	private static final int DOTS = 6;

	static final double CHARGE_MILLIS = 400;
	static final double FADE_MILLIS = 3000;
	/** What is left of resolve mode's strength at its end. */
	static final float FADED = 0.28F;
	static final double SETTLE_MILLIS = 400;
	/** The metal is iron again at this share of the settling. */
	private static final double IRON_AT = 0.75;
	private static final int WAVES = 3;

	/** A pixel that flies off the end, in columns and rows from the shaft's upper left corner. */
	static final class Spark {
		int column;
		int row;
		int aside;
		int up;
		/** The column whose colour it has. */
		int from;
		boolean gold;
		private double age = SPARK_MILLIS;

		boolean flies() {
			return age < SPARK_MILLIS;
		}

		/** 0 to 3: the quarter of its time it is in, in each of which it has moved on. */
		int quarter() {
			return (int) (age * 4 / SPARK_MILLIS);
		}
	}

	/** A pixel the falling end has left behind. */
	static final class Dot {
		int column;
		int row;
		int from;
		private double age;
		private double life;

		boolean glows() {
			return age < life;
		}

		boolean fades() {
			return age >= life * 0.45;
		}
	}

	/** A wave through the churning body, from the left wall past the right one. */
	static final class Wave {
		private double age;
		private double life;
		float columns;
		/** How many of a colour's five steps it lights the body. */
		float strength;
		float front;
		private boolean struck;

		boolean runs() {
			return age < life;
		}
	}

	private final Spark[] sparks = new Spark[SPARKS];
	private final Dot[] dots = new Dot[DOTS];
	private final Wave[] waves = new Wave[WAVES];

	private boolean started;
	private boolean frozen;
	private long ticks;
	/** The time of the last frame, in game milliseconds since the first tick. */
	private double now;
	private boolean settles = true;

	private float real;
	private double shown;
	private double slideFrom;
	private double slideTo;
	private double slid = BIG_LOSS_MILLIS;

	private Shaft shaft = Shaft.WIDE;
	private boolean calm;
	private int end;
	private int gone;
	private int direction;
	private double restedMillis;
	private int cracks;
	private double healed = HEAL_GLOW_MILLIS;
	private int lost;
	private int sparksOff;

	private boolean resolves;
	private double resolveEnd;
	private double charged = CHARGE_MILLIS;
	private double settled = SETTLE_MILLIS;
	private float settledFrom;
	private float strength;
	private double churned;
	private double nextWave;
	private double nextFlash;
	private int wavesRun;
	private int flashes;
	private int bulge;
	private int flashColumn;
	private int flashColumns;
	private int flashShapes;
	private double flashShapeMillis = 1;
	private double flashAge;
	private int flashSeed;

	StaminaFlow() {
		for (int i = 0; i < SPARKS; i++) {
			sparks[i] = new Spark();
		}
		for (int i = 0; i < DOTS; i++) {
			dots[i] = new Dot();
		}
		for (int i = 0; i < WAVES; i++) {
			waves[i] = new Wave();
		}
	}

	/** A bar that stands at this share, for a preview. */
	static StaminaFlow at(float share) {
		StaminaFlow flow = new StaminaFlow();
		flow.tick(share, NO_RESOLVE, false);
		return flow;
	}

	/**
	 * @param share        the real amount
	 * @param resolveTicks what is left of resolve mode in ticks, {@link #NO_RESOLVE} without it, {@link #ENDLESS} for an end
	 *                     that is not known
	 * @param frozen       whether the player stands still in stopped time: then nothing goes on here, and all of it goes on
	 *                     afterwards from where it stood
	 */
	void tick(float share, int resolveTicks, boolean frozen) {
		this.frozen = frozen && started;
		if (this.frozen) {
			return;
		}
		ticks++;
		if (started && share - real <= -BIG_LOSS_SHARE) {
			slideFrom = shown;
			slideTo = share;
			slid = 0;
		}
		real = share;
		boolean resolve = resolveTicks != NO_RESOLVE;
		if (resolve) {
			resolveEnd = resolveTicks == ENDLESS ? Double.POSITIVE_INFINITY : ((double) ticks + resolveTicks) * TICK_MILLIS;
		}
		if (resolve && !resolves) {
			charged = 0;
			settled = SETTLE_MILLIS;
			strength = goal(ticks * (double) TICK_MILLIS);
			nextWave = 320;
			nextFlash = 420;
		}
		else if (!resolve && resolves) {
			settled = 0;
			settledFrom = strength;
		}
		resolves = resolve;
		started = true;
	}

	/** Forgets the amount, for a Stand that went away: the next one's shows at once. */
	void reset() {
		started = false;
		settles = true;
		resolves = false;
	}

	/** Whether a tick has brought an amount since the start or {@link #reset}. */
	boolean started() {
		return started;
	}

	/**
	 * Goes on to this frame; a second call in one frame does nothing.
	 *
	 * @param shaft       the stamina bar's on this screen
	 * @param partialTick as the game gives it
	 * @param calm        for a player who has the screen's distortion effects off: the amount still glides and the bar still
	 *                    cracks, the rest stands still
	 */
	void advance(Shaft shaft, float partialTick, boolean calm) {
		// in stopped time: the end of the last tick that ran
		double frame = (ticks + (frozen ? 1.0 : partialTick)) * TICK_MILLIS;
		double millis = frame - now;
		this.calm = calm;
		if (settles || shaft != this.shaft || millis > OUT_OF_SIGHT_MILLIS) {
			this.shaft = shaft;
			settles = false;
			now = frame;
			settle();
			return;
		}
		while (millis > 0) {
			double step = Math.min(millis, STEP_MILLIS);
			now += step;
			step(step);
			millis -= step;
		}
		now = Math.max(now, frame);
	}

	/** Everything as if it had been like this for long. */
	private void settle() {
		shown = real;
		slid = BIG_LOSS_MILLIS;
		end = shaft.columns(real);
		direction = 0;
		restedMillis = REST_MILLIS;
		lost = 0;
		healed = HEAL_GLOW_MILLIS;
		charged = CHARGE_MILLIS;
		settled = SETTLE_MILLIS;
		strength = resolves ? goal(now) : 0;
		cracks = resolves ? 0 : cracksAt(shown);
		clearPixels();
		stopChurning();
	}

	private void clearPixels() {
		for (Spark spark : sparks) {
			spark.age = SPARK_MILLIS;
		}
		for (Dot dot : dots) {
			dot.life = 0;
		}
	}

	private void step(double millis) {
		glide(millis);
		int before = end;
		end = shaft.columns((float) shown);
		if (end != before) {
			gone += Math.abs(end - before);
			direction = end < before ? -1 : 1;
			restedMillis = 0;
		}
		else {
			restedMillis += millis;
			if (restedMillis >= REST_MILLIS) {
				direction = 0;
			}
		}
		resolve(millis);
		healed += millis;
		crack();
		for (Spark spark : sparks) {
			spark.age += millis;
		}
		for (Dot dot : dots) {
			dot.age += millis;
		}
		if (calm) {
			clearPixels();
		}
		else if (!gold() && end < before) {
			lose(before - end);
		}
		if (churns()) {
			churn(millis);
		}
		else {
			stopChurning();
		}
	}

	private void glide(double millis) {
		if (slid < BIG_LOSS_MILLIS && real <= shown) {
			slid += millis;
			double left = 1 - Math.min(1, slid / BIG_LOSS_MILLIS);
			shown = slideFrom + (slideTo - slideFrom) * (1 - Math.pow(left, BIG_LOSS_POWER));
			return;
		}
		slid = BIG_LOSS_MILLIS;
		double way = real - shown;
		shown = Math.abs(way) < THERE_SHARE ? real : shown + way * (1 - Math.exp(-millis / GLIDE_MILLIS));
	}

	private void crack() {
		if (gold()) {
			cracks = 0;
			return;
		}
		int at = cracksAt(shown);
		int next = at >= cracks ? at : Math.min(cracks, cracksAt(shown - HEAL_MARGIN));
		if (next < cracks && direction > 0) {
			healed = 0;
		}
		cracks = next;
	}

	private static int cracksAt(double share) {
		int cracks = 0;
		while (cracks < CRACK_SHARES.length && share <= CRACK_SHARES[cracks]) {
			cracks++;
		}
		return cracks;
	}

	/** Now and then a pixel or two stay a moment where the end was; every 10 to 14 columns a spark flies off it. */
	private void lose(int columns) {
		int inner = shaft.inner();
		int chance = StaminaNoise.hash(gone * 31 + 17);
		if (StaminaNoise.pick(chance, 5) == 0 && end > 4 && end < inner - 1) {
			int count = 1 + (chance >>> 4 & 1);
			for (int i = 0; i < count; i++) {
				Dot dot = oldest();
				dot.column = Math.min(inner - 1, end + i);
				dot.row = 1 + (StaminaNoise.hash(chance + i * 41) >>> 2) % 3;
				dot.from = end - 1;
				dot.age = 0;
				dot.life = 90 + StaminaNoise.pick(StaminaNoise.hash(chance + i * 59), 55);
			}
		}
		lost += columns;
		int due = columnsToSpark();
		while (lost >= due) {
			lost -= due;
			sparksOff++;
			if (end > 6 && end < inner - 1) {
				spark(ORDINARY_SPARKS, 0, -1, 1, 1, false);
			}
			due = columnsToSpark();
		}
	}

	private int columnsToSpark() {
		return 10 + StaminaNoise.pick(StaminaNoise.hash(sparksOff * 97 + 5), 5);
	}

	private Dot oldest() {
		Dot oldest = dots[0];
		for (Dot dot : dots) {
			if (dot.life - dot.age < oldest.life - oldest.age) {
				oldest = dot;
			}
		}
		return oldest;
	}

	/** Off the end, unless {@code most} are flying. {@code past}: columns past the end; {@code row}: from the shaft's upper edge. */
	private void spark(int most, int past, int row, int aside, int up, boolean gold) {
		int flying = 0;
		Spark free = null;
		for (Spark spark : sparks) {
			if (spark.flies()) {
				flying++;
			}
			else {
				free = spark;
			}
		}
		if (free == null || flying >= most) {
			return;
		}
		free.column = BarSprites.RIM + end + past;
		free.row = row;
		free.aside = aside;
		free.up = up;
		free.from = end - 1;
		free.gold = gold;
		free.age = 0;
	}

	private void resolve(double millis) {
		charged += millis;
		if (resolves) {
			// a Resolve made longer in its last seconds grows back instead of jumping
			float most = (float) (millis / SETTLE_MILLIS);
			strength += Math.max(-most, Math.min(most, goal(now) - strength));
		}
		else {
			settled = Math.min(SETTLE_MILLIS, settled + millis);
			strength = settledFrom * (float) (1 - settled / SETTLE_MILLIS);
		}
	}

	/** Resolve mode's strength then: whole, or in its last three seconds less and less. */
	private float goal(double at) {
		double left = Math.max(0, resolveEnd - at);
		return left >= FADE_MILLIS ? 1 : (float) (1 - (1 - FADED) * (1 - left / FADE_MILLIS));
	}

	private boolean fades() {
		return !resolves || resolveEnd - now < FADE_MILLIS;
	}

	private void stopChurning() {
		bulge = 0;
		flashShapes = 0;
		nextWave = 320;
		nextFlash = 420;
		for (Wave wave : waves) {
			wave.life = 0;
		}
	}

	private void churn(double millis) {
		churned += millis * (0.35 + 0.65 * strength);
		int inner = shaft.inner();
		bulge = 0;
		for (Wave wave : waves) {
			if (!wave.runs()) {
				continue;
			}
			wave.age += millis;
			wave.front = (float) ((inner + 16) * (1 - Math.pow(1 - Math.min(1, wave.age / wave.life), 1.85)));
			if (wave.runs() && end > 4 && end < inner) {
				strike(wave);
			}
		}
		if (charged < CHARGE_MILLIS) {
			return;
		}
		boolean fades = fades();
		if (strength > 0.25F && (nextWave -= millis) <= 0) {
			wave(fades);
		}
		flashAge += millis;
		if (strength > 0.3F && end >= 24 && (nextFlash -= millis) <= 0) {
			flash(fades);
		}
	}

	/** Where a wave meets the end, the end swells and throws one or two sparks. */
	private void strike(Wave wave) {
		float past = wave.front - end;
		if (past < 0) {
			return;
		}
		bulge = Math.max(bulge, past < 6 ? 2 : past < 15 ? 1 : 0);
		if (wave.struck) {
			return;
		}
		wave.struck = true;
		if (strength > 0.35F) {
			int chance = StaminaNoise.hash((int) (long) now * 17 + wavesRun);
			spark(SPARKS, 1, -1, 1, 1, true);
			if ((chance & 1) == 0) {
				spark(SPARKS, 2, 1 + StaminaNoise.pick(chance, 3), 2, 0, true);
			}
		}
	}

	private void wave(boolean fades) {
		int chance = StaminaNoise.hash(++wavesRun * 131 + 29);
		nextWave = fades ? 1250 + (chance >>> 22) % 700 : 700 + (chance >>> 22) % 701;
		for (Wave wave : waves) {
			if (!wave.runs()) {
				wave.age = 0;
				wave.life = 900 + (chance >>> 6) % 651;
				wave.columns = 24 + StaminaNoise.pick(chance, 20);
				wave.strength = (1.05F + (chance >>> 16) % 40 / 100F) * (fades ? 0.6F : 1);
				wave.front = 0;
				wave.struck = false;
				return;
			}
		}
	}

	private void flash(boolean fades) {
		flashSeed = StaminaNoise.hash(++flashes * 197 + 43);
		int longest = Math.min(fades ? 22 : StaminaPaint.LONGEST_FLASH, Math.max(14, end - 10));
		flashColumns = 14 + StaminaNoise.pick(flashSeed, longest - 13);
		flashColumn = 3 + (flashSeed >>> 8) % Math.max(1, end - flashColumns - 6);
		flashShapes = 2 + (flashSeed >>> 16) % 3;
		flashShapeMillis = 30 + (flashSeed >>> 20) % 21;
		flashAge = 0;
		nextFlash = fades ? 950 + (flashSeed >>> 24) % 650 : 400 + (flashSeed >>> 24) % 601;
	}

	/** The amount shown. */
	float share() {
		return (float) shown;
	}

	/** The shaft it was last worked out for. */
	Shaft shaft() {
		return shaft;
	}

	/** How many columns are filled. */
	int end() {
		return end;
	}

	/** Where that row's fill ends: the columns before it are filled. */
	int end(int row) {
		int inner = shaft.inner();
		return end == 0 || end == inner ? end : Math.max(1, Math.min(inner, end + stand(row)));
	}

	/** How many columns the end stands out in that row, less than 0 for back. */
	int stand(int row) {
		if (calm || end <= STRAIGHT_COLUMNS || end >= shaft.inner()) {
			return 0;
		}
		if (churns()) {
			return CHURNING[(int) (now / CHURNING_SHAPE_MILLIS) % CHURNING.length][row] + swell(row);
		}
		int[][] shapes = direction < 0 ? FALLING : RISING;
		return direction == 0 ? AT_REST[row] : shapes[gone / SHAPE_COLUMNS % shapes.length][row];
	}

	private int swell(int row) {
		return row == 1 || row == 2 ? bulge : row == 4 ? 0 : Math.max(0, bulge - 1);
	}

	/** -1 while the end falls, 1 while it rises, 0 at rest. */
	int direction() {
		return direction;
	}

	/** Whether a wave swells the end now. */
	boolean swells() {
		return bulge > 0;
	}

	/** 0: one piece; 1 to 3: cracked at the marks, further each time, and the trough notched there. */
	int cracks() {
		return cracks;
	}

	/** Whether it is so low that its emblem turns red: from {@link BarLook#LOW_SHARE} down. */
	boolean low() {
		return cracks >= 2;
	}

	/** Since a crack closed, more than {@link #HEAL_GLOW_MILLIS} when that is over. */
	double healedMillis() {
		return healed;
	}

	/** Whether the metal shows resolve mode: a moment longer than the mode lasts. */
	boolean gold() {
		return resolves || settled < SETTLE_MILLIS * IRON_AT;
	}

	/** Whether the body churns, so that the values from here on count. */
	boolean churns() {
		return gold() && !calm && strength > 0.001F;
	}

	/** 0 to 1: how much of the churning shows over the still body. */
	float strength() {
		return strength;
	}

	/** How far the churning has gone on, in milliseconds at its full pace. */
	double churnedMillis() {
		return churned;
	}

	/** At the start of resolve mode: the column up to which the body churns already; infinity once all of it does. */
	float charge() {
		return charged >= CHARGE_MILLIS ? Float.POSITIVE_INFINITY
				: (float) ((shaft.inner() + 8) * (1 - Math.pow(1 - charged / CHARGE_MILLIS, 1.8)));
	}

	/** The waves, of which those count that run. */
	Wave[] waves() {
		return waves;
	}

	/** Whether a discharge flashes: at {@link #flashColumn} and the {@link #flashColumns} from there on, by {@link #flashSeed}. */
	boolean flashes() {
		return flashAge < flashShapes * flashShapeMillis;
	}

	int flashColumn() {
		return flashColumn;
	}

	int flashColumns() {
		return flashColumns;
	}

	/** What its shape comes from: another one two to four times in its life. */
	int flashSeed() {
		return flashSeed + (int) (flashAge / flashShapeMillis) * 997;
	}

	/** The light on the upper rim, a column of the shaft that moves on by one in {@code millis}, from the left end to the right. */
	int rimLight(int millis) {
		return 2 + (int) (now / millis) % (shaft.length - 6);
	}

	/** The sparks, of which those count that fly. */
	Spark[] sparks() {
		return sparks;
	}

	/** The pixels left behind, of which those count that glow. */
	Dot[] dots() {
		return dots;
	}
}
