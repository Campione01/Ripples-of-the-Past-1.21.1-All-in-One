package rotp.core.mixin.container.open_as_non_player;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.subsystems.entity_opencontainer.ContainerUtil;
import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer;
import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer.ContainerOpenedAsNonPlayer;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

// this shit so ass
@Mixin(BaseContainerBlockEntity.class)
public abstract class ValidCheckChestInventory extends BlockEntity implements Container {

	public ValidCheckChestInventory(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
		super(type, pos, blockState);
	}

	@Inject(method = "stillValid", at = @At("HEAD"), cancellable = true)
	private void checkActualEntityRangeInstead(Player player, CallbackInfoReturnable<Boolean> ci) {
		if (player.containerMenu != null) {
			boolean thisIsTheOpenedContainer = ContainerUtil.isSameContainer(this, ContainerUtil.possiblyGetContainerInventory(player.containerMenu));
			if (thisIsTheOpenedContainer) {
				Entity actualEntity = ((ContainerOpenedAsNonPlayer) player.containerMenu).jojo_ripples$getActualEntity();
				if (actualEntity != null) {
					ci.setReturnValue(OpenContainerAsNonPlayer.stillReaches(actualEntity, this));
				}
			}
		}
	}
	
}
