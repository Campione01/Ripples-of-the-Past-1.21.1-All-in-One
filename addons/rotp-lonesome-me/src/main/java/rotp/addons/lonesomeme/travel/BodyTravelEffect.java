package rotp.addons.lonesomeme.travel;

import java.util.Arrays;

import javax.annotation.Nullable;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;

/** A single, server-admitted journey owned by the caster's Stand effect map. */
public final class BodyTravelEffect extends StandEffectInstance {
	public static final int SPLIT_TICKS = 8;
	public static final int REASSEMBLE_TICKS = 8;
	public static final int PIECES = 6;
	private static final float PIECE_STAGGER = 0.35F;
	private static final ResourceLocation STAND_ID = ResourceLocation.fromNamespaceAndPath("rotp_lonesomeme", "oh_lonesome_me");
	private static final double MIN_ROPE_DISTANCE = 2.5;
	private static final double MIN_SPEED = 0.2;
	private static final double MAX_SPEED = 4.0;
	private static final int MAX_TRAVEL_TICKS = 4096;
	private static final double MAX_FRAME_DISPLACEMENT_SQR = (MAX_SPEED + 2.0) * (MAX_SPEED + 2.0);
	private static final double COLLISION_QUERY_MARGIN = 1.000001;
	// The parts hang three quarters of a block from pivots one block over the feet, so this has the middle of them on the rope.
	private static final Vec3 FEET_FROM_ROPE = new Vec3(0.0, -0.625, 0.0);
	private static final double JOIN_ROPE_BLOCKS = 1.5;
	private static final double LIFT_STEP_BLOCKS = 0.25;
	private static final int LIFT_STEPS = 6;
	private static final int LIFT_SMOOTHING_POINTS = 2;

	private Vec3 feetStart = Vec3.ZERO;
	private Vec3 feetEnd = Vec3.ZERO;
	// null for a dodge, which is no journey along the rope
	private @Nullable RopePath path;
	private Vec3 lastSafe = Vec3.ZERO;
	private float yaw;
	private int travelTicks = 4;
	private boolean configured;
	private boolean recovering;
	private boolean completed;
	private boolean captured;
	private boolean restored;
	private boolean previousNoGravity;
	private boolean previousNoPhysics;
	private float previousFallDistance;
	private @Nullable ResourceLocation dimension;
	private @Nullable ServerLevel originLevel;

	public BodyTravelEffect(EntityCustomEffectType<?> type) {
		super(type);
	}

	/**
	 * The caller has already resolved the caster's exact attached rope and verified its block anchor. {@code rope} is how it
	 * lies, from the hand to the hook, two points at least; the speed is in blocks per tick. Server side.
	 */
	public static ConditionCheck begin(LivingEntity user, Vec3[] rope, BlockPos anchor, Direction face, double speed) {
		if (!(user.level() instanceof ServerLevel level) || !loadedChunk(level, anchor.getX(), anchor.getZ())) {
			return ConditionCheck.NEGATIVE;
		}
		double y = switch (face) {
			case UP -> anchor.getY() + 1.0;
			case DOWN -> anchor.getY() - user.getBbHeight();
			default -> anchor.getY();
		};
		Vec3 proposed = new Vec3(anchor.getX() + 0.5 + face.getStepX() * 0.85, y,
				anchor.getZ() + 0.5 + face.getStepZ() * 0.85);
		return beginAt(user, level, rope, true, proposed, speed);
	}

	/** The same for a rope whose living anchor the caller has verified. */
	public static ConditionCheck begin(LivingEntity user, Vec3[] rope, LivingEntity anchor, double speed) {
		if (!(user.level() instanceof ServerLevel level) || anchor == user || anchor.level() != level || !anchor.isAlive()) {
			return ConditionCheck.NEGATIVE;
		}
		Vec3 towardUser = new Vec3(user.getX() - anchor.getX(), 0.0, user.getZ() - anchor.getZ());
		towardUser = towardUser.lengthSqr() > 1.0E-4 ? towardUser.normalize() : new Vec3(0.0, 0.0, 1.0);
		Vec3 proposed = anchor.position().add(towardUser.scale(anchor.getBbWidth() * 0.5 + 0.8));
		return beginAt(user, level, rope, true, proposed, speed);
	}

