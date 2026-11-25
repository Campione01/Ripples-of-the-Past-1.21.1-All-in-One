package rotp.core.powersystem.standpower.slots;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.stand.StandSlots;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.mobcontrol.MobControlTicks;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * The Stand power of an extra slot (StandSlots): its user is the host, so every friend-or-foe, damage, credit and Stand
 * user rule sees the host. All slots of a host keep one progression map, slot 0's; the host's STAND_* attributes and
 * the sync packets keyed by the host stay slot 0's, and this power speaks through its own slot packet instead.
 */
@ApiStatus.Internal
public class SlotStandPower extends StandPower {
	private static final String POWERS_DATA = "powersData";
	private final int slot;

	public SlotStandPower(LivingEntity host, int slot) {
		super(host);
		this.slot = slot;
		shareProgression();
	}

	@Override
	public int getSlot() {
		return slot;
	}

	// the slot holder ticks and syncs its slots: a host's data listeners keep one entry per class
	@Override
	public void addTicking(Entity entity) {}

	@Override
	public void addSynchronization(Entity entity) {}

	@Override
	public void addPostNbtReadCallback(Entity entity) {}

	/** Slot 0's power of the host may be replaced when the host loads; the map follows it. */
	void shareProgression() {
		shareProgressionWith(user.getData(ModDataAttachmentTypes.STAND_POWER.get()));
	}

	@Override
	public void tick() {
		shareProgression();
		super.tick();
	}

	@Override
	protected void applyStandStatsToUser() {}

	@Override
	protected void syncStandInstance() {
		if (!user.level().isClientSide()) {
			StandSlotHolder.sendToTracking(this);
		}
	}

	@Override
	protected void syncStandInstanceIfDirty() {
		standInstance.ifPresent(stand -> {
			if (stand.clearDirty()) {
				syncStandInstance();
			}
		});
	}

	@Override
	protected void sendStaminaToTracking(float stamina) {}

	@Override
	protected void syncSkin() {
		syncStandInstance();
	}

	@Override
	public void sendStandEntityLink(int standEntityId) {
		syncStandInstance();
	}

	@Override
	protected void onMobStandChanged(Mob mob, boolean hasStand) {
		MobControlTicks.onStandChanged(mob, StandSlots.holdsAnyStand(mob));
	}

	@Override
	public void syncToPlayer(ServerPlayer player) {}

	@Override
	public void syncToTracking(ServerPlayer player) {
		StandSlotHolder.sendTo(this, player);
	}

	@Override
	public void onPlayerClone(Player newPlayer, boolean wasDeath) {}

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag nbt = super.serializeNBT(provider);
		nbt.remove(POWERS_DATA);
		return nbt;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
		CompoundTag own = nbt.copy();
		own.remove(POWERS_DATA);
		super.deserializeNBT(provider, own);
	}

	@Override
	public void afterNbtRead() {}
}
