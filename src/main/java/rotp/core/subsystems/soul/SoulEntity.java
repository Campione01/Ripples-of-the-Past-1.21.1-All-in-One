package rotp.core.subsystems.soul;

import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import rotp.core.api.soul.SoulResolveEligibilityProviders;
import rotp.core.api.soul.SoulResolveQuery;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModParticles;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.soul.client.SoulPlayerForm;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.HitResultUtil;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;

public class SoulEntity extends Entity implements IEntityWithComplexSpawn {

	private static final int DEFAULT_LIFESPAN_TICKS = 200;
	static final int RESOLVE_UP_DURATION = 60;
	/** The server tells its clients of a soul's look every 10 ticks (ModEntityTypes): a client turns to it over as many. */
	private static final int LOOK_TICKS = 10;
	/** How much of what a client's soul is younger or older than the server's it makes up for in a tick. */
	private static final double KEEP_UP_SHARE = 0.1D;
	/** Tells the clients that know the soul that it let its player go. */
	private static final byte LET_GO_EVENT = 102;
	/** In the spawn data, instead of the origin's id: the soul let its player go, and their figure follows. */
	private static final int ORIGIN_LET_GO = -2;

	@Nullable
	private LivingEntity originEntity;
	@Nullable
	private UUID originUUID;
	@Nullable
	private LivingEntity noResolveEntity;
	@Nullable
	private UUID noResolveEntityUUID;
	private int lifeSpan = DEFAULT_LIFESPAN_TICKS;
	private int initialLifeSpan = DEFAULT_LIFESPAN_TICKS;
	private boolean resolveCanLvlUp;
	// where the soul left its body, the way it ascends and how far its path slants (SoulAscensionMotion), set once; null
	// before that
	@Nullable
	private Vec3 anchor;
	private float ascendYaw;
	private float slant;
	// which way its body faces, on a client
	private float bodyYaw;
	private float bodyYawO;
	// the look the server last sent and the ticks left to turn to it, on a client
	private float lookYaw;
	private float lookPitch;
	private int lookTicks;
	// on a client, in ticks of the soul's life: how much younger than the server's the soul still is, and how far it
	// has gone on beyond its own count to keep up
	private double behind;
	private double keptUp;
	// a client's origin named by the spawn data before the origin itself came to it, or -1
	private int pendingOriginId = -1;
	// its player went on without waiting for its end: originEntity is then only whose friends it knows, and on a client
	// whose figure it has
	private boolean letGo;
	// on the server, of a soul that let its player go
	@Nullable
	private Figure figure;
	private long roseAtGameTime;

	/** What a client needs to draw the soul of a player whose body of then it does not have. */
	private record Figure(GameProfile profile, float scale) {}

	public SoulEntity(EntityType<? extends SoulEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	public SoulEntity(Level level, LivingEntity originEntity, int lifeSpan) {
		this(level, originEntity, lifeSpan, false);
	}

	public SoulEntity(Level level, LivingEntity originEntity, int lifeSpan, boolean resolveCanLvlUp) {
		this(ModEntityTypes.SOUL.get(), level);
		this.lifeSpan = lifeSpan;
		this.initialLifeSpan = lifeSpan;
		this.resolveCanLvlUp = resolveCanLvlUp;
		this.roseAtGameTime = level.getGameTime();
		linkOrigin(originEntity);
		if (originEntity != null) {
			copyPosition(originEntity);
			anchor = position();
			SoulAscensionMotion.Course course = SoulAscensionMotion.course(SoulAscensionMotion.Obstacles.in(level), anchor,
					originEntity.yBodyRot, getSpan());
			ascendYaw = course.ascendYaw();
			slant = course.slant();
			originEntity.setRemainingFireTicks(-20);
		}
	}

	// only the soul a death makes leaves from its origin: a soul a client tracks, or one rebuilt from its tag, stays where
	// it is
	private void linkOrigin(@Nullable LivingEntity originEntity) {
		this.originEntity = originEntity;
		this.originUUID = originEntity != null ? originEntity.getUUID() : null;
	}

	/** Whose soul this is, for all it does to them and they to it; null also once it let its player go ({@link #letGo}). */
	@Nullable
	public LivingEntity getOriginEntity() {
		return letGo ? null : originEntity;
	}

	/** Whose figure the soul has: its origin's, also after it let them go (client only); null while the client has none. */
	@Nullable
	public LivingEntity getForm() {
		return originEntity;
	}

	// by UUID: a player who lives again is another object, with the entity id of before
	private boolean roseFrom(Entity entity) {
		return entity.getUUID().equals(originUUID);
	}

	/**
	 * Lets the soul's player go on before its end (server; {@link SoulRespawnHold#skip}). It rises on for everybody else,
	 * to the end of its life, and gives them Resolve as before; but it is nobody's any more, so that nothing it does, or
	 * that is done to it, reaches the player, who may live again beside it.
	 */
	void letGo(ServerPlayer player) {
		letGo = true;
		figure = new Figure(player.getGameProfile(), player.getScale());
		// at once: the body may leave the clients within this tick, and their soul would end with it
		level().broadcastEntityEvent(this, LET_GO_EVENT);
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id == LET_GO_EVENT) {
			letGo = true;
		}
		else {
			super.handleEntityEvent(id);
		}
	}

