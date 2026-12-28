package rotp.addons.twoh.overwrite.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SolidBucketItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.ArenaHold;

@Mixin(SolidBucketItem.class)
abstract class ArenaSnowBucketMixin {
    /** The full bucket is used up before the empty one is made. */
    @WrapMethod(method = "useOn")
    private InteractionResult rotpTwoh$empty(UseOnContext context, Operation<InteractionResult> original) {
        var full = context.getItemInHand().copy();
        var result = original.call(context);
        var player = context.getPlayer();
        var left = player == null ? ItemStack.EMPTY : player.getItemInHand(context.getHand());
        if (left.is(Items.BUCKET)) ArenaHold.madeOf(left, List.of(full));
        return result;
    }
}
