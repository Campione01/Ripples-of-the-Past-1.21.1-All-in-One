package rotp.addons.scarymonsters.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.tool.DinosaurizedNames;

@Mixin(AnvilScreen.class)
abstract class AnvilNameMixin {
    // The rename field and its "unchanged" test see the name without the prefix, so a rename never doubles it.
    @WrapOperation(method = {"onNameChanged(Ljava/lang/String;)V",
            "slotChanged(Lnet/minecraft/world/inventory/AbstractContainerMenu;ILnet/minecraft/world/item/ItemStack;)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getHoverName()Lnet/minecraft/network/chat/Component;"),
            require = 2)
    private Component scaryMonsters$plainName(ItemStack stack, Operation<Component> original) {
        return DinosaurizedNames.plain(original.call(stack));
    }
}
