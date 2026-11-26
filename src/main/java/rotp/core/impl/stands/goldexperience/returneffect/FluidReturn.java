package rotp.core.impl.stands.goldexperience.returneffect;

import javax.annotation.Nullable;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DispensibleContainerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidUtil;

final class FluidReturn {
    private FluidReturn() {}

    @Nullable
    static ItemStack pour(ReturnContext context, ItemStack stack) {
        var pos = context.pos();
        if (stack.getItem() instanceof DispensibleContainerItem container) {
            if (!context.place(pos, stack, () -> container.emptyContents(context.creator(), context.level(), pos, null, stack))) {
                return null;
            }
            container.checkExtraContent(context.creator(), context.level(), stack, pos);
            return stack.hasCraftingRemainingItem() ? stack.getCraftingRemainingItem() : new ItemStack(Items.BUCKET);
        }
        var handler = FluidUtil.getFluidHandler(stack).orElse(null);
        var fluid = FluidUtil.getFluidContained(stack).orElse(null);
        if (handler == null || fluid == null) {
            return null;
        }
        if (!context.place(pos, stack,
                () -> FluidUtil.tryPlaceFluid(context.creator(), context.level(), InteractionHand.MAIN_HAND, pos, handler, fluid))) {
            return null;
        }
        return handler.getContainer();
    }
}
