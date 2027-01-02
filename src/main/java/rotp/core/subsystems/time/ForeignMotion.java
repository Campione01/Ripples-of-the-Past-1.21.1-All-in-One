package rotp.core.subsystems.time;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;

import rotp.core.core.JojoMod;

/**
 * Another mod's own movement of a field player, put on the film. Such a mod reads and writes the velocity, pushes the
 * player or moves it outside travel, once a tick, in vanilla's units and as if each tick were a vanilla tick. While the
 * player's field rate r is not 1, a read gets the vertical velocity in vanilla units and a write is taken back into the
 * field's. What the mod does every tick it does at each vanilla tick the field tick holds: a horizontal set is set again
 * at each later vanilla tick of the travel, a horizontal push pushes at each; a vertical set moves r times as far and
 * leaves the velocity one vanilla tick of gravity and drag makes of it, ready for the next; a vertical push gives r
 * times the velocity before the move and the rest of r squared times with gravity. A write that adds the same to the
 * velocity each tick is a push; one that writes the same value, or anything else, a set. A move every tick goes r times
 * as far. The first of each is an impulse: horizontal as it is, vertical at the power that rises as high as vanilla's
 * ({@link TimeFlowPlayerActions#verticalInMotionUnits}), a move as it is. When a push comes again in the next tick, the
 * velocity takes what the first tick's later vanilla ticks would have pushed. In a glide slower than vanilla, a tick
 * holds a share of a vanilla tick, and of its push.
 * <p>
 * The core, the mods that depend on it and vanilla know the film themselves and pass untouched; so does whatever happens
 * inside travel, in another entity's tick (a mount, a mob, a contraption) or in a block entity's. The caller is the first
 * frame under the movement method and its own overloads, past the core's handlers and the mixin handlers that only hand
 * on a call they wrap.
 */
