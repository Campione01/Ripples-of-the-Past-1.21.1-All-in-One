package rotp.core.mixin.history;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import rotp.core.subsystems.history.items.LithiumHopperMove;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.lithium.common.hopper.HopperHelper", remap = false)
abstract class LithiumHopperHelperMixin {
	@ModifyReturnValue(method = "tryMoveSingleItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/WorldlyContainer;"
			+ "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;ILnet/minecraft/core/Direction;)Z",
			at = @At("RETURN"))
	private static boolean jojo_ripples$accepted(boolean moved, Container to, WorldlyContainer sided, ItemStack offered,
			ItemStack checked, int slot, Direction face) {
		if (moved) LithiumHopperMove.accepted(to, offered, slot);
		return moved;
	}
}
