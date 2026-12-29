package rotp.addons.d4c.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.d4c.D4CNpcCustody;
import rotp.addons.d4c.D4CSaintCorpse;

@Mixin(ItemFrame.class)
abstract class CorpseItemFrameMixin {
    // The blow of a creative player empties the frame and drops nothing, and the frame itself stays. Any other blow lets a
    // shulker box fall whole, with the part in it.
    @ModifyExpressionValue(method = "dropItem(Lnet/minecraft/world/entity/Entity;Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/decoration/ItemFrame;getItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack d4c$layPartDown(ItemStack shown, @Local(argsOnly = true) @Nullable Entity breaker) {
        ItemFrame frame = (ItemFrame) (Object) this;
        boolean dropsNothing = breaker instanceof Player player && player.hasInfiniteMaterials()
                || !frame.level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS);
        return (dropsNothing || D4CSaintCorpse.isCorpse(shown)) && D4CNpcCustody.layShown(frame) ? ItemStack.EMPTY : shown;
    }
}
