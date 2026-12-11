package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.EnderMan;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;

@Mixin(targets = "net.minecraft.world.entity.monster.EnderMan$EndermanTakeBlockGoal")
public abstract class TwohEndermanTakeBlockMixin {
    @Shadow @Final private EnderMan enderman;

    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"),
            cancellable = true)
    private void twoh$denyTakingProtectedBlock(CallbackInfo ci, @Local(ordinal = 0) BlockPos pos) {
        if (TwohWorldRuleHooks.deniesMobBlockChange(enderman, pos, Denial.BLOCK_BREAK)) {
            ci.cancel();
        }
    }
}