	/**
	 * What takes their death back also ends the souls that let their players go; any other ends with its player's return
	 * to life ({@link #endedByOrigin}). Server.
	 */
	private static void endLetGo(ServerLevel level, Predicate<SoulEntity> which) {
		level.getEntities(ModEntityTypes.SOUL.get(), soul -> soul.letGo && soul.isAlive() && which.test(soul))
				.forEach(SoulEntity::discard);
	}

	/** The body's own soul comes down onto it: none of its souls still rises beside it. Server. */
	public static void endLetGoOf(LivingEntity body) {
		if (body.level() instanceof ServerLevel level) {
			endLetGo(level, soul -> soul.roseFrom(body));
		}
	}

	/** The deaths since the rewind's point in its region have not happened, but for those of players it left out. Server. */
	public static void endLetGoSince(RewindAppliedEvent rewind) {
		endLetGo(rewind.getLevel(), soul -> soul.roseAtGameTime > rewind.getRewindPoint()
				&& rewind.getRegion().contains(soul.getAnchor()) && !rewind.isExcluded(soul)
				&& !rewind.isExcluded(soul.originEntity));
	}

	public int getLifeSpan() {
		return lifeSpanLeft(level().isClientSide());
	}

	/**
	 * What is left of the soul's life. Only the server counts lifeSpan down; a client has the life the soul had when it
	 * began to track it and counts the ticks it has seen since, as the 1.16 soul counted tickCount against lifeSpan,
	 * and keeps up with the server's soul ({@link #lerpTo}).
	 */
	public int lifeSpanLeft(boolean clientView) {
		return Mth.ceil(lifeLeft(clientView));
	}

	private double lifeLeft(boolean clientView) {
		return clientView ? Math.max(lifeSpan - tickCount - keptUp, 0.0D) : lifeSpan;
	}

	private double age(boolean clientView) {
		return initialLifeSpan - lifeLeft(clientView);
	}

	/** How old the soul is where a frame draws it (client only): a tick in a quick time field takes it several on. */
	public float drawnAge(float partialTick) {
		return (float) SoulAscensionMotion.ageAt(Mth.lerp(partialTick, yo, getY()) - getAnchorY(), initialLifeSpan);
	}

	public int getInitialLifeSpan() {
		return initialLifeSpan;
	}

	/** Where the soul's path has it now, worked out alike on the server and on a client ({@link #lifeSpanLeft}). */
	public Vec3 pathPosition(boolean clientView) {
		return getAnchor().add(SoulAscensionMotion.offset(age(clientView), initialLifeSpan, ascendYaw, slant));
	}

	private void moveAlongPath(boolean clientView) {
		Vec3 step = pathPosition(clientView).subtract(position());
		setDeltaMovement(step);
		move(MoverType.SELF, step);
	}

	public void setNoResolveToEntity(@Nullable LivingEntity entity) {
		this.noResolveEntity = entity;
		this.noResolveEntityUUID = entity != null ? entity.getUUID() : null;
	}

	@Override
	public void onAddedToLevel() {
		super.onAddedToLevel();
		if (!level().isClientSide()) {
			SoulBodyHold.begin(this);
		}
	}

	@Override
	public void onRemovedFromLevel() {
		super.onRemovedFromLevel();
		if (!level().isClientSide()) {
			SoulBodyHold.end(this);
		}
	}

