package rotp.core.customobjects.entity_projectile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.entity.TargetContact;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.client.ClientProxy;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.PersonalTime;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Slice 5a framework extension — owner-bound projectile base.
 *
 * <p>Abstract subclass of {@link ModdedProjectileEntity} that re-anchors itself
 * relative to its owner each tick (when {@link #shouldFollowOwner()} returns true).
 * Used by HG barrier (4 stationary nodes around user), HG grapple (tether anchor),
 * legacy SC rapier-on-stand-arm anchor, and any future tether-style projectile.</p>
 *
 * <p>Slice 5a delivers the abstract anchor behavior. Subclass migration of
 * existing HG / SC projectiles is consumed by Slice 5b family follow-ups.</p>
 */
public abstract class OwnerBoundProjectileEntity extends ModdedProjectileEntity {
	private double ownerTicks;
	private float ownerTimeStep = 1.0F;

	protected OwnerBoundProjectileEntity(EntityType<? extends OwnerBoundProjectileEntity> type, LivingEntity shooter, Level level) {
		super(type, shooter, level);
	}

	protected OwnerBoundProjectileEntity(EntityType<? extends OwnerBoundProjectileEntity> type, Level level) {
		super(type, level);
	}

	@Override
	public void tick() {
		ownerTimeStep = nextOwnerTimeStep();
		ownerTicks += ownerTimeStep;
		LivingEntity owner = getOwner();
		if (!level().isClientSide() && owner != null && owner.isAlive() && followsOwnerSize()) {
			updateOwnerSize(owner);
		}
		if (owner != null && shouldFollowOwner()) {
			Vec3 offset = ownerOffset();
			setPos(owner.getX() + offset.x, owner.getY() + offset.y, owner.getZ() + offset.z);
			setDeltaMovement(Vec3.ZERO);
		}
		super.tick();
	}

	/**
	 * Whether this body part flies, turns back and expires in its owner's time (a Stand's user for a Stand).
	 * It follows the owner's STAND_ACTIONS rate or a slower BEING rate for mob owners. Such a part counts
	 * {@link #ownerTicks()} where it would count tickCount and scales a distance it moves a tick by
	 * {@link #ownerTimeStep()}; at rate 1 both are the same.
	 */
	protected boolean runsInOwnerTime() {
		return false;
	}

	/** The body part advances relative motion and lifetime itself while its body is updated every server tick. */
	public final boolean usesOwnerTimeSteps() {
		return runsInOwnerTime();
	}

	/** This part's age in its owner's time; tickCount at rate 1. */
	protected final double ownerTicks() {
		return ownerTicks;
	}

	/** What this tick adds to {@link #ownerTicks()}. */
	protected final float ownerTimeStep() {
		return ownerTimeStep;
	}

	/** The server ticks until its lifespan ends at its owner's rate now, for an effect that lasts as long as this part. */
	protected final int serverTicksLeftInLifespan() {
		return (int) Math.ceil((ticksLifespan() - ownerTicks) / ownerTimeRate());
	}

	private float ownerTimeRate() {
		if (!runsInOwnerTime()) {
			return 1.0F;
		}
		if (level().isClientSide() && getOwner() instanceof StandEntity stand) {
			return stand.ownerTimeActionRate();
		}
		if (!EntityTimeRates.hasProviders()) {
			return 1.0F;
		}
		Entity subject = EntityTimeRates.timeSubject(this);
		if (subject != this) {
			return EntityTimeRates.standRate(EntityTimeRates.Channel.STAND_ACTIONS, subject);
		}
		LivingEntity owner = getOwner();
		LivingEntity user = owner instanceof StandEntity stand ? stand.getUser() : owner;
		if (user == null) {
			return 1.0F;
		}
		float rate = EntityTimeRates.rate(EntityTimeRates.Channel.STAND_ACTIONS, user);
		if (user instanceof Mob) {
			// A mob held back by skipped ticks may not report an action rate. Its part still ticks every tick.
			float beingRate = EntityTimeRates.rate(EntityTimeRates.Channel.BEING, user);
			if (beingRate < 1.0F) {
				rate = Math.min(rate, beingRate);
			}
		}
		return Math.min(rate, EntityTimeRates.MAX_RATE);
	}

	// ENTITY_TICK already changes how many times a server ticks this part (Made in Heaven's mode B): a tick there is
	// a smaller share of its owner's time, or its owner's rate would count twice. Clients tick it once a tick.
	private float nextOwnerTimeStep() {
		float step = ownerTimeRate();
		if (runsInOwnerTime()) {
			step = PersonalTime.combine(step, EntityTimeRates.personalRate(this));
			if (!level().isClientSide()) {
				float scheduled = Math.min(LevelTickRateState.scheduledRate(this), EntityTimeRates.MAX_RATE);
				return scheduled == 0.0F ? 0.0F : step / scheduled;
			}
		}
		return step;
	}

	@Override
	protected boolean shouldExpire(@Nullable Entity owner) {
		return runsInOwnerTime()
				? ownerTicks > ticksLifespan() || owner != null && !owner.isAlive()
				: super.shouldExpire(owner);
	}

	// a part of its owner's body, drawn from it and moved by it
	@Override
	protected boolean goesOnWithoutItsStand() {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag nbt) {
		super.addAdditionalSaveData(nbt);
		nbt.putDouble("OwnerTicks", ownerTicks);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag nbt) {
		super.readAdditionalSaveData(nbt);
		ownerTicks = nbt.contains("OwnerTicks") ? nbt.getDouble("OwnerTicks") : tickCount;
	}

	@Override
	public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
		super.writeSpawnData(buffer);
		buffer.writeDouble(ownerTicks);
	}

	@Override
	public void readSpawnData(RegistryFriendlyByteBuf additionalData) {
		super.readSpawnData(additionalData);
		ownerTicks = additionalData.readDouble();
	}

	/**
	 * @return true when the projectile should track the owner's position each tick.
	 */
	protected abstract boolean shouldFollowOwner();

	/** Attached limbs and strings follow the owner even while their tip moves independently. */
	protected boolean followsOwnerSize() {
		return true;
	}

	/**
	 * @return offset from the owner's position. Default zero (sticks to owner exactly).
	 */
	protected Vec3 ownerOffset() {
		return Vec3.ZERO;
	}

	public Vec3 getOriginPoint(float partialTick) {
		return ownerPosition(partialTick, isBodyPart());
	}

	protected Vec3 ownerPosition(float partialTick) {
		return ownerPosition(partialTick, false);
	}

	protected Vec3 ownerPosition(float partialTick, boolean useBodyRotation) {
		LivingEntity owner = getOwner();
		if (owner != null) {
			float yRot = useBodyRotation
					? Mth.lerp(partialTick, owner.yBodyRotO, owner.yBodyRot)
					: Mth.lerp(partialTick, owner.yRotO, owner.getYRot());
			return getPos(owner, partialTick, 
					yRot, 
					Mth.lerp(partialTick, owner.xRotO, owner.getXRot()));
		}
		return getPosition(partialTick);
	}

	public boolean isBodyPart() {
		return false;
	}

	public boolean ownerInvisibility() {
		return isBodyPart();
	}

	public boolean canTickInStoppedTime() {
		return false;
	}

	@Override
	public boolean isInvisible() {
		LivingEntity owner = getOwner();
		return ownerInvisibility() && owner != null && owner.isInvisible() || super.isInvisible();
	}

	@Override
	public boolean isInvisibleTo(Player player) {
		LivingEntity owner = getOwner();
		return ownerInvisibility() && owner != null && owner.isInvisibleTo(player) || super.isInvisibleTo(player);
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().expandTowards(getOriginPoint(1.0F).subtract(position()));
	}

	/**
	 * Which way a string flies from the hand to what the crosshair meets, a block or whatever the string can hit: the
	 * crosshair of its shooter, or of the user its shooter follows. Straight along the shooter's look if it meets nothing,
	 * or something behind the hand, and for a Stand that is away from its user.
	 *
	 * @param reach how far the string can fly, in blocks
	 * @return of length 1
	 */
	protected final Vec3 directionToCrosshair(LivingEntity shooter, Vec3 hand, double reach) {
		Vec3 look = Vec3.directionFromRotation(shooter.getXRot(), shooter.getYRot());
		LivingEntity aiming = shooter instanceof StandEntity stand ? stand.isFollowingUser() ? stand.getUser() : null : shooter;
		if (aiming == null) {
			return look;
		}
		Vec3 eyes = aiming.getEyePosition();
		Vec3 end = eyes.add(Vec3.directionFromRotation(aiming.getXRot(), aiming.getYRot()).scale(reach));
		HitResult block = HitResultUtil.clipBlocks(
				new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, aiming), level());
		Vec3 blockOrEnd = block.getLocation();
		Vec3 met = TargetContacts.projectileRay(level(), aiming, eyes, blockOrEnd, new AABB(eyes, blockOrEnd).inflate(1.0D), 0,
				(contact, body) -> canHitEntity(contact) && !contact.isPassengerOfSameVehicle(aiming))
				.map(TargetContact::hitPoint).orElse(block.getType() == HitResult.Type.MISS ? null : blockOrEnd);
		if (met == null) {
			return look;
		}
		Vec3 way = met.subtract(hand);
		return way.dot(look) > 0 ? way.normalize() : look;
	}

	@Override
	protected HitResult[] rayTrace() {
		Vec3 start = getOriginPoint(1.0F);
		Vec3 end = position().add(getDeltaMovement());
		Vec3 ray = start.subtract(end);
		if (ray.lengthSqr() < 1.0E-7D) {
			return new HitResult[0];
		}

		AABB rayBox = getBoundingBox().expandTowards(ray).inflate(1.0D);
		double minDistanceSqr = ray.lengthSqr();
		double inflation = getBbWidth() / 2.0D;
		List<EntityHitResult> hits = new ArrayList<>();
		for (Entity target : TargetContacts.candidates(level(), this, rayBox, this::canHitEntity)) {
			AABB targetBox = target.getBoundingBox().inflate(target.getPickRadius() + inflation);
			Optional<Vec3> clip = targetBox.clip(start, end);
			if (targetBox.contains(start)) {
				hits.add(new EntityHitResult(target, clip.orElse(start)));
			}
			else if (clip.isPresent()) {
				Vec3 hitPos = clip.get();
				double distanceSqr = start.distanceToSqr(hitPos);
				if (distanceSqr < minDistanceSqr || minDistanceSqr == 0.0D) {
					if (target.getRootVehicle() == getRootVehicle() && !target.canRiderInteract()) {
						if (minDistanceSqr == 0.0D) {
							hits.add(new EntityHitResult(target, hitPos));
						}
					}
					else {
						hits.add(new EntityHitResult(target, hitPos));
					}
				}
			}
		}

		if (hits.isEmpty()) {
			return new HitResult[] { level().clip(new ClipContext(start, end,
					ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this)) };
		}
		hits.sort(Comparator.comparingDouble(hit -> hit.getLocation().distanceToSqr(start)));
		return hits.toArray(HitResult[]::new);
	}

	/**
	 * 1.16 OwnerBoundProjectileEntity.hurtTarget: unless this is overridden to true, the hit is a plain hurt, which
	 * the target's hurt cooldown refuses or cuts to the excess over its last hit. The mod's projectile damage types
	 * skip that cooldown (minecraft:bypasses_cooldown), so the rule is applied here.
	 */
	protected boolean shouldHurtThroughInvulTicks() {
		return false;
	}

	@Override
	protected boolean hurtTarget(Entity target, DamageSource dmgSource, float dmgAmount) {
		return shouldHurtThroughInvulTicks() ? super.hurtTarget(target, dmgSource, dmgAmount)
				: LimitBreakingHits.withStandVisibility(dmgSource,
						() -> DamageUtil.hurtRespectingCooldown(target, dmgSource, dmgAmount));
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		if (level().isClientSide()) {
			Player clientPlayer = ClientProxy.getClientPlayer();
			if (clientPlayer != null && getOwner() == clientPlayer) {
				return true;
			}
		}
		return super.shouldRenderAtSqrDistance(distance);
	}

	@Override
	public SoundSource getSoundSource() {
		LivingEntity owner = getOwner();
		return owner != null ? owner.getSoundSource() : super.getSoundSource();
	}

	@Override
	public boolean isSilent() {
		LivingEntity owner = getOwner();
		return owner != null ? owner.isSilent() : super.isSilent();
	}
}
