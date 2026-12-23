package rotp.core.mixin.container.open_as_non_player;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer;
import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer.ContainerOpenedAsNonPlayer;
import rotp.core.subsystems.fate.FateRecorder;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

@Mixin(AbstractContainerMenu.class)
public abstract class ContainerMenuMixin implements ContainerOpenedAsNonPlayer {
	@Unique private Entity actualEntity;

	@WrapOperation(method = "clicked", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;doClick(IILnet/minecraft/world/inventory/ClickType;Lnet/minecraft/world/entity/player/Player;)V"))
	private void jojo_ripples$recordFateTransfer(AbstractContainerMenu menu, int slot, int button, ClickType click, Player player,
			Operation<Void> original) {
		if (OpenContainerAsNonPlayer.reachesIntoTheirBag(menu, click, player)) {
			return;
		}
		Runnable record = player instanceof ServerPlayer serverPlayer ? FateRecorder.beforeContainerClick(menu, serverPlayer) : null;
		original.call(menu, slot, button, click, player);
		if (record != null) {
			record.run();
		}
	}

	@Nullable
	@WrapOperation(method = "doClick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;drop(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;"),
			require = 4)
	private ItemEntity jojo_ripples$throwOutAtOpener(Player player, ItemStack stack, boolean namesThrower, Operation<ItemEntity> original) {
		Entity opener = jojo_ripples$opener();
		return opener != null ? OpenContainerAsNonPlayer.dropAt(opener, stack) : original.call(player, stack, namesThrower);
	}

	@Inject(method = "removed", at = @At("HEAD"), require = 1)
	private void jojo_ripples$leaveCarriedAtOpener(Player player, CallbackInfo ci) {
		Entity opener = jojo_ripples$opener();
		if (opener != null && player instanceof ServerPlayer) {
			ItemStack carried = getCarried();
			setCarried(ItemStack.EMPTY);
			OpenContainerAsNonPlayer.dropAt(opener, carried);
		}
	}

	@Inject(method = "clearContainer", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$leaveRestAtOpener(Player player, Container container, CallbackInfo ci) {
		Entity opener = jojo_ripples$opener();
		if (opener != null && player instanceof ServerPlayer) {
			for (int slot = 0; slot < container.getContainerSize(); slot++) {
				OpenContainerAsNonPlayer.dropAt(opener, container.removeItemNoUpdate(slot));
			}
			ci.cancel();
		}
	}

	@Unique
	@Nullable
	private Entity jojo_ripples$opener() {
		return OpenContainerAsNonPlayer.openerOf((AbstractContainerMenu) (Object) this);
	}

	@Override
	public Entity jojo_ripples$getActualEntity() {
		return actualEntity;
	}

	@Override
	public void jojo_ripples$setActualEntity(Entity entity) {
		this.actualEntity = entity;
		OpenContainerAsNonPlayer.onSetActualEntity((AbstractContainerMenu) (Object) this, entity);
	}

	@Shadow public abstract ItemStack getCarried();

	@Shadow public abstract void setCarried(ItemStack stack);
}
