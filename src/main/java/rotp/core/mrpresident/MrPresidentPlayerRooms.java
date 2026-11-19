package rotp.core.mrpresident;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.world.dimension.ModDimensions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

/**
 * Mr. President for a player who holds it, as the rotp_mrpresident add-on's RoomService ran it: his room is the core's
 * room of a turtle, kept under his UUID in the turtle's place (MrPresidentRoomStateOwner), and the core's room dimension.
 */
public final class MrPresidentPlayerRooms {
	public static final int KIDNAP_TICKS = 400;
	public static final double KIDNAP_RANGE = 4.0;
	private static final String PLAYER_KEY_TAG = "MrPresidentAddonKey";

	private MrPresidentPlayerRooms() {}

	public static boolean hasMrPresident(@Nullable StandPower power) {
		return power != null && power.hasPower() && power.getPowerType() == ModStands.MR_PRESIDENT.get();
	}

	public static boolean hasMrPresident(LivingEntity entity) {
		return hasMrPresident(StandPower.get(entity));
	}

	public static boolean isRoomDimension(Entity entity) {
		return entity.level().dimension() == ModDimensions.MR_PRESIDENT;
	}

	/** The key is out of the shell: the room is locked. */
	public static boolean isLocked(LivingEntity owner) {
		return owner.hasEffect(ModStatusEffects.MR_PRESIDENT_KEY_REMOVED);
	}

	public static MrPresidentRoomStateOwner rooms(MinecraftServer server) {
		return MrPresidentRoomStateOwner.get(server);
	}

	/** The owner into his own room; the key marker stays where he went in. */
	public static boolean enterOwnRoom(ServerPlayer owner) {
		MrPresidentRoomStateOwner rooms = rooms(owner.server);
		rooms.rememberOwnerPosition(owner);
		ServerLevel from = owner.serverLevel();
		Vec3 at = owner.position();
		entityFx(owner);
		if (!rooms.enterRoom(owner, owner.getUUID())) {
			return false;
		}
		placeMarker(rooms, owner.getUUID(), from, at);
		return true;
	}

