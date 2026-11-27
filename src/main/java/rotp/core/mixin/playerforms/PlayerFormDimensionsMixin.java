package rotp.core.mixin.playerforms;

import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.api.entity.PlayerForms;

@Mixin(Player.class)
abstract class PlayerFormDimensionsMixin {
    @Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
    private void jojo_ripples$formDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> callback) {
        EntityDimensions dimensions = PlayerForms.dimensions((Player) (Object) this, pose);
        if (dimensions != null) callback.setReturnValue(dimensions);
    }
}
