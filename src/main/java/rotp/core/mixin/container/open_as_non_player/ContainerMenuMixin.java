package rotp.core.mixin.container.open_as_non_player;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer;
import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer.ContainerOpenedAsNonPlayer;
import rotp.core.subsystems.fate.FateRecorder;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;

@Mixin(AbstractContainerMenu.class)
public class ContainerMenuMixin implements ContainerOpenedAsNonPlayer {
	@Unique private Entity actualEntity;

	@WrapOperation(method = "clicked", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;doClick(IILnet/minecraft/world/inventory/ClickType;Lnet/minecraft/world/entity/player/Player;)V"))
	private void jojo_ripples$recordFateTransfer(AbstractContainerMenu menu, int slot, int button, ClickType click, Player player,
			Operation<Void> original) {
		Runnable record = player instanceof ServerPlayer serverPlayer ? FateRecorder.beforeContainerClick(menu, serverPlayer) : null;
		original.call(menu, slot, button, click, player);
		if (record != null) {
			record.run();
		}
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
	
}
