package rotp.addons.twoh.mixin;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rotp.addons.twoh.NeverConsumedUse;
import rotp.addons.twoh.overwrite.ArenaHold;

@Mixin(AbstractFurnaceBlockEntity.class)
abstract class NeverConsumedFuelMixin {
    @Unique private boolean rotpTwoh$keepIgnitionFuel;

    @Redirect(method = "serverTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;hasCraftingRemainingItem()Z"))
    private static boolean rotpTwoh$chooseIgnitionFuel(ItemStack fuel, Level level, BlockPos pos, BlockState state,
            AbstractFurnaceBlockEntity furnace) {
        var self = (NeverConsumedFuelMixin) (Object) furnace;
        // Both successful preservation and a native remainder go through the next getCraftingRemainingItem call.
        self.rotpTwoh$keepIgnitionFuel = NeverConsumedUse.preservesFuel(level, fuel);
        return self.rotpTwoh$keepIgnitionFuel || fuel.hasCraftingRemainingItem();
    }

    @Redirect(method = "serverTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;getCraftingRemainingItem()Lnet/minecraft/world/item/ItemStack;",
            ordinal = 0))
    private static ItemStack rotpTwoh$returnKeptFuel(ItemStack fuel, Level level, BlockPos pos, BlockState state,
            AbstractFurnaceBlockEntity furnace) {
        var self = (NeverConsumedFuelMixin) (Object) furnace;
        boolean keep = self.rotpTwoh$keepIgnitionFuel;
        self.rotpTwoh$keepIgnitionFuel = false;
        if (keep) return fuel;
        var left = fuel.getCraftingRemainingItem();
        ArenaHold.madeOf(left, List.of(fuel));
        return left;
    }
}
