package rotp.core.mixin.container.open_as_non_player;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.LecternMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;

/** Where a menu by itself puts something into the player's bag: the book a lectern gives back, and what a recipe leaves over. */
@Mixin({ LecternMenu.class, ResultSlot.class })
public abstract class MenuGivesToPlayerMixin {

	@WrapOperation(method = { "clickMenuButton", "onTake" }, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Inventory;add(Lnet/minecraft/world/item/ItemStack;)Z"), require = 1)
	private boolean jojo_ripples$leaveAtOpener(Inventory bag, ItemStack stack, Operation<Boolean> original) {
		Entity opener = OpenContainerAsNonPlayer.openerOf(bag.player.containerMenu);
		if (opener == null) {
			return original.call(bag, stack);
		}
		OpenContainerAsNonPlayer.dropAt(opener, stack);
		return true;
	}
}
