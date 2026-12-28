package rotp.core.subsystems.entity_opencontainer;

import java.util.ListIterator;
import java.util.OptionalInt;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.client.ClientProxy;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;

import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.NonInteractiveResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FriendlyByteBufUtil;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;

public class OpenContainerAsNonPlayer {

	// yaaaaaay copypasting
	public static OptionalInt openMenu(ServerPlayer entityWrapperAsPlayer, LivingEntity wrappedEntity, ServerPlayer actualPlayer, 
			@Nullable MenuProvider menu, @Nullable Consumer<RegistryFriendlyByteBuf> extraDataWriter, int containerId) {
		if (menu == null || actualPlayer == null) {
			return OptionalInt.empty();
		}
		else {
			if (actualPlayer.containerMenu != actualPlayer.inventoryMenu) {
				if (menu.shouldTriggerClientSideContainerClosingOnOpen()) {
					actualPlayer.closeContainer();
				}
				else {
					actualPlayer.doCloseContainer();
				}
			}

			AbstractContainerMenu containerMenu = menu.createMenu(containerId, actualPlayer.getInventory(), actualPlayer);
			if (containerMenu == null) {
				if (actualPlayer.isSpectator()) {
					actualPlayer.displayClientMessage(Component.translatable("container.spectatorCantOpen").withStyle(ChatFormatting.RED), true);
				}

				return OptionalInt.empty();
			}
			else {
				ContainerOpenedAsNonPlayer containerMenu_ = (ContainerOpenedAsNonPlayer) containerMenu;
				containerMenu_.jojo_ripples$setActualEntity(wrappedEntity);
				
				// Neo: Support sending additional arbitrary data to menu factories on the client-side
				byte[] extraData = FriendlyByteBufUtil.writeCustomData(
						buffer -> {
							menu.writeClientSideData(containerMenu, buffer);
							if (extraDataWriter != null) {
								extraDataWriter.accept(buffer);
							}
							writeServer(buffer, containerMenu, containerMenu_);
						},
						actualPlayer.registryAccess());
				actualPlayer.connection.send(new AdvancedOpenScreenPayload(containerMenu.containerId,
						containerMenu.getType(), menu.getDisplayName(), extraData));
				actualPlayer.initMenu(containerMenu);
				actualPlayer.containerMenu = containerMenu;
				NeoForge.EVENT_BUS.post(new PlayerContainerEvent.Open(actualPlayer, actualPlayer.containerMenu));
				return OptionalInt.of(containerMenu.containerId);
			}
		}
	}
	
	public static void writeServer(RegistryFriendlyByteBuf buf, AbstractContainerMenu container, ContainerOpenedAsNonPlayer alsoContainer) {
		Entity entity = alsoContainer.jojo_ripples$getActualEntity();
		buf.writeInt(entity != null ? entity.getId() : -1);
	}
	
	public static void readClient(RegistryFriendlyByteBuf buf, AbstractContainerMenu containerMenu) {
		if (buf.readableBytes() > 0) {
			ContainerOpenedAsNonPlayer containerMenu_ = (ContainerOpenedAsNonPlayer) containerMenu;
			Entity actualEntity = ClientProxy.getEntityById(buf.readInt());
			containerMenu_.jojo_ripples$setActualEntity(actualEntity);
		}
	}
	
	/**
	 * Who opened this menu in the place of the player who has it before them: a Stand, or somebody else's hands. That
	 * player only looks on, so nothing gets from it into their bag or out of there. Null for a menu a player opened.
	 * Either side; a client that does not see the opener knows of none.
	 */
	@Nullable
	public static Entity openerOf(AbstractContainerMenu menu) {
		Entity opener = ((ContainerOpenedAsNonPlayer) menu).jojo_ripples$getActualEntity();
		return opener instanceof Player ? null : opener;
	}

	/** Whether this click would carry something between such a menu, or the hands of the Stand beside it, and the player's bag. */
	public static boolean reachesIntoTheirBag(AbstractContainerMenu menu, ClickType click, Player player) {
		return (click == ClickType.SWAP || click == ClickType.QUICK_MOVE) && (openerOf(menu) != null
				|| menu instanceof StandHandsContainerMenu && openerOf(player.containerMenu) != null);
	}

	/**
	 * Whether the one who opened what a block keeps is still there and near enough to it, asked of them as vanilla asks it
	 * of the player who has the menu before them. Server side.
	 */
	public static boolean stillReaches(Entity opener, BlockEntity block) {
		Level level = block.getLevel();
		if (opener.isRemoved() || level == null || level.getBlockEntity(block.getBlockPos()) != block) {
			return false;
		}
		double rangeBlocks = Attributes.BLOCK_INTERACTION_RANGE.value().getDefaultValue() + 4;
		return new AABB(block.getBlockPos()).distanceToSqr(opener.getEyePosition()) < rangeBlocks * rangeBlocks;
	}

	/** Lets a stack fall where the opener is, or was last. Null for an empty stack, and on a client. */
	@Nullable
	public static ItemEntity dropAt(Entity opener, ItemStack stack) {
		if (stack.isEmpty() || opener.level().isClientSide()) {
			return null;
		}
		return opener instanceof StandEntity stand ? stand.drop(stack, null) : opener.spawnAtLocation(stack);
	}

	public static void onSetActualEntity(AbstractContainerMenu container, Entity entity) {
		Container otherPlayerInventory = null;
		boolean makeSlotNonInteractive = false;
		if (entity != null) {
			if (entity instanceof Player actualPlayer) {
				otherPlayerInventory = actualPlayer.getInventory();
			}
			else {
				makeSlotNonInteractive = true;
			}
		}
		
		ListIterator<Slot> iter = container.slots.listIterator();
		while (iter.hasNext()) {
			Slot vanillaSlot = iter.next();
			boolean isPlayerInventorySlot = vanillaSlot.container instanceof Inventory;
			if (isPlayerInventorySlot) {
				Container inventory = otherPlayerInventory != null ? otherPlayerInventory : vanillaSlot.container;
				Slot slotReplacement = makeSlotNonInteractive ? 
						new NonInteractiveResultSlot(inventory, 
								vanillaSlot.getSlotIndex(), vanillaSlot.x, vanillaSlot.y) : 
						new Slot(vanillaSlot.container, 
								vanillaSlot.getSlotIndex(), vanillaSlot.x, vanillaSlot.y);
				slotReplacement.index = vanillaSlot.index;
				iter.set(slotReplacement);
			}
		}
	}
	
	
	public static interface ContainerOpenedAsNonPlayer {
		public Entity jojo_ripples$getActualEntity();
		public void jojo_ripples$setActualEntity(Entity entity);
	}
	
}
