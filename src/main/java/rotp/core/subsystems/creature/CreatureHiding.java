package rotp.core.subsystems.creature;

import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureHideEvent;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.world.FinishedChunks;
import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * A creature held hidden inside a block or a non-living entity (attachment {@code jojo_ripples:creature_hiding}, saved
 * with it, so a reload or a restart keeps it hidden): unseen, silent, its AI held, no gravity, no collision, moving with
 * the entity it is in; never a target and never hurt (CreatureDisguise.isDisguised). The Disguise order and add-ons'
 * own orders hold and release it (CreatureDisguise.hold / release); the core sets no size rule here.
 */
@ApiStatus.Internal
public final class CreatureHiding implements INBTSerializable<CompoundTag> {
	/** Tracking clients need the held flag for crosshair picking. The hiding place stays server-side. */
	public static final AttachmentSyncHandler<CreatureHiding> SYNC = new AttachmentSyncHandler<>() {
		@Override
		public void write(RegistryFriendlyByteBuf buffer, CreatureHiding hiding, boolean initialSync) {
			buffer.writeBoolean(hiding.held);
		}

		@Override
		@Nullable
		public CreatureHiding read(IAttachmentHolder holder, RegistryFriendlyByteBuf buffer, @Nullable CreatureHiding previous) {
			if (!buffer.readBoolean()) {
				return null;
			}
			CreatureHiding hiding = new CreatureHiding();
			hiding.held = true;
			return hiding;
		}
	};

	/** How often the place is looked at, and how long an entity place may be missing (unloaded) before it is lost. */
	static final int CHECK_INTERVAL = 20;
	static final int ENTITY_GRACE_TICKS = 60;
	private boolean held;
	@Nullable private BlockPos block;
	@Nullable private ResourceLocation blockId;
	@Nullable private UUID entity;
	@Nullable private Vec3 lastPos;
	private boolean wasInvisible;
	private boolean wasNoGravity;
	private boolean wasSilent;
	private int missingTicks;