@ApiStatus.Internal
public final class ForeignMotion {
	private static final int SET_HORIZONTAL = 0;
	private static final int SET_VERTICAL = 1;
	private static final int ADD_HORIZONTAL = 2;
	private static final int ADD_VERTICAL = 3;
	private static final int MOVE = 4;
	private static final int KINDS = 5;
	// What a vanilla tick keeps of a velocity: a glide's horizontal and vertical, the air's horizontal.
	private static final double GLIDE_KEEP = 0.99;
	private static final double GLIDE_VERTICAL_KEEP = 0.98;
	private static final double AIR_KEEP = (double) 0.91F;
	private static final String WRAPPED = "$mixinextras$wrapped";
	private static final String BRIDGE = "mixinextras$bridge$";
	private static final String RENAMED = "_$md$";
	private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
	private static final Map<String, Boolean> AWARE_MODS = new ConcurrentHashMap<>();
	private static long stackWalks;
	private static final ClassValue<Boolean> AWARE_CLASSES = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> type) {
			ModList mods = ModList.get();
			return mods != null && awareModule(type.getModule().getName(), mods.getModFiles());
		}
	};

	private ForeignMotion() {}

	/** Implemented by Player. */
	public interface Tracked {
		State jojo_ripples$foreignMotion();
	}

	/**
	 * Implemented by Level: the entity whose tick (Level.guardEntityTick) runs in it, null for none, and whether its block
	 * entities tick. Each level ticks on its own thread.
	 */
	public interface TickContext {
		Entity jojo_ripples$tickingEntity();

		boolean jojo_ripples$tickingBlockEntities();
	}

	/** A write of one axis group, horizontal or vertical: its tick, the value written, and what it added to the velocity. */
	private static final class Write {
		private long tick = Long.MIN_VALUE;
		private double a;
		private double b;
		private double addA;
		private double addB;
		private long previousTick = Long.MIN_VALUE;
		private double previousA;
		private double previousB;
		private double previousAddA;
		private double previousAddB;

		private void note(long now, double valueA, double valueB, double addedA, double addedB) {
			if (tick != now) {
				previousTick = tick;
				previousA = a;
				previousB = b;
				previousAddA = addA;
				previousAddB = addB;
				tick = now;
			}
			a = valueA;
			b = valueB;
			addA = addedA;
			addB = addedB;
		}

		private boolean sameValue() {
			return previousTick == tick - 1 && !changed(a, previousA) && !changed(b, previousB);
		}

		private boolean sameAddition() {
			return previousTick == tick - 1 && !changed(addA, previousAddA) && !changed(addB, previousAddB);
		}
	}

	/**
	 * A player's rate for the tick, its travel, what other mods did to its motion in this tick and the one before, and
	 * what they do every tick, held for the tick's travel.
	 */
	public static final class State {
		// Not known before the player's first tick or write: nothing to convert then.
		private float rate = Float.NaN;
		private long tick;
		private int travelDepth;
		private final long[] seen = new long[KINDS];
		private final boolean[] sustained = new boolean[KINDS];
		private final Write horizontal = new Write();
		private final Write vertical = new Write();
		// A vertical push's first tick, given as an impulse: the push in vanilla units and the world velocity it gave,
		// in a glide or not.
		private long liftStart = Long.MIN_VALUE;
		private double liftStartPush;
		private double liftStartGiven;
		private boolean liftStartGliding;
		// A horizontal push's or write's first tick, given once: what it added, in vanilla units.
		private long pushStart = Long.MIN_VALUE;
		private double pushStartX;
		private double pushStartZ;
		private long heldTick = Long.MIN_VALUE;
		private boolean holdsSet;
		private double setX;
		private double setZ;
		private double pushX;
		private double pushZ;
		private boolean holdsSetY;
		private double setY;
		private double lift;
		// The kept vertical velocity another mod last read in vanilla's units, the tick it did and where it read it.
		private long handedTick = Long.MIN_VALUE;
		private double handedFrom;
		private Class<?> handedClass;
		private String handedMethod;
		// Where the call the rules last found another mod's was made.
		private Class<?> callerClass;
		private String callerMethod;

		public State() {
			Arrays.fill(seen, Long.MIN_VALUE);
		}

		// Whether another mod read this kept vertical velocity in vanilla's units in this tick: a value then written as
		// it is kept may be one worked out of what it read.
		private boolean handedOut(double kept) {
			return handedTick == tick && !changed(kept, handedFrom);
		}

		// Whether the call last found another mod's was made where the kept vertical velocity was read.
		private boolean callerRead() {
			return callerClass == handedClass && Objects.equals(callerMethod, handedMethod);
		}

		// Whether the tick before had this kind too: then the mod does it every tick, not once.
		private boolean sustained(int kind) {
			if (seen[kind] != tick) {
				sustained[kind] = seen[kind] == tick - 1;
				seen[kind] = tick;
			}
			return sustained[kind];
		}

		private void holdSet(double x, double z) {
			fresh();
			holdsSet = true;
			setX = x;
			setZ = z;
			pushX = 0.0;
			pushZ = 0.0;
		}

		private void holdPush(double x, double z) {
			fresh();
			pushX += x;
			pushZ += z;
		}

		private void holdSetY(double y) {
			fresh();
			holdsSetY = true;
			setY = y;
			lift = 0.0;
		}

		private void holdLift(double y) {
			fresh();
			holdsSetY = false;
			lift += y;
		}

		private void fresh() {
			if (heldTick != tick) {
				clearHeld();
				heldTick = tick;
			}
		}

		// Held in this tick, or at the end of the one before by a mod that acts after travel.
		private boolean holding() {
			return heldTick >= tick - 1 && (holdsSet || holdsSetY || pushX != 0.0 || pushZ != 0.0 || lift != 0.0);
		}

		private void clearHeld() {
			holdsSet = false;
			holdsSetY = false;
			pushX = 0.0;
			pushZ = 0.0;
			lift = 0.0;
		}

		// A vertical push of every tick: r times it before the move (the rest comes with gravity, heldLift; a glide
		// replays it). The series' first tick gave an impulse; the velocity takes what that missed of the first tick.
		private double sustainedLift(LivingEntity entity, double push) {
			holdLift(push);
			double given = push * rate * glideShare(entity, rate);
			if (liftStart == tick - 1) {
				given += liftStartGliding ? liftStartPush * missedPushes(GLIDE_VERTICAL_KEEP, rate) * rate
						: (liftStartPush * rate * rate - liftStartGiven) * MotionTimeScale.airDrag(rate);
			}
			liftStart = Long.MIN_VALUE;
			return given;
		}

		private double firstLift(LivingEntity entity, double base, double push) {
			double given = TimeFlowPlayerActions.verticalInMotionUnits(entity,
					TimeFlowPlayerActions.verticalInVanillaUnits(entity, base) + push) - base;
			// Flying or in a fluid, the velocity is linear in r and its vanilla ticks are not replayed.
			if (!(entity instanceof Player player && player.getAbilities().flying)
					&& !entity.isInFluidType((fluid, height) -> height > 0.0)) {
				liftStart = tick;
				liftStartPush = push;
				liftStartGiven = given;
				liftStartGliding = entity.isFallFlying();
			}
			return given;
		}

		// A horizontal push of every tick, in vanilla units, to add now: what a glide's tick holds of it, and on the
		// series' second tick what the first tick's later vanilla ticks would have left of theirs.
		private Vec3 sustainedPush(LivingEntity entity, double x, double z) {
			holdPush(x, z);
			double share = glideShare(entity, rate);
			double missed = pushStart == tick - 1 ? missedPushes(horizontalKeep(entity), rate) : 0.0;
			pushStart = Long.MIN_VALUE;
			return new Vec3(x * share + pushStartX * missed, 0.0, z * share + pushStartZ * missed);
		}

		private void firstPush(double x, double z) {
			if (pushStart != tick) {
				pushStart = tick;
				pushStartX = 0.0;
				pushStartZ = 0.0;
			}
			pushStartX += x;
			pushStartZ += z;
		}
	}

	/** Player.tick's start: the rate the tick's movement runs at. */
	public static void beginTick(Player player) {
		State state = ((Tracked) player).jojo_ripples$foreignMotion();
		state.tick++;
		state.rate = TimeFlowPlayerActions.motionRate(player);
	}

	public static void enterTravel(Player player) {
		((Tracked) player).jojo_ripples$foreignMotion().travelDepth++;
	}

	/**
	 * The end of the travel that took up what was held. After another mod's vertical set of every tick, a travel in the
	 * air leaves what vanilla's next tick reads: the set less one vanilla tick's gravity, under vanilla's drag. A push
	 * of every tick strong enough to hold the player against a ceiling that stopped it leaves vanilla's rest there.
	 */
	public static void exitTravel(Player player) {
		State state = ((Tracked) player).jojo_ripples$foreignMotion();
		if (--state.travelDepth != 0) {
			return;
		}
		if (state.holding() && state.rate != 1.0F && !player.isFallFlying() && !player.getAbilities().flying
				&& !player.hasEffect(MobEffects.LEVITATION) && !MotionTimeScale.usesFluidTravel(player, true)) {
			double gravity = TimeFlowPlayerActions.vanillaGravity(player, state.rate);
			if (state.holdsSetY) {
				// Vanilla takes Slow Falling's gravity by the velocity the tick moves with.
				if (state.setY <= 0.0 && player.hasEffect(MobEffects.SLOW_FALLING)) {
					gravity = Math.min(gravity, 0.01);
				}
				restAfterTravel(player, (player.verticalCollision ? 0.0 : state.setY) - gravity);
			}
			// Each vanilla tick the push lifts the player into the ceiling again, and the ceiling stops it.
			else if (state.lift > gravity * MotionTimeScale.AIR_DRAG && player.verticalCollision
					&& !player.verticalCollisionBelow) {
				restAfterTravel(player, -gravity);
			}
		}
		state.clearHeld();
	}

	// The vertical velocity a vanilla tick's move and gravity leave, under vanilla's drag, kept as the field keeps it
	private static void restAfterTravel(Player player, double beforeDrag) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, TimeFlowPlayerActions.verticalInMotionUnits(player,
				beforeDrag * MotionTimeScale.AIR_DRAG), motion.z);
	}

	/** Entity.getDeltaMovement's value as another mod reads it. */
	public static Vec3 read(Entity entity, Vec3 value) {
		// The entity first: a velocity read only to be handed on stays untouched, as in vanilla.
		if (!(entity instanceof Player) || value.y == 0.0) {
			return value;
		}
		State state = foreign(entity, "getDeltaMovement", false);
		if (state == null) {
			return value;
		}
		double y = TimeFlowPlayerActions.verticalInVanillaUnits((LivingEntity) entity, value.y);
		if (changed(y, value.y)) {
			state.handedTick = state.tick;
			state.handedFrom = value.y;
			state.handedClass = state.callerClass;
			state.handedMethod = state.callerMethod;
		}
		return new Vec3(value.x, y, value.z);
	}

	/**
	 * Entity.setDeltaMovement's value as another mod writes it, over the velocity it replaces. An axis written as it is
	 * kept, or as another mod reads it, keeps the field's own: a mixin handler of another mod may write back what
	 * vanilla's own code read for it, which is the kept value, not vanilla's units. Where another mod read the kept
	 * vertical velocity in this tick, the same method writing it as it is kept is taken as having worked it out of what
	 * it read: braked to half at half the rate, a fall is written as it is kept.
	 */
	public static Vec3 set(Entity entity, Vec3 current, Vec3 value) {
		// Player first: against an interface an entity lacks, a type check runs through all of the entity's.
		if (!(entity instanceof Player player)) {
			return value;
		}
		Tracked tracked = (Tracked) player;
		boolean sameY = !changed(value.y, current.y);
		// Whose a value read in vanilla's units and written as it is kept is, only the stack tells.
		boolean handed = sameY && tracked.jojo_ripples$foreignMotion().handedOut(current.y);
		if (sameY && !handed && !changed(value.x, current.x) && !changed(value.z, current.z)) {
			return value;
		}
		State state = foreign(entity, "setDeltaMovement", true);
		if (state == null) {
			return value;
		}
		boolean keptY = sameY && !(handed && state.callerRead());
		LivingEntity living = (LivingEntity) entity;
		double x = value.x;
		double z = value.z;
		if (changed(value.x, current.x) || changed(value.z, current.z)) {
			Write write = state.horizontal;
			write.note(state.tick, value.x, value.z, value.x - current.x, value.z - current.z);
			if (!state.sustained(SET_HORIZONTAL)) {
				state.firstPush(write.addA, write.addB);
			}
			else if (!write.sameValue() && write.sameAddition()) {
				Vec3 push = state.sustainedPush(living, write.addA, write.addB);
				x = current.x + push.x;
				z = current.z + push.z;
			}
			else {
				state.pushStart = Long.MIN_VALUE;
				state.holdSet(value.x, value.z);
			}
		}
		double y = current.y;
		double read = keptY ? current.y : TimeFlowPlayerActions.verticalInVanillaUnits(living, current.y);
		// A value read and written back unchanged keeps the field's own, which the round trip could round.
		if (!keptY && changed(value.y, read)) {
			Write write = state.vertical;
			write.note(state.tick, value.y, 0.0, value.y - read, 0.0);
			if (!state.sustained(SET_VERTICAL)) {
				y = current.y + state.firstLift(living, current.y, value.y - read);
			}
			else if (!write.sameValue() && write.sameAddition()) {
				y = current.y + state.sustainedLift(living, write.addA);
			}
			else {
				state.holdSetY(value.y);
				y = value.y * state.rate;
			}
		}
		return new Vec3(x, y, z);
	}

	/**
	 * The velocity a push, addDeltaMovement or moveRelative leaves: {@code added}, the velocity {@code base} with the push
	 * (x, y, z) added, when the push is not another mod's.
	 */
	public static Vec3 add(Entity entity, Vec3 added, Vec3 base, double x, double y, double z, String method) {
		if (!(entity instanceof Player)) {
			return added;
		}
		State state = foreign(entity, method, true);
		if (state == null) {
			return added;
		}
		LivingEntity living = (LivingEntity) entity;
		double pushX = x;
		double pushZ = z;
		if (x != 0.0 || z != 0.0) {
			if (state.sustained(ADD_HORIZONTAL)) {
				Vec3 push = state.sustainedPush(living, x, z);
				pushX = push.x;
				pushZ = push.z;
			}
			else {
				state.firstPush(x, z);
			}
		}
		double lift = 0.0;
		if (y != 0.0) {
			lift = state.sustained(ADD_VERTICAL) ? state.sustainedLift(living, y) : state.firstLift(living, base.y, y);
		}
		return base.add(pushX, lift, pushZ);
	}

	/** Entity.move from another mod outside travel: once as it is, every tick r times as far. */
	public static Vec3 move(Entity entity, MoverType type, Vec3 movement) {
		if (type != MoverType.SELF && type != MoverType.PLAYER || !(entity instanceof Player)) {
			return movement;
		}
		State state = foreign(entity, "move", true);
		return state != null && state.sustained(MOVE) ? movement.scale(state.rate) : movement;
	}

	/** The horizontal push another mod gives every tick, held in the velocity the tick's travel starts with. */
	public static Vec3 heldPush(LivingEntity entity) {
		State state = held(entity);
		return state == null ? Vec3.ZERO : new Vec3(state.pushX, 0.0, state.pushZ);
	}

	/** Whether another mod sets the horizontal velocity every tick. */
	public static boolean holdsSet(LivingEntity entity) {
		State state = held(entity);
		return state != null && state.holdsSet;
	}

	/** The part of another mod's vertical push of every tick that comes with the tick's gravity: (r^2 - r) times it. */
	public static double heldLift(LivingEntity entity) {
		State state = held(entity);
		return state == null ? 0.0 : state.lift * (state.rate * state.rate - state.rate);
	}

	/** At a later vanilla tick of the tick's dry travel: the horizontal velocity another mod sets every tick. */
	public static void replaySet(LivingEntity entity) {
		State state = held(entity);
		if (state != null && state.holdsSet) {
			entity.setDeltaMovement(state.setX, entity.getDeltaMovement().y, state.setZ);
		}
	}

	/** At a later vanilla tick of the tick's dry travel: the horizontal push another mod gives every tick. */
	public static void replayPush(LivingEntity entity) {
		State state = held(entity);
		if (state != null && (state.pushX != 0.0 || state.pushZ != 0.0)) {
			entity.setDeltaMovement(entity.getDeltaMovement().add(state.pushX, 0.0, state.pushZ));
		}
	}

	/** At a later vanilla tick of a glide, in vanilla units: what another mod sets and pushes every tick. */
	public static void replayGlideTick(LivingEntity entity) {
		State state = held(entity);
		if (state == null) {
			return;
		}
		Vec3 motion = entity.getDeltaMovement();
		entity.setDeltaMovement(state.holdsSet ? state.setX : motion.x, state.holdsSetY ? state.setY : motion.y,
				state.holdsSet ? state.setZ : motion.z);
		entity.setDeltaMovement(entity.getDeltaMovement().add(state.pushX, state.lift, state.pushZ));
	}

	private static State held(LivingEntity entity) {
		if (!(entity instanceof Tracked tracked)) {
			return null;
		}
		State state = tracked.jojo_ripples$foreignMotion();
		return state.holding() ? state : null;
	}

	// In a glide slower than vanilla, the share of a vanilla tick a tick holds: its elytra branch runs once for them all.
	private static double glideShare(LivingEntity entity, float rate) {
		return entity.isFallFlying() ? Math.min(1.0, rate) : 1.0;
	}

	// The share of a horizontal velocity each vanilla tick keeps: a glide's, the ground's friction with the air's, the
	// air's. A fluid's travel takes its tick at once and replays no push: none.
	static double horizontalKeep(LivingEntity entity) {
		if (entity.isFallFlying()) {
			return GLIDE_KEEP;
		}
		if (MotionTimeScale.usesFluidTravel(entity, true)) {
			return 0.0;
		}
		if (!entity.onGround()) {
			return AIR_KEEP;
		}
		BlockPos below = entity.getBlockPosBelowThatAffectsMyMovement();
		return entity.level().getBlockState(below).getFriction(entity.level(), below, entity) * AIR_KEEP;
	}

	// What a push in each vanilla tick after the first of a tick at rate r leaves by its end, each kept as above.
	static double missedPushes(double keep, float rate) {
		if (!(rate > 1.0F) || !(keep > 0.0)) {
			return 0.0;
		}
		return keep >= 1.0 ? rate - 1.0 : keep * (1.0 - Math.pow(keep, rate - 1.0)) / (1.0 - keep);
	}

	private static boolean changed(double value, double current) {
		return Math.abs(value - current) > 1.0E-9 * Math.max(1.0, Math.abs(current));
	}

	/**
	 * The player's state when the call is another mod's, made in this context, to be put on the film; else null. A write
	 * takes the rate as it is now: a field that began or ended since the player's tick began counts at once. A read takes
	 * the tick's, or the last write's: before the player's first tick only a write can have moved it.
	 */
	private static State foreign(Entity entity, String method, boolean write) {
		if (!(entity instanceof Player player)) {
			return null;
		}
		Tracked tracked = (Tracked) player;
		State state = tracked.jojo_ripples$foreignMotion();
		if (state.travelDepth > 0) {
			return null;
		}
		if (write) {
			state.rate = TimeFlowPlayerActions.motionRate((LivingEntity) entity);
		}
		if (state.rate == 1.0F || !(state.rate > 0.0F) || !entity.isControlledByLocalInstance()) {
			return null;
		}
		if (inAnotherTick(entity)) {
			return null;
		}
		stackWalks++;
		StackWalker.StackFrame caller = WALKER.walk(frames -> callerFrame(frames, Entity.class, method));
		if (caller == null || !foreignFrame(caller.getDeclaringClass(), caller.getMethodName())) {
			return null;
		}
		state.callerClass = caller.getDeclaringClass();
		state.callerMethod = caller.getMethodName();
		return state;
	}

	// In another entity's tick or the block entities': what moves the player there moves it at the world's rate.
	private static boolean inAnotherTick(Entity entity) {
		return entity.level() instanceof TickContext context && (context.jojo_ripples$tickingBlockEntities()
				|| context.jojo_ripples$tickingEntity() != null && context.jojo_ripples$tickingEntity() != entity);
	}

	/**
	 * A velocity another mod sets once, in vanilla's units, as the field keeps it: as the first tick of {@link #set}, the
	 * horizontal as it is, the vertical at the power that rises as high as vanilla's.
	 */
	public static Vec3 setOnce(LivingEntity entity, Vec3 vanilla) {
		return new Vec3(vanilla.x, TimeFlowPlayerActions.verticalInMotionUnits(entity, vanilla.y), vanilla.z);
	}

	/**
	 * Whether the motion packet a field player's connection sends it now was sent by another mod, which gives the vector
	 * in vanilla's units: as for {@link #set}, outside another entity's tick and the block entities', judged by the frame
	 * that called the connection's send, past vanilla's player list and entity tracker, which only hand it on. Inside the
	 * player's travel too: its client takes the packet outside travel.
	 */
	public static boolean sentByAnotherMod(Player player) {
		if (inAnotherTick(player)) {
			return false;
		}
		stackWalks++;
		return WALKER.walk(ForeignMotion::foreignSender);
	}

	static boolean foreignSender(Stream<StackWalker.StackFrame> stack) {
		Stream<StackWalker.StackFrame> frames = stack.filter(frame -> !handsOnAPacket(frame.getDeclaringClass(),
				frame.getMethodName()));
		StackWalker.StackFrame caller = callerFrame(frames, ServerCommonPacketListenerImpl.class, "send");
		return caller != null && foreignFrame(caller.getDeclaringClass(), caller.getMethodName());
	}

	// Vanilla's methods that only hand a packet on to the players' connections. What vanilla sends a player itself
	// through them is built from the player, never a vector of its own.
	private static boolean handsOnAPacket(Class<?> type, String name) {
		if (type == PlayerList.class) {
			return name.startsWith("broadcast");
		}
		return name.equals("broadcastAndSend") && (type == ChunkMap.TrackedEntity.class || type == ChunkMap.class
				|| type == ServerChunkCache.class || type == ServerEntity.class);
	}

	/** How many stacks the rules have walked: none for a player at vanilla's rate. */
	public static long stackWalks() {
		return stackWalks;
	}

	static boolean foreignCaller(Stream<StackWalker.StackFrame> frames, String method) {
		StackWalker.StackFrame caller = callerFrame(frames, Entity.class, method);
		return caller != null && foreignFrame(caller.getDeclaringClass(), caller.getMethodName());
	}

	// The first frame past the method called and past what only hands the call on: the caller to judge.
	private static StackWalker.StackFrame callerFrame(Stream<StackWalker.StackFrame> frames, Class<?> called,
			String method) {
		boolean reached = false;
		// The frame before came through a MixinExtras Operation: a wrapping handler under it only hands the call on.
		boolean handedOn = false;
		for (Iterator<StackWalker.StackFrame> it = frames.iterator(); it.hasNext();) {
			StackWalker.StackFrame frame = it.next();
			Class<?> type = frame.getDeclaringClass();
			String owner = type.getName();
			if (type == ForeignMotion.class || owner.startsWith("java.") || owner.startsWith("jdk.")
					|| owner.startsWith("sun.") || owner.startsWith("org.spongepowered.")) {
				continue;
			}
			String name = frame.getMethodName();
			if (owner.startsWith("com.llamalad7.mixinextras.") || name.contains(BRIDGE)) {
				handedOn |= reached;
				continue;
			}
			boolean wrapped = name.startsWith(method + WRAPPED);
			if (called.isAssignableFrom(type) && (wrapped || name.equals(method))) {
				reached = true;
				handedOn = wrapped;
				continue;
			}
			if (!reached) {
				continue;
			}
			if (name.startsWith("redirect$")
					|| handedOn && (name.startsWith("wrapOperation$") || name.startsWith("wrapMethod$"))) {
				handedOn = false;
				continue;
			}
			return frame;
		}
		return null;
	}

	private static boolean foreignFrame(Class<?> type, String name) {
		String owner = type.getName();
		if (owner.startsWith("rotp.")) {
			return false;
		}
		if (owner.startsWith("net.minecraft.") || owner.startsWith("com.mojang.") || owner.startsWith("net.neoforged.")) {
			String mod = handlerMod(name);
			return mod != null && !awareMod(mod);
		}
		return !AWARE_CLASSES.get(type);
	}

	/**
	 * The mod of a mixin method merged into a vanilla class, as Mixin names it: a handler, kind$uid$modid$name, whose uid
	 * is the mixin's letters (three or more) and the method's hex digits (three or more); a method of the mixin's own
	 * given a unique name, a lambda among them, md&lt;session&gt;$modid$name$&lt;index&gt;, or with its prefix kept,
	 * name$modid_$md$&lt;session&gt;$&lt;index&gt;; or a unique modid$name. NeoForge registers each mixin config with
	 * its mod's id, which Mixin writes whole.
	 */
	public static String handlerMod(String name) {
		int first = name.indexOf('$');
		if (first <= 0) {
			return null;
		}
		int second = name.indexOf('$', first + 1);
		// A lambda's session can be all letters, as a handler's kind is, and its mod's id can read as a uid.
		if (first == 8 && name.startsWith("md") && hex(name, 2, first)) {
			return second > first + 1 ? name.substring(first + 1, second) : null;
		}
		if (second > 0 && letters(name, 0, first) && handlerUid(name, first + 1, second)) {
			int third = name.indexOf('$', second + 1);
			return third > second + 1 ? name.substring(second + 1, third) : null;
		}
		int renamed = name.indexOf(RENAMED);
		if (renamed > 0) {
			int mod = name.lastIndexOf('$', renamed - 1);
			return mod >= 0 && mod < renamed - 1 ? name.substring(mod + 1, renamed) : null;
		}
		String head = name.substring(0, first);
		ModList mods = ModList.get();
		return mods != null && mods.isLoaded(head) ? head : null;
	}

	private static boolean letters(String name, int from, int to) {
		for (int i = from; i < to; i++) {
			char c = name.charAt(i);
			if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z')) {
				return false;
			}
		}
		return true;
	}

	private static boolean hex(String name, int from, int to) {
		for (int i = from; i < to; i++) {
			if (!hexDigit(name.charAt(i))) {
				return false;
			}
		}
		return true;
	}

	private static boolean hexDigit(char c) {
		return c >= '0' && c <= '9' || c >= 'a' && c <= 'f';
	}

	// Some split of the segment gives three or more lower-case letters, then three or more hex digits.
	private static boolean handlerUid(String name, int from, int to) {
		int lettersEnd = from;
		while (lettersEnd < to && name.charAt(lettersEnd) >= 'a' && name.charAt(lettersEnd) <= 'z') {
			lettersEnd++;
		}
		int hexStart = to;
		while (hexStart > from && hexDigit(name.charAt(hexStart - 1))) {
			hexStart--;
		}
		return Math.max(from + 3, hexStart) <= Math.min(lettersEnd, to - 3);
	}

	/** Whether this class, none of the game's or Java's, is the core's or of a mod that depends on it. */
	public static boolean isAware(Class<?> type) {
		return type.getName().startsWith("rotp.") || AWARE_CLASSES.get(type);
	}

	/** The core itself or a mod that depends on it. */
	public static boolean awareMod(String mod) {
		return AWARE_MODS.computeIfAbsent(mod, id -> {
			if (id.equals(JojoMod.MOD_ID)) {
				return true;
			}
			ModList mods = ModList.get();
			return mods != null && mods.getModContainerById(id).map(container -> dependsOnCore(container.getModInfo()))
					.orElse(false);
		});
	}

	// The core's own file counts only its rotp packages: anything else in it stands in for another mod.
	static boolean awareModule(String module, Iterable<IModFileInfo> files) {
		if (module == null) {
			return false;
		}
		for (IModFileInfo file : files) {
			if (!module.equals(file.moduleName())) {
				continue;
			}
			boolean aware = false;
			for (IModInfo mod : file.getMods()) {
				if (mod.getModId().equals(JojoMod.MOD_ID)) {
					return false;
				}
				aware |= dependsOnCore(mod);
			}
			return aware;
		}
		return false;
	}

	static boolean dependsOnCore(IModInfo mod) {
		for (IModInfo.ModVersion dependency : mod.getDependencies()) {
			if (JojoMod.MOD_ID.equals(dependency.getModId())) {
				return true;
			}
		}
		return false;
	}
}
