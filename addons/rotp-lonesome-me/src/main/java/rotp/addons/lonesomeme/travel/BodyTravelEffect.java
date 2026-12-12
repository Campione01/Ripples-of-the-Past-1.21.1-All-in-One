package rotp.addons.lonesomeme.travel;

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

	private Vec3 feetStart = Vec3.ZERO;
	private Vec3 feetEnd = Vec3.ZERO;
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

	/** The caller has already resolved the caster's exact attached rope and verified its block anchor. */
	public static ConditionCheck begin(LivingEntity user, Vec3 hand, Vec3 tip, BlockPos anchor, Direction face, double speed) {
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
		return beginAt(user, level, hand, tip, proposed, speed);
	}

	/** The caller has already resolved the caster's exact attached rope and verified its living anchor. */
	public static ConditionCheck begin(LivingEntity user, Vec3 hand, Vec3 tip, LivingEntity anchor, double speed) {
		if (!(user.level() instanceof ServerLevel level) || anchor == user || anchor.level() != level || !anchor.isAlive()) {
			return ConditionCheck.NEGATIVE;
		}
		Vec3 towardUser = new Vec3(user.getX() - anchor.getX(), 0.0, user.getZ() - anchor.getZ());
		towardUser = towardUser.lengthSqr() > 1.0E-4 ? towardUser.normalize() : new Vec3(0.0, 0.0, 1.0);
		Vec3 proposed = anchor.position().add(towardUser.scale(anchor.getBbWidth() * 0.5 + 0.8));
		return beginAt(user, level, hand, tip, proposed, speed);
	}

	public static boolean beginCreatureDodge(LivingEntity user, Vec3 hand, Vec3 tip) {
		if (!(user.level() instanceof ServerLevel level)) return false;
		Vec3 direction = tip.subtract(hand).multiply(1.0D, 0.0D, 1.0D).normalize();
		return direction.lengthSqr() > 0.0D && beginAt(user, level, hand, tip,
				user.position().add(direction.scale(2.0D)), LonesomeMeAddon.bodyTravelSpeed()).isPositive();
	}

	private static ConditionCheck beginAt(LivingEntity user, ServerLevel level, Vec3 hand, Vec3 tip, Vec3 proposed, double speed) {
		if (!canMoveAlone(user) || !finite(hand) || !finite(tip) || !finite(proposed) || !Double.isFinite(speed)
				|| speed < MIN_SPEED || speed > MAX_SPEED || hand.distanceToSqr(tip) < MIN_ROPE_DISTANCE * MIN_ROPE_DISTANCE) {
			return ConditionCheck.NEGATIVE;
		}
		StandPower power = StandPower.get(user);
		if (!ownsStand(power) || current(user) != null || !safeAt(user, level, user.position())) return ConditionCheck.NEGATIVE;
		Vec3 destination = findDestination(user, level, proposed);
		if (destination == null) return ConditionCheck.createNegative("lonesome_me_destination_blocked");
		double frames = Math.ceil(user.position().distanceTo(destination) / speed);
		if (frames > MAX_TRAVEL_TICKS || !Float.isFinite(user.getYRot())) return ConditionCheck.NEGATIVE;
		BodyTravelEffect effect = LonesomeMeAddon.BODY_TRAVEL.get().create(level);
		effect.feetStart = user.position();
		effect.feetEnd = destination;
		effect.lastSafe = effect.feetStart;
		effect.yaw = user.getYRot();
		effect.travelTicks = Math.max(4, (int) frames);
		effect.configured = true;
		power.userStandEffects.addEffect(effect);
		return ConditionCheck.noMessage(!effect.isStopped());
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

	/** Donor getPieceState: cosmetic only, the actual body moves along the straight path in tick. */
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
		Vec3 ropePoint = ropeStart.lerp(ropeEnd, s);
		Vec3 side = new Vec3(-(ropeEnd.z - ropeStart.z), 0.0, ropeEnd.x - ropeStart.x);
		side = side.lengthSqr() > 1.0E-4 ? side.normalize() : new Vec3(1.0, 0.0, 0.0);
		double wobble = Math.sin(ticks * 0.7 + piece * 1.3) * 0.12 * Math.sin(Math.PI * s);
		ropePoint = ropePoint.add(side.scale(wobble)).add(0.0, Math.cos(ticks * 0.6 + piece) * 0.08 * Math.sin(Math.PI * s), 0.0);
		if (ticks < SPLIT_TICKS) {
			float a = 1.0F - smooth(ticks / SPLIT_TICKS);
			state.assembled = a;
			state.pivotPos = ropeStart.lerp(rot0, a);
		}
		else if (ticks > total - REASSEMBLE_TICKS) {
			float a = smooth((ticks - (total - REASSEMBLE_TICKS)) / REASSEMBLE_TICKS);
			state.assembled = a;
			state.pivotPos = ropeEnd.lerp(rot1, a);
		}
		else {
			state.assembled = 0.0F;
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
		Vec3 next = movingTick <= 0 ? feetStart : movingTick >= travelTicks ? feetEnd
				: feetStart.lerp(feetEnd, (double) movingTick / travelTicks);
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
