package rotp.core.mixin.container.open_as_non_player;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.subsystems.entity_opencontainer.ContainerUtil;
import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;

/** What a player keeps in ender chests, opened for them by their Stand: the Stand has to be there, not the player. */
@Mixin(PlayerEnderChestContainer.class)
public abstract class ValidCheckEnderChest {
	/** Null too when the same chest was opened twice at once: closing the first menu forgets it. */
	@Shadow @Nullable private EnderChestBlockEntity activeChest;

	@Inject(method = "stillValid", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$askTheOpener(Player player, CallbackInfoReturnable<Boolean> ci) {
		Entity opener = OpenContainerAsNonPlayer.openerOf(player.containerMenu);
		if (opener != null && ContainerUtil.possiblyGetContainerInventory(player.containerMenu) == (Object) this) {
			ci.setReturnValue(activeChest != null
					? OpenContainerAsNonPlayer.stillReaches(opener, activeChest) : !opener.isRemoved());
		}
	}
}
