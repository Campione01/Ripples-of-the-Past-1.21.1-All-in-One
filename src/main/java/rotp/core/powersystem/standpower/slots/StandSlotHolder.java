package rotp.core.powersystem.standpower.slots;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.entityattachment.SynchronizableEntityData;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.s2c.TrStandSlotPacket;
import rotp.core.powersystem.standpower.StandAwakening;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The extra Stand slots of one host (attachment jojo_ripples:stand_slots): the add-on that enabled them, the slot powers
 * (slot k at index k - 1, saved without the shared progression) and the formation gap. Present only on a host an add-on
 * enabled; it ticks and syncs its slots, one entry in the host's data listeners for all of them.
 */
@ApiStatus.Internal
public class StandSlotHolder implements INBTSerializable<CompoundTag>, TickingEntityData, SynchronizableEntityData {
	public static final int MAX_EXTRA_SLOTS = 7;
	public static final float DEFAULT_GAP = 0.5F;
	public static final float MIN_GAP = 0.25F;
	public static final float MAX_GAP = 2.0F;
	private static final String SLOTS_TAG = "Slots";

	private final LivingEntity host;
	@Nullable private ResourceLocation owner;
	private SlotStandPower[] slots = new SlotStandPower[0];
	private float gap = DEFAULT_GAP;

	public StandSlotHolder(IAttachmentHolder holder) {
		if (!(holder instanceof LivingEntity living)) {
			throw new IllegalArgumentException("Stand slots belong to a living entity: " + holder);
		}
		this.host = living;
		addTicking(host);
		addSynchronization(host);
	}

	public LivingEntity getHost() {
		return host;
	}

	@Nullable
	public ResourceLocation getOwner() {
		return owner;
	}

	public int capacity() {
		return owner != null ? slots.length : 0;
	}

	@Nullable
	public SlotStandPower slot(int slot) {
		if (slot < 1 || slot > capacity()) {
			return null;
		}
		SlotStandPower power = slots[slot - 1];
		power.shareProgression();
		return power;
	}

	/** Sets the owner and the number of extra slots; the slots that stay keep their Stands. */
	public void enable(ResourceLocation owner, int extraSlots) {
		this.owner = owner;
		int count = Mth.clamp(extraSlots, 1, MAX_EXTRA_SLOTS);
		SlotStandPower[] resized = Arrays.copyOf(slots, count);
		for (int i = 0; i < count; i++) {
			if (resized[i] == null) {
				resized[i] = new SlotStandPower(host, i + 1);
			}
		}
		slots = resized;
	}

	public void disable() {
		owner = null;
		slots = new SlotStandPower[0];
	}

	/** Whether a slot from this one up holds a Stand. */
	public boolean holdsFrom(int firstSlot) {
		for (int k = Math.max(firstSlot, 1); k <= capacity(); k++) {
			if (slots[k - 1].getStandInstance().isPresent()) {
				return true;
			}
		}
		return false;
	}

	public boolean holdsAnyStand() {
		for (int k = 1; k <= capacity(); k++) {
			if (slots[k - 1].hasPower()) {
				return true;
			}
		}
		return false;
	}

	public float getGap() {
		return gap;
	}

	public void setGap(float gap) {
		this.gap = Mth.clamp(gap, MIN_GAP, MAX_GAP);
		refreshFormation();
	}

	/** Whether the awakening state is an extra slot's of the host. Asked when a stage is sent, not per tick. */
	public static boolean ownsAwakening(LivingEntity host, StandAwakening awakening) {
		StandSlotHolder holder = host.getExistingData(ModDataAttachmentTypes.STAND_SLOTS.get()).orElse(null);
		if (holder != null) {
			for (SlotStandPower power : holder.slots) {
				if (power.userStandAwakeningState == awakening) {
					return true;
				}
			}
		}
		return false;
	}

	/** Server: a Stand of this host was summoned or put away. */
	public static void onSummonedStandChanged(LivingEntity host) {
		if (!host.level().isClientSide()) {
			host.getExistingData(ModDataAttachmentTypes.STAND_SLOTS.get()).ifPresent(StandSlotHolder::refreshFormation);
		}
	}

