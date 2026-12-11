package rotp.addons.scarymonsters.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.tool.DinosaurizedNames;

@Mixin(AnvilMenu.class)
abstract class DinosaurizedAnvilNameMixin {
    // The client sends the name it shows without the prefix; comparing it with the prefixed name would rename (and
    // charge) an unchanged custom name, and on a server the prefix is in the server's language.
    @WrapOperation(method = "createResult()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getHoverName()Lnet/minecraft/network/chat/Component;"))
    private Component scaryMonsters$plainName(ItemStack stack, Operation<Component> original) {
        return DinosaurizedNames.plain(original.call(stack));
    }
}
