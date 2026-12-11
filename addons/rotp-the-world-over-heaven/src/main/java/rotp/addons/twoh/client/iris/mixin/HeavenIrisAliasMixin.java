package rotp.addons.twoh.client.iris.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.twoh.client.iris.HeavenIrisAlias;
import rotp.addons.twoh.compat.TwohIrisHooks;

/** Use the same key for every lookup and creation of the realm pipeline. */
@Pseudo
@Mixin(targets = TwohIrisHooks.PIPELINE_CLASS, remap = false)
public abstract class HeavenIrisAliasMixin {
    @ModifyArg(method = TwohIrisHooks.PREPARE_TARGET, require = 1, allow = 1,
            at = @At(value = "INVOKE", target = TwohIrisHooks.MAP_CONTAINS), remap = false)
    private Object rotpTwoh$realmHas(Object dimension) {
        return HeavenIrisAlias.key(dimension);
    }

    @ModifyArg(method = TwohIrisHooks.PREPARE_TARGET, require = 1, allow = 1,
            at = @At(value = "INVOKE", target = TwohIrisHooks.MAP_GET), remap = false)
    private Object rotpTwoh$realmGet(Object dimension) {
        return HeavenIrisAlias.key(dimension);
    }

    @ModifyArg(method = TwohIrisHooks.PREPARE_TARGET, index = 0, require = 1, allow = 1,
            at = @At(value = "INVOKE", target = TwohIrisHooks.MAP_PUT), remap = false)
    private Object rotpTwoh$realmPut(Object dimension) {
        return HeavenIrisAlias.key(dimension);
    }

    @ModifyArg(method = TwohIrisHooks.PREPARE_TARGET, require = 1, allow = 1,
            at = @At(value = "INVOKE", target = TwohIrisHooks.FACTORY_APPLY), remap = false)
    private Object rotpTwoh$realmBuild(Object dimension) {
        return HeavenIrisAlias.key(dimension);
    }
}