	/** Two blocks towards the hook in a straight line, whatever way the rope hangs. */
	public static boolean beginCreatureDodge(LivingEntity user, Vec3 hand, Vec3 tip) {
		if (!(user.level() instanceof ServerLevel level)) return false;
		Vec3 direction = tip.subtract(hand).multiply(1.0D, 0.0D, 1.0D).normalize();
		return direction.lengthSqr() > 0.0D && beginAt(user, level, new Vec3[] {hand, tip}, false,
				user.position().add(direction.scale(2.0D)), LonesomeMeAddon.bodyTravelSpeed()).isPositive();
	}

	private static ConditionCheck beginAt(LivingEntity user, ServerLevel level, Vec3[] rope, boolean alongRope, Vec3 proposed,
			double speed) {
		Vec3 hand = rope[0];
		Vec3 tip = rope[rope.length - 1];
		if (!canMoveAlone(user) || !finite(hand) || !finite(tip) || !finite(proposed) || !Double.isFinite(speed)
				|| speed < MIN_SPEED || speed > MAX_SPEED || hand.distanceToSqr(tip) < MIN_ROPE_DISTANCE * MIN_ROPE_DISTANCE) {
			return ConditionCheck.NEGATIVE;
		}
		StandPower power = StandPower.get(user);
		if (!ownsStand(power) || current(user) != null || !safeAt(user, level, user.position())) return ConditionCheck.NEGATIVE;
		Vec3 destination = findDestination(user, level, proposed);
		if (destination == null) return ConditionCheck.createNegative("lonesome_me_destination_blocked");
		RopePath path = alongRope ? pathAlong(user, level, rope, destination, speed) : null;
		double frames = Math.ceil((path == null ? user.position().distanceTo(destination) : path.length()) / speed);
		if (frames > MAX_TRAVEL_TICKS || !Float.isFinite(user.getYRot())) return ConditionCheck.NEGATIVE;
		BodyTravelEffect effect = LonesomeMeAddon.BODY_TRAVEL.get().create(level);
		effect.feetStart = user.position();
		effect.feetEnd = destination;
		effect.path = path;
		effect.lastSafe = effect.feetStart;
		effect.yaw = user.getYRot();
		effect.travelTicks = Math.max(4, (int) frames);
		effect.configured = true;
		power.userStandEffects.addEffect(effect);
		return ConditionCheck.noMessage(!effect.isStopped());
	}

	/** Along the rope as it lies; straight where it is taut, or where it lies out of the loaded world or takes longer than a journey may. */
	private static RopePath pathAlong(LivingEntity user, ServerLevel level, Vec3[] rope, Vec3 feetEnd, double speed) {
		Vec3 feetStart = user.position();
		if (rope.length > 2) {
			Vec3[] line = RopePath.evenly(rope);
			RopePath path = RopePath.of(line, feetAlong(user, level, line, feetStart, feetEnd));
			if (path.length() / speed <= MAX_TRAVEL_TICKS
					&& Arrays.stream(path.feet()).allMatch(feet -> loadedBounds(level, boundsAt(user, feet)))) return path;
		}
		return RopePath.straight(rope[0], rope[rope.length - 1], feetStart, feetEnd);
	}

	// The body leaves its place for the rope and the rope for its landing within a short stretch. Where the rope lies on
	// something the body is lifted, so that it does not sink in; what it cannot be lifted out of it goes through.
	private static Vec3[] feetAlong(LivingEntity user, ServerLevel level, Vec3[] line, Vec3 feetStart, Vec3 feetEnd) {
		int last = line.length - 1;
		double spacing = 0.0;
		for (int i = 1; i <= last; i++) spacing += line[i].distanceTo(line[i - 1]) / last;
		double join = Math.min(JOIN_ROPE_BLOCKS, spacing * last / 2.0);
		Vec3 fromStart = feetStart.subtract(line[0].add(FEET_FROM_ROPE));
		Vec3 fromEnd = feetEnd.subtract(line[last].add(FEET_FROM_ROPE));
		Vec3[] feet = new Vec3[last + 1];
		double[] lift = new double[last + 1];
		for (int i = 0; i <= last; i++) {
			feet[i] = line[i].add(FEET_FROM_ROPE)
					.add(fromStart.scale(Math.max(0.0, 1.0 - spacing * i / join)))
					.add(fromEnd.scale(Math.max(0.0, 1.0 - spacing * (last - i) / join)));
			lift[i] = liftToFree(user, level, feet[i]);
		}
		// Highest first and then the mean: smooth, and nowhere lower than was needed there.
		double[] smooth = overNeighbours(overNeighbours(lift, true), false);
		for (int i = 1; i < last; i++) feet[i] = feet[i].add(0.0, smooth[i], 0.0);
		feet[0] = feetStart;
		feet[last] = feetEnd;
		return feet;
	}

