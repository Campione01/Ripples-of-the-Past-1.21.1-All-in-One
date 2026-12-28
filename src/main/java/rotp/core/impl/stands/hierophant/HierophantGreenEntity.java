package rotp.core.impl.stands.hierophant;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.StandSpecials;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

public class HierophantGreenEntity extends StandEntity {
	private static final AttributeModifier SPEED_MODIFIER_RETRACTION = new AttributeModifier(
			JojoMod.resLoc("hierophant_green_retraction_speed_boost"), 2.0D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private static final EntityDataAccessor<Integer> PLACED_BARRIERS = SynchedEntityData.defineId(
			HierophantGreenEntity.class, EntityDataSerializers.INT);

	private HGBarrierEntity stringToUser;
	private HGBarrierEntity stringFromStand;
	private final HGBarriersNet netWithoutUser = new HGBarriersNet();
	private boolean tookOverBarriers;
	private final HierophantUnravelling unravelling = new HierophantUnravelling(this);

	public HierophantGreenEntity(EntityType<? extends HierophantGreenEntity> type, Level level) {
		super(type, level);
	}

	@Override
	public void tick() {
		if (!level().isClientSide()) {
			HGBarriersNet placedBarriers = getBarriersNet();
			if (!tookOverBarriers) {
				placedBarriers.setOwnerStand(this);
				tookOverBarriers = true;
			}
			placedBarriers.tick();
			setPlacedBarriersCount(placedBarriers.getSize());
		}
		super.tick();
		if (level().isClientSide()) {
			unravelling.tick();
		}
	}

	/** What of it is threads right now; for its look on a client. */
	public HierophantUnravelling unravelling() {
		return unravelling;
	}

	public HGBarriersNet getBarriersNet() {
		LivingEntity user = getUser();
		return user != null ? HGBarriersNet.of(user) : netWithoutUser;
	}

	/**
	 * Takes down its user's net of placed barriers, the sneaking press of the Barrier ability: the net goes on through a
	 * recall, which was the way to take it down in 1.16.
	 * @return whether there was a net to take down
	 */
	public boolean takeDownPlacedBarriers() {
		HGBarriersNet placedBarriers = getBarriersNet();
		boolean loosePlacedString = stringFromStand != null && stringFromStand.isAlive() && stringFromStand != stringToUser;
		if (level().isClientSide() || placedBarriers.getSize() == 0 && !loosePlacedString) {
			return false;
		}
		placedBarriers.discardAll();
		setPlacedBarriersCount(0);
		if (loosePlacedString) {
			stringFromStand.discard();
		}
		return true;
	}

	@Override
	public void setManuallyControlled(boolean value) {
		if (!level().isClientSide()) {
			AttributeInstance speedAttribute = getAttribute(Attributes.MOVEMENT_SPEED);
			if (speedAttribute != null) {
				speedAttribute.removeModifier(SPEED_MODIFIER_RETRACTION.id());
			}
			boolean summonBarrier = !isManuallyControlled() && value;
			boolean removeBarrier = isManuallyControlled() && !value && followingUserIsEnabled();
			super.setManuallyControlled(value);
			if (summonBarrier) {
				createUserString();
			}
			else if (removeBarrier && stringToUser != null && stringToUser.isAlive() && stringToUser.is(stringFromStand) && speedAttribute != null) {
				speedAttribute.addTransientModifier(SPEED_MODIFIER_RETRACTION);
			}
			return;
		}
		super.setManuallyControlled(value);
	}

	public void createUserString() {
		if (!level().isClientSide() && (stringToUser == null || !stringToUser.isAlive())) {
			stringToUser = new HGBarrierEntity(this, level());
			if (stringFromStand != null && stringFromStand.isAlive()) {
				stringFromStand.discard();
			}
			stringFromStand = stringToUser;
			stringFromStand.withStandSkin(getStandType(), getStandSkin());
			level().addFreshEntity(stringFromStand);
		}
	}

	public boolean canPlaceBarrier() {
		return getPlacedBarriersCount() < getMaxBarriersPlaceable(getUserPower());
	}

	// 1.16 HierophantGreenBarrier.getMaxBarriersPlaceable: the stored Resolve level
	public static int getMaxBarriersPlaceable(StandPower power) {
		return power != null && power.getResolveLevel() >= 4 ? StandSpecials.HG_BARRIERS_RESOLVE.getInt(power)
				: StandSpecials.HG_BARRIERS.getInt(power);
	}

	public boolean hasBarrierAttached() {
		return getPlacedBarriersCount() > 0
				|| stringFromStand != null && stringFromStand.isAlive() && stringFromStand != stringToUser;
	}

	public void attachBarrier(BlockPos blockPos) {
		if (level().isClientSide() || !canPlaceBarrier()) {
			return;
		}
		if (stringFromStand != null && stringFromStand.isAlive()) {
			if (blockPos.equals(stringFromStand.getOriginBlockPos())) {
				return;
			}
			stringFromStand.attachToBlockPos(blockPos);
			HGBarriersNet placedBarriers = getBarriersNet();
			placedBarriers.add(stringFromStand);
			setPlacedBarriersCount(placedBarriers.getSize());
		}
		stringFromStand = new HGBarrierEntity(this, level());
		stringFromStand.setOriginBlockPos(blockPos);
		stringFromStand.withStandSkin(getStandType(), getStandSkin());
		level().addFreshEntity(stringFromStand);
		StandUtil.playStandEntitySound(this, ModSoundEvents.HIEROPHANT_GREEN_BARRIER_PLACED, 1.0F, 1.0F);
	}

	public int getPlacedBarriersCount() {
		return entityData.get(PLACED_BARRIERS);
	}

	private void setPlacedBarriersCount(int value) {
		entityData.set(PLACED_BARRIERS, value);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PLACED_BARRIERS, 0);
	}

	@Override
	protected void setStandFlag(StandFlag flag, boolean value) {
		super.setStandFlag(flag, value);
		if (!level().isClientSide() && flag == StandFlag.BEING_RETRACTED && !value && isCloseToUser()) {
			if (stringToUser != null && stringToUser.isAlive() && stringToUser.is(stringFromStand)) {
				AttributeInstance speedAttribute = getAttribute(Attributes.MOVEMENT_SPEED);
				if (speedAttribute != null) {
					speedAttribute.removeModifier(SPEED_MODIFIER_RETRACTION.id());
				}
				stringToUser.discard();
			}
		}
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		if (!level().isClientSide()) {
			// the strings still tied to the Stand end with it; the placed ones stay, and end with their user (HGBarrierEntity)
			discardIfNotPlaced(stringToUser);
			discardIfNotPlaced(stringFromStand);
		}
		super.remove(reason);
	}

	private static void discardIfNotPlaced(@Nullable HGBarrierEntity string) {
		if (string != null && string.isAlive() && !string.isAttachedToBlock()) {
			string.discard();
		}
	}

	@Override
	public void setSelectedSkin(Optional<ResourceLocation> standSkin) {
		super.setSelectedSkin(standSkin);
		getBarriersNet().setStandSkin(standSkin);
		if (stringToUser != null) {
			stringToUser.withStandSkin(standSkin);
		}
		if (stringFromStand != null) {
			stringFromStand.withStandSkin(standSkin);
		}
	}
}
