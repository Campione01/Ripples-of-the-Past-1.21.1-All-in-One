package rotp.core.subsystems.entity_playerwrapper;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerOperation;
import rotp.core.api.control.PlayerOperationPolicies;
import rotp.core.core.JojoMod;
import rotp.core.mixin.entity_like_player.npc.LivingEntityAccessor;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;
import rotp.core.util.functions.AttributeUtil;
import rotp.core.util.functions.JojoModUtil;
import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Either;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * A fake player class that poses a LivingEntity and all its data as a Player, for item methods.
 * This is not meant to be added to the world, but to be used as a parameter for Item methods like Item#use(Level, Player, InteractionHand).
 * Friendship ended with object-oriented programming.
 */
public class ServerPlayerLivingWrapper extends FakePlayer implements EntityAsPlayerWrapper {
	/**
	 * For hands with no player behind them, one for all: the server keeps statistics and advancements of every profile it
	 * ever saw until it stops.
	 */
	private static final UUID PROFILE_ID = UUID.nameUUIDFromBytes((JojoMod.MOD_ID + ":living_wrapper").getBytes(StandardCharsets.UTF_8));

	public static ServerPlayerLivingWrapper create(LivingEntity actualEntity, @Nullable ServerPlayer playerStandUser) {
		ServerLevel level = (ServerLevel) (actualEntity.level());
		// what another mod keeps by profile is then that player's own, not one store for the hands of everybody
		UUID profileId = playerStandUser != null ? playerStandUser.getUUID() : PROFILE_ID;
		GameProfile gameProfile = new GameProfile(profileId, actualEntity.getName().getString());
		ServerPlayerLivingWrapper fakePl = new ServerPlayerLivingWrapper(actualEntity, playerStandUser, 
				level, gameProfile);

		fakePl.setUUID(actualEntity.getUUID());
		fakePl.setId(actualEntity.getId());

		copyData(actualEntity, fakePl);
		linkMutableData(actualEntity, fakePl);
		if (fakePl.isMob()) {
			fakePl.refreshDimensions();
		}
		if (playerStandUser != null) {
			fakePl.getAbilities().mayBuild = JojoModUtil.mayBuildConsiderPossessing(playerStandUser);
		}
		fakePl.lendItems();
		
		fakePl.updateUseItem();

		return fakePl;
	}


	protected LivingEntity actualEntity;
	protected @Nullable ServerPlayer playerStandUser;

	protected ServerPlayerLivingWrapper(LivingEntity actualEntity, @Nullable ServerPlayer playerStandUser, 
			ServerLevel level, GameProfile gameProfile) {
		super(level, gameProfile);
		this.connection = new NoChannelPacketListener(level.getServer(), this);
		this.actualEntity = actualEntity;
		this.playerStandUser = playerStandUser;
	}

	@Override
	public Entity getEntity() {
		return actualEntity;
	}

	/**
	 * Whose eyes, view and reach a click of these hands is aimed with: a Stand at its user's side goes by its user's crosshair,
	 * any other body, also a Stand steered by hand, by its own, which this wrapper has. Server side.
	 */
	public ServerPlayer whoAims() {
		return playerStandUser != null && actualEntity instanceof StandEntity stand && !stand.isManuallyControlled()
				? playerStandUser : this;
	}

	/**
	 * Does what others remember for good by the id of whoever touched them: a wolf its owner, a vault whom it rewarded. That
	 * is the player behind the hands, if there is one; the body may be a Stand, which is somebody new at every summon.
	 */
	public <T> T inThePlayersName(Supplier<T> touch) {
		if (playerStandUser == null) {
			return touch.get();
		}
		setUUID(playerStandUser.getUUID());
		try {
			return touch.get();
		}
		finally {
			setUUID(actualEntity.getUUID());
		}
	}

	public static void copyData(LivingEntity from, LivingEntity to) {
//		to.dimensions = from.dimensions;
//		to.eyeHeight = from.eyeHeight;
		to.setPos(from.position());
//		to.bb = from.bb;
//		to.onGround = from.onGround;
		to.setDeltaMovement(from.getDeltaMovement());
		to.setYRot(from.getYRot());
		to.setXRot(from.getXRot());
		to.yRotO = from.yRotO;
		to.xRotO = from.xRotO;
		to.yBodyRot = from.yBodyRot;
		to.yBodyRotO = from.yBodyRotO;
		to.yHeadRot = from.yHeadRot;
		to.yHeadRotO = from.yHeadRotO;
		to.horizontalCollision = from.horizontalCollision;
		to.verticalCollision = from.verticalCollision;
		to.verticalCollisionBelow = from.verticalCollisionBelow;
		to.minorHorizontalCollision = from.minorHorizontalCollision;
		to.hurtMarked = from.hurtMarked;
		to.moveDist = from.moveDist;
		to.flyDist = from.flyDist;
		to.fallDistance = from.fallDistance;
		
		to.tickCount = from.tickCount;

		// synched entity data:
//		DATA_LIVING_ENTITY_FLAGS
//		DATA_EFFECT_PARTICLES
//		DATA_EFFECT_AMBIENCE_ID
//		DATA_ARROW_COUNT_ID
//		DATA_STINGER_COUNT_ID
		to.setHealth(from.getHealth());
//		SLEEPING_POS_ID
	}