	/** Out of the room he is in, back where its owner went in or stands. */
	public static boolean leaveRoom(ServerPlayer player) {
		entityFx(player);
		boolean left = rooms(player.server).returnFromRoom(player);
		if (!left) {
			// a room nobody records: the world's spawn, as the add-on fell back to
			ServerLevel overworld = player.server.overworld();
			BlockPos spawn = overworld.getSharedSpawnPos();
			left = player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, java.util.Set.of(),
					player.getYRot(), player.getXRot());
		}
		return left;
	}

	/** The victim into the owner's room for {@link #KIDNAP_TICKS}, after which it goes back if it is still there. */
	public static boolean kidnap(ServerPlayer owner, LivingEntity victim) {
		MrPresidentRoomStateOwner rooms = rooms(owner.server);
		rooms.getOrCreateForTurtle(owner.getUUID());
		if (!isRoomDimension(owner)) {
			rooms.rememberOwnerPosition(owner);
		}
		pullTrail(owner.serverLevel(), owner, victim);
		owner.serverLevel().playSound(null, victim.getX(), victim.getY(), victim.getZ(), ModSoundEvents.MR_PRESIDENT_KIDNAP,
				SoundSource.PLAYERS, 0.6F, 1.6F);
		entityFx(victim);
		UUID victimId = victim.getUUID();
		if (!rooms.enterTargets(owner.serverLevel(), owner.getUUID(), List.of(victim))) {
			return false;
		}
		rooms.addKidnapped(owner.getUUID(), victimId, KIDNAP_TICKS);
		return true;
	}

	/** Everyone out of the owner's room, him too if he is inside. */
	public static void emptyRoom(ServerPlayer owner) {
		expel(owner.server, owner.getUUID(), true);
	}

	public static void expel(MinecraftServer server, UUID ownerUuid, boolean includeOwner) {
		MrPresidentRoomStateOwner rooms = rooms(server);
		for (LivingEntity occupant : rooms.roomOccupants(server, ownerUuid)) {
			if (includeOwner || !occupant.getUUID().equals(ownerUuid)) {
				entityFx(occupant);
				rooms.returnEntity(server, ownerUuid, occupant);
			}
		}
	}

	public static List<LivingEntity> occupants(MinecraftServer server, UUID ownerUuid) {
		return rooms(server).roomOccupants(server, ownerUuid);
	}

	/** The owner's key out of the shell, bound to him: it opens his room again, and hits as a weapon. */
	public static ItemStack makeKey(LivingEntity owner) {
		ItemStack key = new ItemStack(ModItems.MR_PRESIDENT_KEY.get());
		if (key.getItem() instanceof MrPresidentKeyItem keyItem) {
			keyItem.assignToTurtle(key, owner.getUUID(), owner.getDisplayName());
		}
		CustomData.update(DataComponents.CUSTOM_DATA, key, tag -> tag.putBoolean(PLAYER_KEY_TAG, true));
		return key;
	}

	public static boolean isPlayerKey(ItemStack stack) {
		return stack.getItem() instanceof MrPresidentKeyItem keyItem && !keyItem.isMasterKey()
				&& stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean(PLAYER_KEY_TAG);
	}

	/** A master key, or this owner's own key. */
	public static boolean keyFits(ItemStack stack, UUID ownerUuid) {
		if (!(stack.getItem() instanceof MrPresidentKeyItem keyItem)) {
			return false;
		}
		return keyItem.isMasterKey() || ownerUuid.equals(keyItem.getAssignedTurtleUuid(stack));
	}

	/** The add-on's Turtle Form: whatever falls on the owner's back goes into his room. */
	public static void captureFalling(ServerPlayer turtle) {
		if (isLocked(turtle)) {
			return;
		}
		List<Entity> targets = CocoJumboTurtleEntity.findTargets(turtle, entity -> entity instanceof LivingEntity
				&& entity.isAlive() && !entity.isSpectator()
				&& !entity.onGround() && entity.getDeltaMovement().y < 0.0D
				&& entity.getY() > turtle.getY(1.0D)
				&& !(entity.tickCount < 20 && entity.getType() == EntityType.PLAYER)
				&& !(entity instanceof StandEntity)
				&& !entity.isPassengerOfSameVehicle(turtle) && !turtle.hasPassenger(entity));
		if (!targets.isEmpty()) {
			targets.forEach(MrPresidentPlayerRooms::entityFx);
			rooms(turtle.server).getOrCreateForTurtle(turtle.getUUID());
			rooms(turtle.server).enterTargets(turtle.serverLevel(), turtle.getUUID(), targets);
		}
	}

	private static void placeMarker(MrPresidentRoomStateOwner rooms, UUID ownerUuid, ServerLevel level, Vec3 at) {
		removeMarker(level.getServer(), rooms, ownerUuid);
		MrPresidentKeyMarkerEntity marker = ModEntityTypes.MR_PRESIDENT_KEY_MARKER.get().create(level);
		if (marker != null) {
			marker.setOwner(ownerUuid);
			marker.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
			level.addFreshEntity(marker);
			rooms.setMarker(ownerUuid, marker.getUUID());
		}
	}

	private static void removeMarker(MinecraftServer server, MrPresidentRoomStateOwner rooms, UUID ownerUuid) {
		UUID markerId = rooms.getMarker(ownerUuid);
		if (markerId != null) {
			for (ServerLevel level : server.getAllLevels()) {
				Entity marker = level.getEntity(markerId);
				if (marker != null) {
					marker.discard();
				}
			}
			rooms.setMarker(ownerUuid, null);
		}
	}

	private static void pullTrail(ServerLevel level, LivingEntity user, Entity victim) {
		Vec3 from = victim.position().add(0.0, victim.getBbHeight() / 2.0F, 0.0);
		Vec3 to = user.position().add(0.0, user.getBbHeight() / 2.0F, 0.0);
		Vec3 step = to.subtract(from).scale(1.0 / 12.0);
		for (int i = 0; i <= 12; i++) {
			Vec3 point = from.add(step.scale(i));
			level.sendParticles(ParticleTypes.CLOUD, point.x, point.y, point.z, 3, 0.1, 0.1, 0.1, 0.05);
		}
	}

	public static void entityFx(Entity entity) {
		if (entity.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, entity.getX(), entity.getY(0.5), entity.getZ(), 40, 0.3, 0.6, 0.3, 0.15);
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), ModSoundEvents.MR_PRESIDENT_ROOM_PORTAL,
					SoundSource.PLAYERS, 0.8F, 0.7F);
		}
	}

	static boolean canKidnap(Player owner, Entity target) {
		return target instanceof LivingEntity && target != owner && target.isAlive()
				&& EntitySelector.NO_SPECTATORS.test(target) && !(target instanceof StandEntity)
				&& target.getBbWidth() < 4.0F && target.getBbHeight() < 4.0F;
	}
}