	private static double liftToFree(LivingEntity user, ServerLevel level, Vec3 feet) {
		for (int step = 0; step <= LIFT_STEPS; step++) {
			if (safeAt(user, level, feet.add(0.0, step * LIFT_STEP_BLOCKS, 0.0))) return step * LIFT_STEP_BLOCKS;
		}
		return 0.0;
	}

	private static double[] overNeighbours(double[] values, boolean highest) {
		double[] result = new double[values.length];
		for (int i = 0; i < values.length; i++) {
			var near = Arrays.stream(values, Math.max(0, i - LIFT_SMOOTHING_POINTS),
					Math.min(values.length, i + LIFT_SMOOTHING_POINTS + 1));
			result[i] = (highest ? near.max() : near.average()).orElse(0.0);
		}
		return result;
	}

	/** Query for scoped action, damage, fall, jump, and interaction suppression. */
	public static boolean isTravelling(LivingEntity user) {
		return current(user) != null;
	}

	public static @Nullable BodyTravelEffect current(LivingEntity user) {
		if (!user.hasData(ModDataAttachmentTypes.STAND_POWER.get())) return null;
		StandPower power = StandPower.get(user);
		return power == null ? null : power.userStandEffects.getEffectsOfType(LonesomeMeAddon.BODY_TRAVEL.get())
				.filter(effect -> effect.configured && !effect.isStopped()).findFirst().orElse(null);
	}

	/** Immediate external lifecycle cancellation; do not call from inside the effect map's tick. */
	public static void end(LivingEntity user) {
		if (user.level().isClientSide()) return;
		BodyTravelEffect effect = current(user);
		StandPower power = effect == null ? null : StandPower.get(user);
		if (power != null) power.userStandEffects.removeEffect(effect);
	}

	public Vec3 getFeetStart() { return feetStart; }
	public Vec3 getFeetEnd() { return feetEnd; }
	public float getYaw() { return yaw; }
	public int getTravelTicks() { return travelTicks; }
	public int getTotalTicks() { return SPLIT_TICKS + travelTicks + REASSEMBLE_TICKS; }

	/** Whether this is a journey along the rope: not a creature's dodge, nor one whose path came broken. Both sides. */
	public boolean followsRope() { return path != null; }

	/** How far the body is on its way after so many ticks of the effect, 0 at the start and 1 at the landing. */
	public double getProgress(float ticks) {
		return Mth.clamp((ticks - SPLIT_TICKS) / travelTicks, 0.0F, 1.0F);
	}

	/** Where the feet are at a place of the way, 0 to 1; both sides. */
	public Vec3 getFeet(double place) {
		if (place <= 0.0) return feetStart;
		if (place >= 1.0) return feetEnd;
		return path == null ? feetStart.lerp(feetEnd, place) : path.feetAt(place);
	}

	/** Where the rope lay at the press, 0 in the hand and 1 at the hook; only for a journey along the rope. */
	public Vec3 getRope(double place) {
		if (path == null) throw new IllegalStateException("This journey follows no rope");
		return path.ropeAt(place);
	}

	/** How whole the body is after so many ticks of the effect: 1 at both ends, 0 while its parts are on the way. */
	public float getAssembled(float ticks) {
		if (ticks < SPLIT_TICKS) return 1.0F - smooth(ticks / SPLIT_TICKS);
		float reassembling = ticks - (getTotalTicks() - REASSEMBLE_TICKS);
		return reassembling > 0.0F ? smooth(reassembling / REASSEMBLE_TICKS) : 0.0F;
	}

	@Override
	public BodyTravelEffect withStand(StandPower stand) {
		if (captured && entity instanceof LivingEntity previous && previous != stand.getUser()) {
			// A core clone can transfer the effect object, but not ownership of the old body's physics.
			restorePhysics(previous);
			captured = false;
			remove();
		}
		super.withStand(stand);
		return this;
	}

