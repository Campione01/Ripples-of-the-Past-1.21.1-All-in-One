package rotp.addons.kingcrimson.compat.voxy.mixin;

import org.joml.FrustumIntersection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import rotp.addons.kingcrimson.compat.voxy.KcVoxySodium;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.viewport.frustum.SimpleFrustum", remap = false)
public abstract class SodiumFrustumMixin {
    @ModifyVariable(method = "<init>(Lorg/joml/FrustumIntersection;)V", argsOnly = true, at = @At(value = "LOAD", ordinal = 0))
    private FrustumIntersection rotpKcVoxy$chargeView(FrustumIntersection original) {
        return KcVoxySodium.chargeView(original);
    }
}