	public static void linkMutableData(LivingEntity from, LivingEntity to) {
		LivingEntityAccessor _from = (LivingEntityAccessor) from;
		LivingEntityAccessor _to = (LivingEntityAccessor) to;
		_to.setAttributes(new WrapperAttributeMap(_from.getAttributes()));
		_to.setCombatTracker(_from.getCombatTracker());
		// FIXME !!!!!!!!!!!!!!!!!!!!!!!! THEY WILL TICK TWICE YOU DUMBASS
		_to.setActiveEffects(_from.getActiveEffects());
	}
	
	protected void updateUseItem() {
		this.useItem = actualEntity.getUseItem();
		this.useItemRemaining = actualEntity.getUseItemRemainingTicks();
	}

	@Override
	public ItemStack getItemBySlot(EquipmentSlot slot) {
		if (actualEntity instanceof StandEntity stand && slot.getType() == EquipmentSlot.Type.HAND) {
			return stand.handItemForUse(slot == EquipmentSlot.MAINHAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
		}
		return actualEntity != null ? actualEntity.getItemBySlot(slot) : ItemStack.EMPTY;
	}

	/** What the body does not take falls at its feet. */
	@Override
	public void setItemSlot(EquipmentSlot slot, ItemStack item) {
		actualEntity.setItemSlot(slot, item);
		if (getItemBySlot(slot) != item) {
			leaveBehind(item);
		}
	}

	/** A Stand wears nothing: a helmet it uses stays in its hand. */
	@Override
	public boolean canUseSlot(EquipmentSlot slot) {
		return actualEntity.canUseSlot(slot);
	}
	
	/** The stacks the inventory was given, by the slot of the entity they came from. */
	private final Map<EquipmentSlot, ItemStack> lentItems = new EnumMap<>(EquipmentSlot.class);

	private void lendItems() {
		getInventory().selected = 0;
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			int index = inventoryIndex(slot);
			if (index >= 0) {
				ItemStack item = getItemBySlot(slot);
				getInventory().setItem(index, item);
				lentItems.put(slot, item);
			}
		}
	}

	private static int inventoryIndex(EquipmentSlot slot) {
		return switch (slot.getType()) {
			case HAND -> slot == EquipmentSlot.MAINHAND ? 0 : Inventory.SLOT_OFFHAND;
			case HUMANOID_ARMOR -> Inventory.INVENTORY_SIZE + slot.getIndex();
			case ANIMAL_ARMOR -> -1;
		};
	}

	/**
	 * After an item or a block was used: what the use did to the inventory reaches the entity. What it put straight into a
	 * slot of the entity stays there, and what finds no place on the entity falls before its feet.
	 */
	public void checkInventoryChanges() {
		Inventory inventory = getInventory();
		lentItems.forEach((slot, lent) -> {
			ItemStack now = inventory.removeItemNoUpdate(inventoryIndex(slot));
			if (now != lent) {
				handOver(slot, lent, now);
			}
		});
		for (int index = 0; index < inventory.getContainerSize(); index++) {
			leaveBehind(inventory.removeItemNoUpdate(index));
		}
		lendItems();
	}

	private void handOver(EquipmentSlot slot, ItemStack lent, ItemStack now) {
		ItemStack onEntity = getItemBySlot(slot);
		if (onEntity.isEmpty() || onEntity == lent) {
			actualEntity.setItemSlot(slot, now);
		}
		if (getItemBySlot(slot) != now) {
			leaveBehind(now);
		}
	}

	private void leaveBehind(ItemStack item) {
		if (!item.isEmpty()) {
			actualEntity.spawnAtLocation(item);
		}
	}

	private boolean isMob() {
		return actualEntity instanceof Mob;
	}

	/** In blocks. The attributes are the body's, and a mob has none for the reach of a hand: a player's is its reach then. */
	@Override
	public double blockInteractionRange() {
		return AttributeUtil.getValueOrDefault(this, Attributes.BLOCK_INTERACTION_RANGE);
	}

