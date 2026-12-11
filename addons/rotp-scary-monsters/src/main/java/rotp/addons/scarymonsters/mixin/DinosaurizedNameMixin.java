package rotp.addons.scarymonsters.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.tool.DinosaurizedNames;

@Mixin(ItemStack.class)
abstract class DinosaurizedNameMixin {
    // On both sides, so the names the server builds (death messages, chat item links) carry the prefix too; the
    // item's own data (CUSTOM_NAME, ITEM_NAME) is never touched.
    @ModifyReturnValue(method = "getHoverName()Lnet/minecraft/network/chat/Component;", at = @At("RETURN"))
    private Component scaryMonsters$dinosaurizedPrefix(Component original) {
        return DinosaurizedNames.name((ItemStack) (Object) this, original);
    }
}