	@Nullable
	public static CreatureHiding existing(Mob mob) {
		return mob.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_HIDING);
	}

	public static boolean isHeld(Mob mob) {
		return !mob.level().isClientSide() && isHeldForPicking(mob);
	}

	/** Whether the server or a tracking client holds this creature out of crosshair picks. */
	public static boolean isHeldForPicking(Mob mob) {
		CreatureHiding hiding = existing(mob);
		return hiding != null && hiding.held;
	}

	@Nullable
	public CreatureDisguise.HidingPlace place(Mob mob) {
		if (!held || mob.level().isClientSide()) {
			return null;
		}
		if (entity != null) {
			Entity found = mob.level() instanceof ServerLevel level ? level.getEntity(entity) : null;
			return new CreatureDisguise.HidingPlace(null, entity, found != null ? found.getId() : -1);
		}
		return new CreatureDisguise.HidingPlace(block, null, -1);
	}

	/** Hides the creature in the block or entity; true when it holds it now. */
	public static boolean hold(Mob mob, @Nullable BlockPos block, @Nullable Entity entity) {
		if (mob.level().isClientSide() || block == null && entity == null) {
			return false;
		}
		CreatureHiding hiding = existing(mob);
		if (hiding == null) {
			hiding = new CreatureHiding();
		}
		boolean startingHold = !hiding.held;
		if (startingHold) {
			hiding.wasInvisible = mob.isInvisible() && !mob.hasEffect(MobEffects.INVISIBILITY);
			hiding.wasNoGravity = mob.isNoGravity();
			hiding.wasSilent = mob.isSilent();
		}
		hiding.held = true;
		hiding.entity = entity != null ? entity.getUUID() : null;
		hiding.block = entity == null ? block.immutable() : null;
		hiding.blockId = entity == null ? BuiltInRegistries.BLOCK.getKey(mob.level().getBlockState(block).getBlock()) : null;
		hiding.missingTicks = 0;
		if (startingHold) {
			mob.setData(ModDataAttachmentTypes.CREATURE_HIDING, hiding);
		}
		mob.getNavigation().stop();
		mob.setTarget(null);
		mob.setAggressive(false);
		hiding.apply(mob, entity);
		CreatureMarks.requestRefresh(mob);
		return true;
	}

	/** Lets the creature out beside its place, as it was; false when it was not held. */
	public static boolean release(Mob mob, CreatureHideEvent.Reason reason) {
		CreatureHiding hiding = existing(mob);
		if (mob.level().isClientSide() || hiding == null || !hiding.held) {
			return false;
		}
		Entity entity = hiding.entity != null && mob.level() instanceof ServerLevel level ? level.getEntity(hiding.entity) : null;
		BlockPos base = entity != null ? entity.blockPosition() : hiding.block != null ? hiding.block : mob.blockPosition();
		hiding.held = false;
		mob.noPhysics = false;
		mob.setInvisible(hiding.wasInvisible || mob.hasEffect(MobEffects.INVISIBILITY));
		mob.setNoGravity(hiding.wasNoGravity);
		mob.setSilent(hiding.wasSilent);
		Vec3 out = freeSpot(mob, base, entity != null);
		if (out != null) {
			mob.setPos(out.x, out.y, out.z);
		}
		if (MobAiPause.remainingTicks(mob) <= 2) {
			MobAiPause.end(mob);
		}
		mob.removeData(ModDataAttachmentTypes.CREATURE_HIDING);
		CreatureMarks.requestRefresh(mob);
		NeoForge.EVENT_BUS.post(new CreatureHideEvent.Released(mob, reason));
		return true;
	}

	/** The held creature's tick: kept in its place; let out when the place is gone. */
	static void tick(Mob mob) {
		CreatureHiding hiding = existing(mob);
		if (hiding == null || !hiding.held || !(mob.level() instanceof ServerLevel level)) {
			return;
		}
		Entity entity = hiding.entity != null ? level.getEntity(hiding.entity) : null;
		if ((mob.tickCount + mob.getId()) % CHECK_INTERVAL == 0 && hiding.placeLost(level, entity)) {
			release(mob, CreatureHideEvent.Reason.PLACE_LOST);
			return;
		}
		hiding.apply(mob, entity);
	}

	private boolean placeLost(ServerLevel level, @Nullable Entity found) {
		if (entity != null) {
			if (found != null && found.isAlive()) {
				missingTicks = 0;
				return false;
			}
			missingTicks += CHECK_INTERVAL;
			return found != null || missingTicks >= ENTITY_GRACE_TICKS;
		}
		if (block == null) {
			return true;
		}
		if (!FinishedChunks.isReady(level, block)) {
			return false;
		}
		BlockState state = level.getBlockState(block);
		return state.isAir() || blockId != null && !blockId.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
	}

	private void apply(Mob mob, @Nullable Entity in) {
		Vec3 place = in != null ? in.position() : block != null ? Vec3.atBottomCenterOf(block) : lastPos;
		if (place != null) {
			mob.setPos(place.x, place.y, place.z);
			lastPos = place;
		}
		mob.setDeltaMovement(Vec3.ZERO);
		mob.fallDistance = 0.0F;
		mob.setInvisible(true);
		mob.setNoGravity(true);
		mob.setSilent(true);
		mob.noPhysics = true;
		MobAiPause.pause(mob, 2);
	}

	// out on top of the block or beside it, or beside the entity, wherever the creature fits
	@Nullable
	private static Vec3 freeSpot(Mob mob, BlockPos base, boolean inEntity) {
		BlockPos[] candidates = inEntity
				? new BlockPos[] { base.north(), base.south(), base.east(), base.west(), base.above(), base }
				: new BlockPos[] { base.above(), base.north(), base.south(), base.east(), base.west(),
						base.north().east(), base.north().west(), base.south().east(), base.south().west() };
		for (BlockPos candidate : candidates) {
			Vec3 spot = Vec3.atBottomCenterOf(candidate);
			AABB box = mob.getDimensions(mob.getPose()).makeBoundingBox(spot);
			if (mob.level().noCollision(mob, box)) {
				return spot;
			}
		}
		return null;
	}

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag tag = new CompoundTag();
		tag.putBoolean("Held", held);
		if (block != null) {
			tag.put("Block", NbtUtils.writeBlockPos(block));
		}
		if (blockId != null) {
			tag.putString("BlockId", blockId.toString());
		}
		if (entity != null) {
			tag.putUUID("Entity", entity);
		}
		tag.putBoolean("WasInvisible", wasInvisible);
		tag.putBoolean("WasNoGravity", wasNoGravity);
		tag.putBoolean("WasSilent", wasSilent);
		return tag;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
		held = tag.getBoolean("Held");
		block = NbtUtils.readBlockPos(tag, "Block").orElse(null);
		blockId = tag.contains("BlockId") ? ResourceLocation.tryParse(tag.getString("BlockId")) : null;
		entity = tag.hasUUID("Entity") ? tag.getUUID("Entity") : null;
		wasInvisible = tag.getBoolean("WasInvisible");
		wasNoGravity = tag.getBoolean("WasNoGravity");
		wasSilent = tag.getBoolean("WasSilent");
		missingTicks = 0;
	}
}
