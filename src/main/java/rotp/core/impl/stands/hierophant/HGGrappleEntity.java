package rotp.core.impl.stands.hierophant;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.entity.SteeredMotion;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.customobjects.entity_projectile.PulledBodies;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget.TargetType;
import rotp.core.util.functions.JojoModUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class HGGrappleEntity extends OwnerBoundProjectileEntity {
	private static final EntityDataAccessor<Integer> ATTACHED_ENTITY = SynchedEntityData.defineId(HGGrappleEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> BIND_ENTITIES = SynchedEntityData.defineId(HGGrappleEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> ATTACHED_TO_BLOCK = SynchedEntityData.defineId(HGGrappleEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<BlockPos> BLOCK_ATTACHED_TO = SynchedEntityData.defineId(HGGrappleEntity.class, EntityDataSerializers.BLOCK_POS);
	private boolean placedBarrier;
	private double distance;
	@Nullable
	private UUID attachedEntityUUID;
	private final PulledBodies pulled = new PulledBodies();

	public HGGrappleEntity(LivingEntity shooter, Level level) {
		super(ModEntityTypes.HG_GRAPPLE.get(), shooter, level);
	}

	public HGGrappleEntity(EntityType<? extends HGGrappleEntity> type, Level level) {
		super(type, level);
	}

	@Override
	public int ticksLifespan() {
		return !isAttachedToAnEntity() && !isAttachedToBlock() ? 40 : Integer.MAX_VALUE;
	}

	@Override
	protected float getBaseDamage() {
		return 0.0F;
	}

	@Override
	protected float getMaxHardnessBreakable() {
		return 0.0F;
	}

	@Override
	public boolean standDamage() {
		return true;
	}

	@Override
	public boolean isBodyPart() {
		return true;
	}

	@Override
	protected boolean shouldFollowOwner() {
		return false;
	}

	@Override
	protected boolean runsInOwnerTime() {
		return true;
	}

	@Override
	protected Vec3 getOwnerRelativeOffset() {
		return new Vec3(-0.3D, -0.2D, 0.55D);
	}

	public void setBindEntities(boolean bindEntities) {
		entityData.set(BIND_ENTITIES, bindEntities);
	}

	public boolean isBindEntities() {
		return entityData.get(BIND_ENTITIES);
	}

	@Override
	public void tick() {
		pulled.letGo();
		resolveAttachedEntity();
		super.tick();
		if (!isAlive()) {
			return;
		}
		if (!level().isClientSide() && !isMatchingHeldGrappleAction()) {
			discard();
			return;
		}
		LivingEntity bound = getEntityAttachedTo();
		if (bound != null) {
			LivingEntity owner = getOwner();
			if (!bound.isAlive()) {
				if (!level().isClientSide()) {
					discard();
				}
			}
			else if (owner != null) {
				Vec3 vecToOwner = owner.position().subtract(bound.position());
				if (vecToOwner.length() < 2) {
					if (!level().isClientSide()) {
						discard();
					}
				}
				else {
					pulled.pull(owner, bound, vecToOwner.normalize().scale(1));
					bound.fallDistance = 0;
					bound.getRootVehicle().fallDistance = 0;
				}
			}
		}
	}

	@Override
	protected void moveProjectile() {
		LivingEntity bound = getEntityAttachedTo();
		if (bound != null) {
			updateAttachedPosition(bound);
			setDeltaMovement(Vec3.ZERO);
			return;
		}
		if (isAttachedToBlock()) {
			BlockPos blockPos = getBlockPosAttachedTo();
			setPos(blockPos.getX() + 0.5D, blockPos.getY() + 0.5D, blockPos.getZ() + 0.5D);
			setDeltaMovement(Vec3.ZERO);
			pullOwnerToBlock();
			return;
		}
		moveOwnerBoundGrapple();
	}

	private void moveOwnerBoundGrapple() {
		LivingEntity owner = getOwner();
		if (owner == null) {
			if (!level().isClientSide()) {
				discard();
			}
			return;
		}
		setRot(owner.getYRot(), owner.getXRot());
		distance += movementSpeed() * speedFactor * ownerTimeStep();
		Vec3 origin = ownerPosition(1.0F, false);
		// 1.16 flew beside the crosshair, past a single block under it: a deliberate difference
		Vec3 direction = isBindEntities() ? Vec3.directionFromRotation(owner.getXRot(), owner.getYRot())
				: directionToCrosshair(owner, origin, movementSpeed() * speedFactor * ticksLifespan());
		Vec3 next = origin.add(direction.scale(distance));
		Vec3 pos = position();
		setDeltaMovement(next.subtract(pos));
		xo = pos.x;
		yo = pos.y;
		zo = pos.z;
		xOld = pos.x;
		yOld = pos.y;
		zOld = pos.z;
		setPos(next);
	}

	private void pullOwnerToBlock() {
		LivingEntity owner = getOwner();
		if (owner == null) {
			if (!level().isClientSide()) {
				discard();
			}
			return;
		}
		Vec3 vecFromOwner = position().subtract(owner.position());
		if (vecFromOwner.lengthSqr() > 4) {
			Vec3 grappleVec = vecFromOwner.normalize().scale(2);
			Entity entity = owner;
			if (owner instanceof StandEntity stand && stand.isFollowingUser()) {
				LivingEntity user = stand.getUser();
				if (user != null) {
					entity = user;
				}
			}
			entity = entity.getRootVehicle();
			entity.setDeltaMovement(PulledBodies.atRateOf(entity, grappleVec, false));
			entity.fallDistance = 0;
			SteeredMotion.tellClients(entity);
		}
		else if (!level().isClientSide()) {
			discard();
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		if (!(entity instanceof LivingEntity)) {
			return false;
		}
		LivingEntity owner = getOwner();
		if (owner != null) {
			if (entity.is(owner)) {
				return false;
			}
			if (owner instanceof StandEntity stand) {
				LivingEntity user = stand.getUser();
				if (user != null && entity.is(user) && stand.isFollowingUser()) {
					return false;
				}
			}
		}
		return true;
	}

	@Override
	protected boolean hurtTarget(Entity target, @Nullable LivingEntity owner) {
		if (getEntityAttachedTo() == null && isBindEntities() && target instanceof LivingEntity livingTarget) {
			if (!JojoModUtil.isTargetBlocking(livingTarget)) {
				attachToEntity(livingTarget);
				playSound(ModSoundEvents.HIEROPHANT_GREEN_GRAPPLE_CATCH.get(), 1.0F, 1.0F);
				return true;
			}
		}
		return false;
	}

	@Override
	protected void afterBlockHit(BlockHitResult blockRayTraceResult, boolean brokenBlock) {
		BlockPos blockHitPos = blockRayTraceResult.getBlockPos();
		if (level().getBlockState(blockHitPos).is(Blocks.BARRIER)) {
			discard();
			return;
		}
		if (!brokenBlock && !isBindEntities()) {
			if (!isAttachedToBlock()) {
				playSound(ModSoundEvents.HIEROPHANT_GREEN_GRAPPLE_CATCH.get(), 1.0F, 1.0F);
				attachToBlockPos(blockHitPos);
			}
			placeBarrier(blockHitPos);
		}
	}

	private boolean isMatchingHeldGrappleAction() {
		LivingEntity owner = getOwner();
		if (!(owner instanceof StandEntity stand)) {
			return false;
		}
		EntityActionInstance curAction = stand.getCurStandAction();
		if (curAction == null || curAction.getPhase() != ActionPhase.PERFORM || curAction.ability.getAbilityId() == null) {
			return false;
		}
		String expectedAction = isBindEntities() ? "grapple_entity" : "grapple";
		return expectedAction.equals(curAction.ability.getAbilityId().nameInMoveset());
	}

	private void placeBarrier(BlockPos blockPos) {
		if (!level().isClientSide() && !placedBarrier && getOwner() instanceof HierophantGreenEntity hierophant) {
			if (hierophant.hasBarrierAttached()) {
				hierophant.attachBarrier(blockPos);
			}
			placedBarrier = true;
		}
	}

	@Override
	protected void breakProjectile(TargetType targetType, HitResult hitTarget) {
		if (!isAttachedToAnEntity() && !isAttachedToBlock()) {
			if (targetType == TargetType.BLOCK && isBindEntities() || targetType == TargetType.EMPTY) {
				super.breakProjectile(targetType, hitTarget);
			}
		}
	}

	@Nullable
	public LivingEntity getEntityAttachedTo() {
		int entityId = entityData.get(ATTACHED_ENTITY);
		if (entityId < 0) {
			return null;
		}
		Entity entity = level().getEntity(entityId);
		return entity instanceof LivingEntity living ? living : null;
	}

	public boolean isAttachedTo(LivingEntity target) {
		return getEntityAttachedTo() == target || target.getUUID().equals(attachedEntityUUID);
	}

	public void releaseAttachedTarget(LivingEntity target) {
		// This pull may have moved the victim's mount. Only the selected body has its motion reset here.
		pulled.forgetAllBut(target);
		discard();
	}

	public boolean isAttachedToAnEntity() {
		return getEntityAttachedTo() != null;
	}

	public void attachToEntity(LivingEntity target) {
		attachedEntityUUID = null;
		entityData.set(ATTACHED_ENTITY, target.getId());
		markGrappleActionCaughtEntity();
		updateAttachedPosition(target);
		setDeltaMovement(Vec3.ZERO);
	}

	private void resolveAttachedEntity() {
		if (!level().isClientSide() && attachedEntityUUID != null && entityData.get(ATTACHED_ENTITY) < 0
				&& level() instanceof ServerLevel serverLevel) {
			Entity entity = serverLevel.getEntity(attachedEntityUUID);
			if (entity instanceof LivingEntity living) {
				attachToEntity(living);
				attachedEntityUUID = null;
			}
		}
	}

	private void markGrappleActionCaughtEntity() {
		if (getOwner() instanceof StandEntity stand) {
			EntityActionInstance curAction = stand.getCurStandAction();
			if (curAction instanceof HierophantGrappleAbility.GrappleShot grapple) {
				grapple.setCaughtEntity(true);
			}
		}
	}

	public boolean isAttachedToBlock() {
		return entityData.get(ATTACHED_TO_BLOCK);
	}

	public void attachToBlockPos(BlockPos blockPos) {
		entityData.set(BLOCK_ATTACHED_TO, blockPos);
		entityData.set(ATTACHED_TO_BLOCK, true);
	}

	public BlockPos getBlockPosAttachedTo() {
		return entityData.get(BLOCK_ATTACHED_TO);
	}

	private void updateAttachedPosition(LivingEntity target) {
		setPos(target.getX(), target.getY(0.5D), target.getZ());
	}

	private double movementSpeed() {
		return 4.0D;
	}

	@Override
	public void onRemovedFromLevel() {
		super.onRemovedFromLevel();
		pulled.letGo();
	}

	@Override
	public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
		super.writeSpawnData(buffer);
		buffer.writeDouble(distance);
	}

	@Override
	public void readSpawnData(RegistryFriendlyByteBuf additionalData) {
		super.readSpawnData(additionalData);
		distance = additionalData.readDouble();
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag nbt) {
		super.addAdditionalSaveData(nbt);
		nbt.putDouble("Distance", distance);
		nbt.putBoolean("BindEntities", isBindEntities());
		nbt.putBoolean("PlacedBarrier", placedBarrier);
		LivingEntity attached = getEntityAttachedTo();
		if (attached != null) {
			nbt.putUUID("AttachedEntity", attached.getUUID());
		}
		if (isAttachedToBlock()) {
			BlockPos blockPos = getBlockPosAttachedTo();
			nbt.putBoolean("AttachedToBlock", true);
			nbt.putInt("AttachedBlockX", blockPos.getX());
			nbt.putInt("AttachedBlockY", blockPos.getY());
			nbt.putInt("AttachedBlockZ", blockPos.getZ());
		}
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag nbt) {
		super.readAdditionalSaveData(nbt);
		distance = nbt.getDouble("Distance");
		setBindEntities(nbt.getBoolean("BindEntities"));
		placedBarrier = nbt.getBoolean("PlacedBarrier");
		attachedEntityUUID = nbt.hasUUID("AttachedEntity") ? nbt.getUUID("AttachedEntity") : null;
		if (nbt.getBoolean("AttachedToBlock")) {
			attachToBlockPos(new BlockPos(nbt.getInt("AttachedBlockX"), nbt.getInt("AttachedBlockY"), nbt.getInt("AttachedBlockZ")));
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ATTACHED_ENTITY, -1);
		builder.define(BIND_ENTITIES, false);
		builder.define(ATTACHED_TO_BLOCK, false);
		builder.define(BLOCK_ATTACHED_TO, BlockPos.ZERO);
	}
}