	/** In blocks, as {@link #blockInteractionRange()}. */
	@Override
	public double entityInteractionRange() {
		return AttributeUtil.getValueOrDefault(this, Attributes.ENTITY_INTERACTION_RANGE);
	}

	@Override
	public EntityDimensions getDefaultDimensions(Pose pose) {
		return isMob() ? actualEntity.getDimensions(pose).scale(1.0F / getScale()) : super.getDefaultDimensions(pose);
	}

	/**
	 * A mob gets on by itself; the wrapper is in no world and nobody would ever see it get off. A horse still to be tamed
	 * throws only players off, so it takes nobody else.
	 */
	@Override
	public boolean startRiding(Entity vehicle, boolean force) {
		if (isMob()) {
			return !(vehicle instanceof AbstractHorse horse && !horse.isTamed()) && actualEntity.startRiding(vehicle, force);
		}
		return super.startRiding(vehicle, force);
	}

	/** Whoever sat down on the wrapper would be gone from the world with it. */
	@Override
	protected boolean couldAcceptPassenger() {
		return false;
	}

	/** A bed stays taken until the same being gets up from it, which the wrapper never does. */
	@Override
	public Either<BedSleepingProblem, Unit> startSleepInBed(BlockPos bedPos) {
		return Either.left(BedSleepingProblem.OTHER_PROBLEM);
	}


    protected int containerCounter;
    protected int nextContainerCounter() { this.containerCounter = this.containerCounter % 100 + 1; return this.containerCounter; }
	@Override
	public OptionalInt openMenu(@Nullable MenuProvider menuProvider, @Nullable Consumer<RegistryFriendlyByteBuf> extraDataWriter) {
		// whoever steers a creature would have what it opens before them from afar, and also after they let it go
		if (SteeredMob.of(actualEntity) != null) {
			return OptionalInt.empty();
		}
		if (menuProvider != null
				&& playerStandUser != null
				&& PlayerOperationPolicies.intercept(
						playerStandUser,
						PlayerOperation.MENU_OPEN_AS_NON_PLAYER)) {
			return OptionalInt.empty();
		}
		OptionalInt containerId = OpenContainerAsNonPlayer.openMenu(this, actualEntity, playerStandUser, menuProvider, extraDataWriter, nextContainerCounter());
		if (containerId.isPresent()) return containerId;
		
		return super.openMenu(menuProvider, extraDataWriter);
	}
	
	
	@Override
    public void startUsingItem(InteractionHand hand) {
		actualEntity.startUsingItem(hand);
		updateUseItem();
	}
	
	@Override
    public void stopUsingItem() {
		actualEntity.stopUsingItem();
		updateUseItem();
	}
	
	@Override
    public ItemStack getUseItem() {
		return actualEntity.getUseItem();
	}
	
	@Override
    public int getUseItemRemainingTicks() {
		return actualEntity.getUseItemRemainingTicks();
	}

	
	@Override
	public ItemStack getProjectile(ItemStack shootable) {
		ItemStack projectile = actualEntity.getProjectile(shootable);
		boolean outOfNothing = isMob() && !projectile.isEmpty()
				&& projectile != actualEntity.getMainHandItem() && projectile != actualEntity.getOffhandItem();
		if (outOfNothing) {
			// a monster never runs out of arrows: nobody may gather them
			projectile = projectile.copy();
			projectile.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
		}
		return projectile;
	}

	@Override
	public void teleportTo(double x, double y, double z) {
		actualEntity.teleportTo(x, y, z);
	}
	
//	@Override
//	public ServerPlayer teleport(TeleportTransition transition) {
//		actualEntity.teleport(transition);
//		return this;
//	}

	@Override
	public ItemCooldowns getCooldowns() {
		return playerStandUser != null ? playerStandUser.getCooldowns() : super.getCooldowns();
	}

	/** Its player's own: what is put into the one the wrapper brings along would be gone with the wrapper. */
	@Override
	public PlayerEnderChestContainer getEnderChestInventory() {
		return playerStandUser != null ? playerStandUser.getEnderChestInventory() : super.getEnderChestInventory();
	}


	@Override
	public void displayClientMessage(Component message, boolean actionBar) {
		if (playerStandUser != null) {
			playerStandUser.displayClientMessage(message, actionBar);
		}
	}

	@Override
	public void awardStat(Stat<?> stat, int amount) {
		if (playerStandUser != null) {
			playerStandUser.awardStat(stat, amount);
		}
	}

	@Override
	public PlayerAdvancements getAdvancements() {
		return playerStandUser != null ? playerStandUser.getAdvancements() : super.getAdvancements();
	}

}
