package rotp.core.impl.powers.hamon.entity;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowMotion;
import rotp.core.init.ModEntityTypes;
import rotp.core.impl.powers.pillarman.PillarmanExtendingBodyPartEntity;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class SnakeMufflerEntity extends PillarmanExtendingBodyPartEntity {
	// Separate integer coordinates avoid the packed BlockPos serializer's height range.
	private static final EntityDataAccessor<Boolean> HAS_BLOCK_ANCHOR = SynchedEntityData.defineId(
			SnakeMufflerEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> BLOCK_ANCHOR_X = SynchedEntityData.defineId(
			SnakeMufflerEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> BLOCK_ANCHOR_Y = SynchedEntityData.defineId(
			SnakeMufflerEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> BLOCK_ANCHOR_Z = SynchedEntityData.defineId(
			SnakeMufflerEntity.class, EntityDataSerializers.INT);
	@Nullable private Entity entityToJumpOver;
	@Nullable private UUID targetId;

	public SnakeMufflerEntity(Level level, LivingEntity user) {
		super(ModEntityTypes.SNAKE_MUFFLER.get(), user, level);
	}

	public SnakeMufflerEntity(EntityType<? extends SnakeMufflerEntity> entityType, Level level) {
		super(entityType, level);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(HAS_BLOCK_ANCHOR, false);
		builder.define(BLOCK_ANCHOR_X, 0);
		builder.define(BLOCK_ANCHOR_Y, 0);
		builder.define(BLOCK_ANCHOR_Z, 0);
	}

	public void attachToBlockPos(BlockPos pos) {
		entityData.set(BLOCK_ANCHOR_X, pos.getX());
		entityData.set(BLOCK_ANCHOR_Y, pos.getY());
		entityData.set(BLOCK_ANCHOR_Z, pos.getZ());
		entityData.set(HAS_BLOCK_ANCHOR, true);
	}

	@Override
	protected boolean moveBoundToOwner() {
		if (getOwner() != null && entityData.get(HAS_BLOCK_ANCHOR)) {
			// Donor block attachment changes position without deriving a new movement delta.
			setPos(entityData.get(BLOCK_ANCHOR_X) + 0.5D, entityData.get(BLOCK_ANCHOR_Y) + 0.5D,
					entityData.get(BLOCK_ANCHOR_Z) + 0.5D);
			return true;
		}
		return super.moveBoundToOwner();
	}

	public void setEntityToJumpOver(@Nullable Entity entity) {
		this.entityToJumpOver = entity;
		this.targetId = entity != null ? entity.getUUID() : null;
	}

	@Override
	public void tick() {
		super.tick();
		LivingEntity owner = getOwner();
		if (owner == null || !owner.isAlive()) {
			return;
		}
		resolveJumpTarget();
		if (ownerTicks() - ownerTimeStep() < 4.0D) {
			Vec3 jumpVec = new Vec3(0.0D, 0.45D, 0.0D);
			if (entityToJumpOver != null && entityToJumpOver.isAlive()) {
				Vec3 posDiff = entityToJumpOver.position().subtract(owner.position());
				posDiff = posDiff.subtract(0.0D, posDiff.y, 0.0D);
				double lengthSqr = posDiff.lengthSqr();
				if (lengthSqr < 25.0D) {
					if (lengthSqr > 0.04D) {
						posDiff = posDiff.scale(0.4D / Math.sqrt(lengthSqr));
					}
					jumpVec = posDiff.add(0.0D, (entityToJumpOver.getBbHeight() + 0.5D) / ticksLifespan(), 0.0D);
				}
			}
			float motionRate = EntityTimeRates.rate(EntityTimeRates.Channel.MOTION, owner);
			if (TimeFlowPlayerActions.motionRate(owner) == 1.0F) {
				owner.setDeltaMovement(motionRate < 1.0F ? jumpVec.scale(motionRate) : jumpVec);
			}
			else {
				TimeFlowMotion.setImpulse(owner, jumpVec);
			}
			// a player's own client leaps with its own copy of the scarf; the server's motion would come late and slowed
			if (!(owner instanceof Player)) {
				owner.hurtMarked = true;
			}
		}
		owner.fallDistance = 0.0F;
	}

	private void resolveJumpTarget() {
		if (entityToJumpOver == null && targetId != null && level() instanceof ServerLevel serverLevel) {
			entityToJumpOver = serverLevel.getEntity(targetId);
		}
	}

	// Only inherit an owner slowdown; otherwise keep each world tick of this part as one step.
	@Override
	protected boolean runsInOwnerTime() {
		LivingEntity owner = getOwner();
		return owner != null && (EntityTimeRates.rate(EntityTimeRates.Channel.STAND_ACTIONS, owner) < 1.0F
				|| owner instanceof Mob && EntityTimeRates.rate(EntityTimeRates.Channel.BEING, owner) < 1.0F);
	}

	@Override
	protected boolean shouldExpire(@Nullable Entity owner) {
		// Retain accumulated age if the owner stops being slowed partway through the leap.
		return ownerTicks() > ticksLifespan() || owner != null && !owner.isAlive();
	}

	@Override
	protected Vec3 getNextOriginOffset() {
		return Vec3.ZERO;
	}

	@Override
	public int ticksLifespan() {
		return 10;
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
	protected float movementSpeed() {
		return 0.001F;
	}

	@Override
	public boolean standDamage() {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag nbt) {
		super.addAdditionalSaveData(nbt);
		if (targetId != null) {
			nbt.putUUID("TargetEntity", targetId);
		}
		if (entityData.get(HAS_BLOCK_ANCHOR)) {
			nbt.putIntArray("AttachedBlock", new int[] { entityData.get(BLOCK_ANCHOR_X),
					entityData.get(BLOCK_ANCHOR_Y), entityData.get(BLOCK_ANCHOR_Z) });
		}
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag nbt) {
		super.readAdditionalSaveData(nbt);
		if (nbt.hasUUID("TargetEntity")) {
			targetId = nbt.getUUID("TargetEntity");
		}
		entityData.set(HAS_BLOCK_ANCHOR, false);
		int[] anchor = nbt.getIntArray("AttachedBlock");
		if (anchor.length == 3) {
			attachToBlockPos(new BlockPos(anchor[0], anchor[1], anchor[2]));
		}
	}

	@Override
	public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
		super.writeSpawnData(buffer);
		resolveJumpTarget();
		buffer.writeBoolean(entityToJumpOver != null);
		if (entityToJumpOver != null) {
			buffer.writeInt(entityToJumpOver.getId());
		}
	}

	@Override
	public void readSpawnData(RegistryFriendlyByteBuf additionalData) {
		super.readSpawnData(additionalData);
		entityToJumpOver = additionalData.readBoolean() ? level().getEntity(additionalData.readInt()) : null;
		targetId = entityToJumpOver != null ? entityToJumpOver.getUUID() : null;
	}
}