	@Override
	public void tick() {
		tickAs(level().isClientSide());
	}

	/** The soul's tick, {@code clientView} as a client takes it, which tests also ask of a soul in a server's level. */
	public void tickAs(boolean clientView) {
		super.tick();
		resolveOriginEntity();
		if (clientView) {
			keepUp();
		}
		if (originEntity == null && pendingOriginId >= 0) {
			// the origin has yet to come to this client: the soul ascends meanwhile
			moveAlongPath(true);
			return;
		}
		if (!letGo && endedByOrigin(originEntity, tickCount, clientView)) {
			restoreOriginCamera();
			discard();
			return;
		}
		if (clientView) {
			if (looksWithOrigin(true, getOriginEntity())) {
				setRot(originEntity.getYRot(), originEntity.getXRot());
			}
			else {
				turnLook();
			}
			turnBody();
		}
		else {
			if (tickCount == 1) {
				playSpawnSound();
			}
			resolveNoResolveEntity();
			giveResolveToNearbyAllies();
			giveResolveToLookTarget();
			if (lifeSpan-- <= 0) {
				dissipate();
				return;
			}
		}
		if (!letGo) {
			originEntity.deathTime = Math.min(originEntity.deathTime, SoulBodyHold.KEPT_DEATH_TIME);
		}
		moveAlongPath(clientView);
	}

	private void keepUp() {
		// one that is ahead waits, it never goes back down its path
		double step = Math.max(behind * KEEP_UP_SHARE, -1.0D);
		behind -= step;
		keptUp = Math.min(keptUp + step, lifeSpan - tickCount);
	}

	/** Turns the soul a tick further toward the look the server last sent (client only). */
	public void turnLook() {
		if (lookTicks > 0) {
			lerpPositionAndRotationStep(lookTicks--, getX(), getY(), getZ(), lookYaw, lookPitch);
		}
	}

	private void turnBody() {
		bodyYawO = bodyYaw;
		if (originEntity instanceof Player) {
			double age = age(true);
			bodyYaw = SoulAscensionMotion.bodyYaw(bodyYaw, getYRot(), ascendYaw,
					SoulAscensionMotion.clock(age - 1.0D, initialLifeSpan), SoulAscensionMotion.clock(age, initialLifeSpan));
		}
	}

	/** Which way the soul's body faces: the way it ascends, a player's also after its look (client only). */
	public float getBodyYaw(float partialTick) {
		return Mth.rotLerp(partialTick, bodyYawO, bodyYaw);
	}

