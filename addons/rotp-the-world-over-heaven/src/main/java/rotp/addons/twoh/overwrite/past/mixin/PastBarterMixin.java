package rotp.addons.twoh.overwrite.past.mixin;

import java.util.List;

import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.past.PastThings;

/** A barter has no event. */
@Mixin(PiglinAi.class)
abstract class PastBarterMixin {
    @Inject(method = "stopHoldingOffHandItem", at = @At("HEAD"))
    private static void twoh$noteTheGold(Piglin piglin, boolean barters, CallbackInfo ci) {
        PastThings.letsGo(piglin, barters);
    }

    @Inject(method = "throwItems", at = @At("HEAD"))
    private static void twoh$noteWhatIsGiven(Piglin piglin, List<ItemStack> things, CallbackInfo ci) {
        PastThings.throwsThings(piglin, things);
    }
}
