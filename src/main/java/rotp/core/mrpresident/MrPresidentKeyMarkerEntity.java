package rotp.core.mrpresident;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.world.dimension.ModDimensions;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * The rotp_mrpresident add-on's key marker: the key that floats where a player who holds Mr. President went into his
 * room, there while he is inside. It goes once he is out, or another marker took its place.
 */
public class MrPresidentKeyMarkerEntity extends Entity {
	@Nullable private UUID owner;

	public MrPresidentKeyMarkerEntity(EntityType<? extends MrPresidentKeyMarkerEntity> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	public void setOwner(UUID owner) {
		this.owner = owner;
	}

	@Nullable
	public UUID getOwner() {
		return owner;
	}

	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel level && tickCount % 20 == 0) {
			if (owner == null) {
				discard();
				return;
			}
			UUID current = MrPresidentRoomStateOwner.get(level.getServer()).getMarker(owner);
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
			if (!getUUID().equals(current) || player != null && player.level().dimension() != ModDimensions.MR_PRESIDENT) {
				discard();
			}
		}
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean isNoGravity() {
		return true;
	}

	@Override
	public boolean isInvulnerableTo(DamageSource source) {
		return !source.is(DamageTypes.FELL_OUT_OF_WORLD);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {}

	@Override
	protected void readAdditionalSaveData(CompoundTag nbt) {
		owner = nbt.hasUUID("Owner") ? nbt.getUUID("Owner") : null;
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag nbt) {
		if (owner != null) {
			nbt.putUUID("Owner", owner);
		}
	}

	@Override
	public boolean shouldBeSaved() {
		return super.shouldBeSaved() && owner != null;
	}
}