	/**
	 * A client moves the soul along its path itself. The server's position comes every half second and tells how old
	 * the soul is there: where the two are apart (a stalled server, a time field whose change reached one of them
	 * later) this soul makes up for it little by little, for a leap would show, to its own player above all.
	 */
	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
		behind = SoulAscensionMotion.ageAt(y - getAnchorY(), initialLifeSpan) - age(true);
		if (!looksWithOrigin(level().isClientSide(), getOriginEntity())) {
			lookYaw = yRot;
			lookPitch = xRot;
			lookTicks = LOOK_TICKS;
		}
	}

	@Override
	public float lerpTargetYRot() {
		return lookTicks > 0 ? lookYaw : getYRot();
	}

	@Override
	public float lerpTargetXRot() {
		return lookTicks > 0 ? lookPitch : getXRot();
	}

	/**
	 * Whether the soul ends with its origin. Only the server ends the soul of an origin that lives on (a revived one) and
	 * the removal reaches its clients: a client gets the soul in the tick its origin dies but the origin's health of 0 only
	 * with the server's next tick, and the 1.16 client, which checked too, dropped the soul when it ran two ticks between.
	 */
	public static boolean endedByOrigin(@Nullable LivingEntity origin, int tickCount, boolean clientSide) {
		return origin == null || origin.isRemoved() || !clientSide && tickCount > 1 && !origin.isDeadOrDying();
	}

	/**
	 * Whether this is the soul of the client's own player. 1.16 gave it that player's look every tick: the mouse turns
	 * the player, not the camera's entity, and the client sends the soul's look to the server, which gives Resolve to the
	 * entity it looks at. Such a soul also takes no look from the server, as in 1.16.
	 */
	public static boolean looksWithOrigin(boolean clientSide, @Nullable LivingEntity origin) {
		return clientSide && origin instanceof Player player && player.isLocalPlayer();
	}

	// the camera's: a slow time field lets the soul tick, and take its player's look, only now and then
	@Override
	public float getViewYRot(float partialTick) {
		return looksWithOrigin(level().isClientSide(), getOriginEntity()) ? originEntity.getViewYRot(partialTick)
				: super.getViewYRot(partialTick);
	}

	@Override
	public float getViewXRot(float partialTick) {
		return looksWithOrigin(level().isClientSide(), getOriginEntity()) ? originEntity.getViewXRot(partialTick)
				: super.getViewXRot(partialTick);
	}

	/**
	 * Finds the origin the soul knows only by its id. A client may track the soul before its origin (another chunk sent
	 * first, a shorter tracking range): it looks again every tick while the soul lives on it, and the soul ends with its
	 * origin only once the origin came, or never did.
	 */
	private void resolveOriginEntity() {
		if (originEntity != null) {
			return;
		}
		if (pendingOriginId >= 0) {
			if (level().getEntity(pendingOriginId) instanceof LivingEntity living) {
				// let go meanwhile: who has the id now may be the player's next life, which gives the soul its look and no more
				linkOrigin(letGo && living instanceof Player player
						? SoulPlayerForm.of(level(), player.getGameProfile(), player.getScale()) : living);
				pendingOriginId = -1;
			}
			else if (lifeSpanLeft(true) <= 0) {
				pendingOriginId = -1;
			}
		}
		else if (originUUID != null && level() instanceof ServerLevel serverLevel) {
			Entity entity = serverLevel.getEntity(originUUID);
			// this soul was saved: its player has left since, and comes back to a death screen that waits for no soul
			if (entity instanceof LivingEntity living && !(living instanceof Player)) {
				linkOrigin(living);
			}
		}
	}

	private void resolveNoResolveEntity() {
		if (noResolveEntity == null && noResolveEntityUUID != null && level() instanceof ServerLevel serverLevel) {
			Entity entity = serverLevel.getEntity(noResolveEntityUUID);
			if (entity instanceof LivingEntity living) {
				setNoResolveToEntity(living);
			}
			else {
				noResolveEntityUUID = null;
			}
		}
	}

	private void giveResolveToNearbyAllies() {
		if (originEntity == null) {
			return;
		}
		AABB area = new AABB(getBoundingBox().getCenter(), getBoundingBox().getCenter()).inflate(24.0D);
		for (LivingEntity entity : level().getEntitiesOfClass(LivingEntity.class, area,
				entity -> !roseFrom(entity)
						&& originEntity.isAlliedTo(entity)
						&& !(entity instanceof StandEntity))) {
			StandPower stand = StandPower.get(entity);
			if (stand != null && giveResolve(entity, stand)) {
				stand.getResolveCounter().soulAddResolveTeammate(stand);
			}
		}
	}

	private void giveResolveToLookTarget() {
		LivingEntity looked = lookTarget();
		if (looked != null) {
			LivingEntity standUser = StandUtil.getStandUser(looked);
			StandPower stand = StandPower.get(standUser);
			if (stand != null && giveResolve(standUser, stand)) {
				stand.getResolveCounter().soulAddResolveLook(stand);
			}
		}
	}

	/**
	 * The entity the soul looks at, whose Stand user it gives Resolve to: 1.16's JojoModUtil.rayTrace(this, 32, filter,
	 * 1.0), from the soul's eyes along its look, entity boxes grown by 1.0, entities met through blocks.
	 */
	@Nullable
	public LivingEntity lookTarget() {
		if (originEntity == null) {
			return null;
		}
		ActionTarget target = HitResultUtil.clip(getEyePosition(), getLookAngle(), 32.0D, 32.0D, level(),
				entity -> entity instanceof LivingEntity living && !entity.isSpectator() && entity.isPickable()
						&& !roseFrom(StandUtil.getStandUser(living)),
				this, 0.0D, false, 1.0D);
		return target.getType() == ActionTarget.TargetType.ENTITY && target.getMainEntity() instanceof LivingEntity living
				? living : null;
	}

	private boolean giveResolve(LivingEntity target, StandPower targetStandPower) {
		boolean defaultEligibility = target != noResolveEntity
				&& targetStandPower.usesResolve()
				&& (resolveCanLvlUp
						|| targetStandPower.getResolveLevel()
								>= targetStandPower.getMaxResolveLevel());
		return SoulResolveEligibilityProviders.isEligible(
				new SoulResolveQuery(
						this,
						originEntity,
						target,
						targetStandPower,
						resolveCanLvlUp,
						defaultEligibility));
	}

	public static boolean isResolveUpPhase(int lifeSpanLeft) {
		return lifeSpanLeft <= RESOLVE_UP_DURATION && lifeSpanLeft > 0;
	}

	/**
	 * The renderer's alpha, from what is left of the life: a client that began to track the soul late has the full initial
	 * life but the remaining life in lifeSpan, so the ticks it has seen would end the fade short of zero.
	 */
	public static float fadeAlpha(float lifeSpanLeft, int initialLifeSpan) {
		float lifeRatio = initialLifeSpan > 0 ? Mth.clamp(1.0F - lifeSpanLeft / initialLifeSpan, 0.0F, 1.0F) : 1.0F;
		return Math.min(0.75F, 3.0F * (1.0F - lifeRatio));
	}

	/** Where the soul left its body: the place of death, the ground of the golden ascension. */
	public Vec3 getAnchor() {
		return anchor != null ? anchor : position();
	}

	public double getAnchorY() {
		return getAnchor().y;
	}

	/** The yaw toward which the soul ascends. */
	public float getAscendYaw() {
		return ascendYaw;
	}

	/** How far the soul's path slants: 1 under an open sky, less under a ceiling, 0 straight up. */
	public float getSlant() {
		return slant;
	}

	/** How far the soul ascends over its life. */
	public SoulAscensionMotion.Span getSpan() {
		return SoulAscensionMotion.span(initialLifeSpan);
	}

	/**
	 * The golden ascension reaches from the place of death to its cloud crown, which hangs ahead of the soul: both are in,
	 * or the clouds would go as the soul alone leaves the view.
	 */
	@Override
	public AABB getBoundingBoxForCulling() {
		Vec3 ground = getAnchor();
		SoulAscensionMotion.Span span = getSpan();
		Vec3 crown = ground.add(SoulAscensionMotion.crown(ascendYaw, slant, span.crownUp(), span).middle());
		return new AABB(ground, crown).minmax(new AABB(position(), position()))
				.inflate(SoulAscensionLook.CROWN_REACH + 1.0D);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		double range = 128.0D * getViewScale();
		return distance < range * range;
	}

	private void playSpawnSound() {
		level().playSound(null, getX(), getY(), getZ(),
				SoundEvents.SOUL_ESCAPE.value(), SoundSource.AMBIENT, 0.6F, 1.0F);
	}

	private void dissipate() {
		if (level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
			for (int i = 0; i < SoulAscensionLook.END_MOTES; i++) {
				serverLevel.sendParticles(ModParticles.SOUL_MOTE.get(),
						getX(), getY() + 0.5, getZ(),
						1,
						(random.nextDouble() - 0.5) * 0.6,
						random.nextDouble() * 0.4,
						(random.nextDouble() - 0.5) * 0.6,
						0.05);
			}
			for (int i = 0; i < SoulAscensionLook.END_DUST; i++) {
				serverLevel.sendParticles(ModParticles.SOUL_PUFF.get(),
						getX(), getY() + 0.9, getZ(),
						1,
						(random.nextDouble() - 0.5) * 1.2,
						random.nextDouble() * 0.8,
						(random.nextDouble() - 0.5) * 1.2,
						0.02);
			}
		}
		level().playSound(null, getX(), getY(), getZ(),
				SoundEvents.FIRE_EXTINGUISH, SoundSource.AMBIENT, 0.4F, 1.4F);
		restoreOriginCamera();
		discard();
	}

	/** Ends the soul before its time (server). */
	void endEarly() {
		restoreOriginCamera();
		discard();
	}

	public void handleRotationPacket(float yRot, float xRot) {
		setRot(Mth.wrapDegrees(yRot), Mth.clamp(xRot, -90.0F, 90.0F));
		this.yRotO = getYRot();
		this.xRotO = getXRot();
	}

	private void restoreOriginCamera() {
		if (!level().isClientSide() && getOriginEntity() instanceof ServerPlayer serverPlayer) {
			serverPlayer.connection.send(new ClientboundSetCameraPacket(serverPlayer));
		}
	}

	@Override
	protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		this.tickCount = tag.getInt("Age");
		this.lifeSpan = tag.contains("LifeSpan") ? tag.getInt("LifeSpan") : DEFAULT_LIFESPAN_TICKS;
		this.initialLifeSpan = tag.contains("InitialLifeSpan") ? tag.getInt("InitialLifeSpan") : this.lifeSpan;
		this.resolveCanLvlUp = tag.getBoolean("Resolve");
		if (tag.hasUUID("Origin")) {
			this.originUUID = tag.getUUID("Origin");
		}
		if (tag.hasUUID("NoResolve")) {
			this.noResolveEntityUUID = tag.getUUID("NoResolve");
		}
		// a soul saved without its way (before 12-21) goes on straight up from where it is
		this.ascendYaw = tag.getFloat("AscendYaw");
		this.slant = tag.getFloat("Slant");
		this.anchor = tag.contains("AnchorX") ? new Vec3(tag.getDouble("AnchorX"), tag.getDouble("AnchorY"),
				tag.getDouble("AnchorZ")) : position().subtract(SoulAscensionMotion.offset(initialLifeSpan - lifeSpan,
						initialLifeSpan, ascendYaw, slant));
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		if (originEntity != null) {
			originUUID = originEntity.getUUID();
		}
		if (noResolveEntity != null) {
			noResolveEntityUUID = noResolveEntity.getUUID();
		}
		tag.putInt("Age", this.tickCount);
		tag.putInt("LifeSpan", this.lifeSpan);
		tag.putInt("InitialLifeSpan", this.initialLifeSpan);
		tag.putBoolean("Resolve", resolveCanLvlUp);
		Vec3 ground = getAnchor();
		tag.putDouble("AnchorX", ground.x);
		tag.putDouble("AnchorY", ground.y);
		tag.putDouble("AnchorZ", ground.z);
		tag.putFloat("AscendYaw", ascendYaw);
		tag.putFloat("Slant", slant);
		if (originUUID != null) {
			tag.putUUID("Origin", originUUID);
		}
		if (noResolveEntityUUID != null) {
			tag.putUUID("NoResolve", noResolveEntityUUID);
		}
	}

	@Override
	public void writeSpawnData(RegistryFriendlyByteBuf buf) {
		resolveOriginEntity();
		buf.writeInt(this.lifeSpan);
		buf.writeInt(this.initialLifeSpan);
		buf.writeInt(figure != null ? ORIGIN_LET_GO : this.originEntity != null ? this.originEntity.getId() : -1);
		Vec3 ground = getAnchor();
		buf.writeDouble(ground.x);
		buf.writeDouble(ground.y);
		buf.writeDouble(ground.z);
		buf.writeFloat(this.ascendYaw);
		buf.writeFloat(this.slant);
		if (figure != null) {
			// without the name, which no figure shows and vanilla's codec refuses over 16 characters (another mod's player)
			buf.writeUUID(figure.profile().getId());
			ByteBufCodecs.GAME_PROFILE_PROPERTIES.encode(buf, figure.profile().getProperties());
			buf.writeFloat(figure.scale());
		}
	}

	@Override
	public void readSpawnData(RegistryFriendlyByteBuf buf) {
		this.lifeSpan = buf.readInt();
		this.initialLifeSpan = buf.readInt();
		int originId = buf.readInt();
		// a client that tracks the soul late has its body where it lies now, not where the soul left it, and the soul where
		// it was up to half a second ago: the anchor tells both
		this.anchor = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
		this.ascendYaw = buf.readFloat();
		this.slant = buf.readFloat();
		this.bodyYaw = ascendYaw;
		this.bodyYawO = bodyYaw;
		setPos(pathPosition(true));
		setOldPosAndRot();
		if (originId == ORIGIN_LET_GO) {
			letGo = true;
			GameProfile profile = new GameProfile(buf.readUUID(), "");
			profile.getProperties().putAll(ByteBufCodecs.GAME_PROFILE_PROPERTIES.decode(buf));
			float scale = buf.readFloat();
			if (level().isClientSide()) {
				linkOrigin(SoulPlayerForm.of(level(), profile, scale));
			}
		}
		else if (originId >= 0) {
			if (level().getEntity(originId) instanceof LivingEntity living) {
				linkOrigin(living);
			}
			else {
				pendingOriginId = originId;
			}
		}
	}
}
