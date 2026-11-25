package rotp.core.api.creature;

import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * A follower's standing settings, set by its owner on the follower panel (attachment
 * {@code jojo_ripples:follower_settings}, saved with the creature): whether it follows him, and what it does on its own
 * ({@link FollowerMode}), under the numbers of the profile they were set under ({@link FollowerRules}). They are not
 * orders: they have no time, they act under every order (ControlBand.ROUTINE), and only while the creature is still
 * bonded to the owner who set them. Set them through {@link CreaturePanels#setSettings}, which checks the owner and his
 * profile's rules.
 */
public final class FollowerSettings implements INBTSerializable<CompoundTag> {
	@Nullable private UUID owner;
	private boolean follow;
	private FollowerMode mode = FollowerMode.IDLE;
	@Nullable private ResourceLocation profile;
	// the routine's live requests (not saved: asked again after a load)
	@Nullable private ControlHandle moveHandle;
	@Nullable private ControlHandle targetHandle;
	@Nullable private ItemEntity pickupTarget;

	@Nullable
	public static FollowerSettings existing(Mob mob) {
		return mob.getExistingDataOrNull(ModDataAttachmentTypes.FOLLOWER_SETTINGS);
	}

	public static FollowerSettings of(Mob mob) {
		return mob.getData(ModDataAttachmentTypes.FOLLOWER_SETTINGS);
	}

	/** The owner who set them: they act only while the creature is still his. */
	@Nullable
	public UUID owner() {
		return owner;
	}

	public boolean follow() {
		return follow;
	}

	public FollowerMode mode() {
		return mode;
	}

	/** The profile they were set under, whose numbers they use; null for none. */
	@Nullable
	public ResourceLocation profile() {
		return profile;
	}

	public boolean isDefault() {
		return !follow && mode == FollowerMode.IDLE;
	}

	/** The numbers they act by: their profile's, or the core's when it is gone. */
	public FollowerRules rules() {
		CommanderProfile owner = profile != null ? CreatureOrders.profile(profile) : null;
		return owner != null ? owner.followerRules() : FollowerRules.DEFAULT;
	}

	@ApiStatus.Internal
	public void set(UUID owner, boolean follow, FollowerMode mode, @Nullable ResourceLocation profile) {
		this.owner = owner;
		this.follow = follow;
		this.mode = mode != null ? mode : FollowerMode.IDLE;
		this.profile = profile;
	}

	@ApiStatus.Internal
	@Nullable
	public ControlHandle moveHandle() {
		return moveHandle;
	}

	@ApiStatus.Internal
	public void setMoveHandle(@Nullable ControlHandle handle) {
		this.moveHandle = handle;
	}

	@ApiStatus.Internal
	@Nullable
	public ControlHandle targetHandle() {
		return targetHandle;
	}

	@ApiStatus.Internal
	public void setTargetHandle(@Nullable ControlHandle handle) {
		this.targetHandle = handle;
	}

	@ApiStatus.Internal
	@Nullable
	public ItemEntity pickupTarget() {
		return pickupTarget;
	}

	@ApiStatus.Internal
	public void setPickupTarget(@Nullable ItemEntity drop) {
		this.pickupTarget = drop;
	}

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag tag = new CompoundTag();
		if (owner != null) {
			tag.putUUID("Owner", owner);
		}
		tag.putBoolean("Follow", follow);
		tag.putString("Mode", mode.id());
		if (profile != null) {
			tag.putString("Profile", profile.toString());
		}
		return tag;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
		owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
		follow = tag.getBoolean("Follow");
		FollowerMode read = FollowerMode.byId(tag.getString("Mode"));
		mode = read != null ? read : FollowerMode.IDLE;
		profile = tag.contains("Profile") ? ResourceLocation.tryParse(tag.getString("Profile")) : null;
		moveHandle = null;
		targetHandle = null;
		pickupTarget = null;
	}
}
