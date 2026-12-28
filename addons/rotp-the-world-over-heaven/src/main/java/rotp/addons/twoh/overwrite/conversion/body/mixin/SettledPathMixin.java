package rotp.addons.twoh.overwrite.conversion.body.mixin;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.overwrite.conversion.ConversionSettling;

/** A creature that sets out would first jump, to get out of the block it stands in. */
@Mixin(PathNavigation.class)
abstract class SettledPathMixin {
    @Shadow @Final protected Mob mob;

    @Inject(method = "moveTo(Lnet/minecraft/world/level/pathfinder/Path;D)Z", at = @At("HEAD"))
    private void twoh$liftsOff(@Nullable Path path, double speed, CallbackInfoReturnable<Boolean> result) {
        if (path != null) ConversionSettling.liftOff(mob);
    }
}