	/**
	 * Server: the lane width of the host's formation, the widest of its summoned Stands plus the gap, given to each summoned
	 * Stand of an extra slot. Run when a Stand of the host is summoned or put away, not per tick.
	 */
	public void refreshFormation() {
		if (host.level().isClientSide()) {
			return;
		}
		StandPower base = host.getExistingData(ModDataAttachmentTypes.STAND_POWER.get()).orElse(null);
		StandEntity baseStand = base != null ? base.getSummonedStandEntity() : null;
		float widest = baseStand != null ? baseStand.getBbWidth() : 0;
		for (int k = 1; k <= capacity(); k++) {
			StandEntity stand = slots[k - 1].getSummonedStandEntity();
			if (stand != null) {
				widest = Math.max(widest, stand.getBbWidth());
			}
		}
		float width = widest + gap;
		for (int k = 1; k <= capacity(); k++) {
			StandEntity stand = slots[k - 1].getSummonedStandEntity();
			if (stand != null) {
				stand.setFormationWidth(width);
			}
		}
	}

	@Override
	public void tick() {
		for (int k = 1; k <= capacity(); k++) {
			SlotStandPower power = slots[k - 1];
			if (power.getStandInstance().isPresent() || power.isSummoned()) {
				StandSlotScope.run(host, power, power::tick);
			}
		}
	}

	@Override
	public void syncToTracking(ServerPlayer player) {
		for (int k = 1; k <= capacity(); k++) {
			if (slots[k - 1].getStandInstance().isPresent()) {
				sendTo(slots[k - 1], player);
			}
		}
	}

	static TrStandSlotPacket packetOf(SlotStandPower power) {
		StandEntity stand = power.getSummonedStandEntity();
		return new TrStandSlotPacket(power.getUser().getId(), power.getSlot(),
				power.getStandInstance().map(StandInstance.NetworkData::wrap),
				stand != null && stand.isAddedToLevel() ? stand.getId() : 0, power.getResolveLevel());
	}

	static void sendToTracking(SlotStandPower power) {
		PacketDistributor.sendToPlayersTrackingEntity(power.getUser(), packetOf(power));
	}

	static void sendTo(SlotStandPower power, ServerPlayer player) {
		PacketDistributor.sendToPlayer(player, packetOf(power));
	}

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag nbt = new CompoundTag();
		if (owner == null) {
			return nbt;
		}
		nbt.putString("Owner", owner.toString());
		nbt.putInt("Capacity", slots.length);
		nbt.putFloat("Gap", gap);
		ListTag list = new ListTag();
		for (int k = 1; k <= slots.length; k++) {
			StandPower power = slots[k - 1];
			if (power.getStandInstance().isPresent()) {
				CompoundTag slotNbt = power.serializeNBT(provider);
				slotNbt.putInt("Slot", k);
				list.add(slotNbt);
			}
		}
		nbt.put(SLOTS_TAG, list);
		return nbt;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
		ResourceLocation savedOwner = nbt.contains("Owner", Tag.TAG_STRING) ? ResourceLocation.tryParse(nbt.getString("Owner")) : null;
		slots = new SlotStandPower[0];
		if (savedOwner == null) {
			owner = null;
			return;
		}
		enable(savedOwner, nbt.getInt("Capacity"));
		gap = nbt.contains("Gap", Tag.TAG_FLOAT) ? Mth.clamp(nbt.getFloat("Gap"), MIN_GAP, MAX_GAP) : DEFAULT_GAP;
		ListTag list = nbt.getList(SLOTS_TAG, Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag slotNbt = list.getCompound(i);
			int k = slotNbt.getInt("Slot");
			if (k >= 1 && k <= slots.length) {
				slots[k - 1].deserializeNBT(provider, slotNbt);
			}
		}
	}

	/** The saved {@link StandPower} of each slot with a Stand in it. */
	public static List<CompoundTag> savedPowers(CompoundTag savedSlots) {
		return savedSlots.getList(SLOTS_TAG, Tag.TAG_COMPOUND).stream().map(slot -> (CompoundTag) slot).toList();
	}

	/**
	 * Takes Stands out of saved slots. A slot is saved only while there is a Stand in it, so it goes whole.
	 *
	 * @param savedSlots what {@link #serializeNBT} made, which is changed
	 * @param which      asked with the saved {@link StandPower} of each slot
	 * @return whether a Stand was taken out
	 */
	public static boolean takeStandsOut(CompoundTag savedSlots, Predicate<CompoundTag> which) {
		return savedSlots.getList(SLOTS_TAG, Tag.TAG_COMPOUND).removeIf(slot -> which.test((CompoundTag) slot));
	}
}