	@Override
	protected void start() {
		if (!(entity instanceof LivingEntity user) || !(user.level() instanceof ServerLevel level)) return;
		if (!configured) {
			remove();
			return;
		}
		if (recovering) {
			// Native entity NBT has already supplied its in-flight gravity and fall fields.
			restorePhysics(user);
			return;
		}
		originLevel = level;
		dimension = level.dimension().location();
		previousNoGravity = user.isNoGravity();
		previousNoPhysics = user.noPhysics;
		previousFallDistance = user.fallDistance;
		captured = true;
		freezePhysics(user);
		level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.ENDER_EYE_LAUNCH,
				SoundSource.PLAYERS, 1.0F, 1.5F);
	}

	/** Donor localPivot: the model pivot of head, body, right arm, left arm, right leg, left leg above the feet. */
	public static Vec3 localPivot(int piece) {
		return switch (piece) {
			case 0, 1 -> new Vec3(0.0, 1.5, 0.0);
			case 2 -> new Vec3(-0.3125, 1.375, 0.0);
			case 3 -> new Vec3(0.3125, 1.375, 0.0);
			case 4 -> new Vec3(-0.119, 0.75, 0.0);
			default -> new Vec3(0.119, 0.75, 0.0);
		};
	}

	/** Donor getPieceState: cosmetic only, the actual body moves along the same way in tick. */
	public PieceState getPieceState(int piece, float ticks) {
		PieceState state = new PieceState();
		float total = getTotalTicks();
		ticks = Mth.clamp(ticks, 0.0F, total);
		Vec3 ropeStart = feetStart.add(0.0, 1.0, 0.0);
		Vec3 ropeEnd = feetEnd.add(0.0, 1.0, 0.0);
		Vec3 rot0 = localPivot(piece).yRot(-yaw * Mth.DEG_TO_RAD).add(feetStart);
		Vec3 rot1 = localPivot(piece).yRot(-yaw * Mth.DEG_TO_RAD).add(feetEnd);
		float order = piece / 5.0F;
		float travelT = (ticks - SPLIT_TICKS) / travelTicks;
		float s = Mth.clamp((travelT - PIECE_STAGGER * order) / (1.0F - PIECE_STAGGER), 0.0F, 1.0F);
		Vec3 ropePoint = getFeet(s).add(0.0, 1.0, 0.0);
		Vec3 side = new Vec3(-(ropeEnd.z - ropeStart.z), 0.0, ropeEnd.x - ropeStart.x);
		side = side.lengthSqr() > 1.0E-4 ? side.normalize() : new Vec3(1.0, 0.0, 0.0);
		double wobble = Math.sin(ticks * 0.7 + piece * 1.3) * 0.12 * Math.sin(Math.PI * s);
		ropePoint = ropePoint.add(side.scale(wobble)).add(0.0, Math.cos(ticks * 0.6 + piece) * 0.08 * Math.sin(Math.PI * s), 0.0);
		state.assembled = getAssembled(ticks);
		if (ticks < SPLIT_TICKS) {
			state.pivotPos = ropeStart.lerp(rot0, state.assembled);
		}
		else if (ticks > total - REASSEMBLE_TICKS) {
			state.pivotPos = ropeEnd.lerp(rot1, state.assembled);
		}
		else {
			state.pivotPos = ropePoint;
		}
		float spin = 1.0F - state.assembled;
		state.xRot = (float) Math.sin(ticks * 0.5 + piece * 1.7) * 0.9F * spin;
		state.yRot = (float) Math.cos(ticks * 0.4 + piece) * 0.9F * spin;
		state.zRot = (float) Math.sin(ticks * 0.6 + piece * 0.7) * 0.9F * spin;
		return state;
	}

	private static float smooth(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	public static final class PieceState {
		public Vec3 pivotPos = Vec3.ZERO;
		public float assembled = 1.0F;
		public float xRot;
		public float yRot;
		public float zRot;
	}

	public boolean isConfigured() { return configured; }

	@Override
	protected void tick() {
		if (level != null && level.isClientSide()) {
			if (configured && tickCount % 2 == 0) {
				for (int i = 0; i < PIECES; i++) {
					Vec3 pos = getPieceState(i, tickCount).pivotPos;
					level.addParticle(ParticleTypes.CRIT, pos.x, pos.y, pos.z, 0.0, 0.02, 0.0);
				}
			}
			return;
		}
		if (!(entity instanceof LivingEntity user) || !(user.level() instanceof ServerLevel level)) return;
		if (recovering || level != originLevel || !canMoveAlone(user) || !ownsStand(userPower)) {
			remove();
			return;
		}
		int movingTick = tickCount - SPLIT_TICKS;
		Vec3 next = getFeet((double) movingTick / travelTicks);
		AABB sweep = user.getBoundingBox().minmax(boundsAt(user, next));
		if (user.position().distanceToSqr(next) > MAX_FRAME_DISPLACEMENT_SQR || !loadedBounds(level, sweep)) {
			remove();
			return;
		}
		boolean nextIsSafe = safeAt(user, level, next);
		if (!nextIsSafe && (movingTick <= 0 || movingTick >= travelTicks || !safeAt(user, level, lastSafe))) {
			remove();
			return;
		}
		move(user, next);
		if (nextIsSafe) lastSafe = next;
		freezePhysics(user);
		if (tickCount % 2 == 0) {
			level.sendParticles(ParticleTypes.POOF, next.x, next.y + 1.0, next.z, 1, 0.2, 0.3, 0.2, 0.01);
		}
		if (tickCount >= getTotalTicks()) {
			completed = true;
			remove();
		}
	}

	@Override
	protected void stop() {
		if (!(entity instanceof LivingEntity user) || !(user.level() instanceof ServerLevel level) || !captured) return;
		try {
			if (canMoveAlone(user) && level.dimension().location().equals(dimension)
					&& (recovering || level == originLevel) && !safeAt(user, level, user.position())) {
				if (safeAt(user, level, lastSafe)) move(user, lastSafe);
				else if (safeAt(user, level, feetStart)) move(user, feetStart);
			}
		}
		finally {
			restorePhysics(user);
		}
	}

	private static boolean canMoveAlone(LivingEntity user) {
		return user.isAlive() && !user.isRemoved() && !user.isPassenger() && !user.isVehicle();
	}

	private static boolean ownsStand(@Nullable StandPower power) {
		return power != null && power.hasPower() && STAND_ID.equals(power.getPowerType().getId());
	}

	private static void freezePhysics(LivingEntity user) {
		user.setNoGravity(true);
		user.noPhysics = true;
		user.setDeltaMovement(Vec3.ZERO);
		user.resetFallDistance();
	}

	private void restorePhysics(LivingEntity user) {
		if (restored) return;
		restored = true;
		user.setNoGravity(previousNoGravity);
		user.noPhysics = previousNoPhysics;
		user.setDeltaMovement(Vec3.ZERO);
		if (completed) user.resetFallDistance();
		else user.fallDistance = previousFallDistance;
	}

	private static void move(LivingEntity user, Vec3 pos) {
		if (user instanceof ServerPlayer player && player.connection != null) {
			player.connection.teleport(pos.x, pos.y, pos.z, user.getYRot(), user.getXRot());
		}
		else {
			user.absMoveTo(pos.x, pos.y, pos.z, user.getYRot(), user.getXRot());
		}
	}

	private static @Nullable Vec3 findDestination(LivingEntity user, ServerLevel level, Vec3 proposed) {
		for (int step = 0; step < 8; step++) {
			Vec3 candidate = proposed.add(0.0, step * 0.5, 0.0);
			if (safeAt(user, level, candidate)) return candidate;
		}
		return null;
	}

	private static AABB boundsAt(LivingEntity user, Vec3 feet) {
		return user.getBoundingBox().move(feet.subtract(user.position()));
	}

	private static boolean safeAt(LivingEntity user, ServerLevel level, Vec3 feet) {
		if (!finite(feet)) return false;
		AABB bounds = boundsAt(user, feet);
		return loadedBounds(level, bounds) && level.noCollision(user, bounds);
	}

	private static boolean loadedBounds(ServerLevel level, AABB bounds) {
		if (bounds.minY < level.getMinBuildHeight() || bounds.maxY > level.getMaxBuildHeight()
				|| !level.getWorldBorder().isWithinBounds(bounds)) return false;
		// Vanilla BlockCollisions probes one extra block beyond the actor's collision box.
		AABB probe = bounds.inflate(COLLISION_QUERY_MARGIN);
		int minX = SectionPos.blockToSectionCoord(Mth.floor(probe.minX)), maxX = SectionPos.blockToSectionCoord(Mth.floor(probe.maxX));
		int minZ = SectionPos.blockToSectionCoord(Mth.floor(probe.minZ)), maxZ = SectionPos.blockToSectionCoord(Mth.floor(probe.maxZ));
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				if (level.getChunkSource().getChunkNow(x, z) == null) return false;
			}
		}
		return true;
	}

	private static boolean loadedChunk(ServerLevel level, int x, int z) {
		return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z)) != null;
	}

	private static boolean finite(Vec3 vec) {
		return Double.isFinite(vec.x) && Double.isFinite(vec.y) && Double.isFinite(vec.z);
	}

	@Override
	public void writeAdditionalPacketData(FriendlyByteBuf buf, boolean sendingToUser) {
		super.writeAdditionalPacketData(buf, sendingToUser);
		buf.writeBoolean(configured && !recovering);
		if (!configured || recovering) return;
		writeVec(buf, feetStart);
		writeVec(buf, feetEnd);
		buf.writeFloat(yaw);
		buf.writeVarInt(travelTicks);
		RopePath.write(buf, path, feetStart);
	}

	@Override
	public void readAdditionalPacketData(FriendlyByteBuf buf, boolean clientIsUser) {
		super.readAdditionalPacketData(buf, clientIsUser);
		if (!buf.readBoolean()) return;
		feetStart = readVec(buf);
		feetEnd = readVec(buf);
		yaw = buf.readFloat();
		travelTicks = buf.readVarInt();
		if (!finite(feetStart) || !finite(feetEnd) || !Float.isFinite(yaw) || !validTravelTicks()) {
			throw new DecoderException("Invalid Oh! Lonesome Me travel path");
		}
		path = RopePath.read(buf, feetStart);
		configured = true;
	}

	@Override
	protected void writeAdditionalSaveData(CompoundTag tag) {
		super.writeAdditionalSaveData(tag);
		if (!captured || dimension == null) return;
		tag.putString("TravelDimension", dimension.toString());
		tag.put("TravelStart", saveVec(feetStart));
		tag.put("TravelEnd", saveVec(feetEnd));
		tag.put("TravelLastSafe", saveVec(lastSafe));
		tag.putFloat("TravelYaw", yaw);
		tag.putInt("TravelTicks", travelTicks);
		if (path != null) tag.put("TravelRopePath", path.save());
		tag.putBoolean("TravelPreviousNoGravity", previousNoGravity);
		tag.putBoolean("TravelPreviousNoPhysics", previousNoPhysics);
		tag.putFloat("TravelPreviousFallDistance", previousFallDistance);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		var savedStart = loadVec(tag.getCompound("TravelStart"));
		var savedEnd = loadVec(tag.getCompound("TravelEnd"));
		var savedSafe = loadVec(tag.getCompound("TravelLastSafe"));
		dimension = ResourceLocation.tryParse(tag.getString("TravelDimension"));
		yaw = tag.getFloat("TravelYaw");
		travelTicks = tag.getInt("TravelTicks");
		previousFallDistance = tag.getFloat("TravelPreviousFallDistance");
		if (dimension == null || savedStart == null || savedEnd == null || savedSafe == null || !validTravelTicks()
				|| !Float.isFinite(yaw) || !Float.isFinite(previousFallDistance)
				|| !tag.contains("TravelPreviousFallDistance", Tag.TAG_FLOAT)
				|| !tag.contains("TravelPreviousNoGravity", Tag.TAG_BYTE) || !tag.contains("TravelPreviousNoPhysics", Tag.TAG_BYTE)) return;
		feetStart = savedStart;
		feetEnd = savedEnd;
		lastSafe = savedSafe;
		path = RopePath.load(tag.getList("TravelRopePath", Tag.TAG_COMPOUND));
		previousNoGravity = tag.getBoolean("TravelPreviousNoGravity");
		previousNoPhysics = tag.getBoolean("TravelPreviousNoPhysics");
		configured = captured = recovering = true;
	}

	private boolean validTravelTicks() {
		return travelTicks >= 4 && travelTicks <= MAX_TRAVEL_TICKS;
	}

	private static void writeVec(FriendlyByteBuf buf, Vec3 vec) {
		buf.writeDouble(vec.x);
		buf.writeDouble(vec.y);
		buf.writeDouble(vec.z);
	}

	private static Vec3 readVec(FriendlyByteBuf buf) {
		return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
	}

	private static CompoundTag saveVec(Vec3 vec) {
		var tag = new CompoundTag();
		tag.putDouble("X", vec.x);
		tag.putDouble("Y", vec.y);
		tag.putDouble("Z", vec.z);
		return tag;
	}

	private static @Nullable Vec3 loadVec(CompoundTag tag) {
		if (!tag.contains("X", Tag.TAG_DOUBLE) || !tag.contains("Y", Tag.TAG_DOUBLE) || !tag.contains("Z", Tag.TAG_DOUBLE)) return null;
		Vec3 vec = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
		return finite(vec) ? vec : null;
	}
}
