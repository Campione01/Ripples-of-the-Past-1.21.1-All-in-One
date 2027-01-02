package rotp.addons.twoh.client.iris.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.minecraft.client.multiplayer.ClientLevel;
import rotp.addons.twoh.client.iris.HeavenIrisLevel;
import rotp.addons.twoh.compat.TwohIrisHooks;

/** Describe the realm to the shader pack while one is in it, although the pipeline was built in the overworld. */
@Pseudo
@Mixin(targets = TwohIrisHooks.WORLD_INFO_CLASS, remap = false)
public abstract class HeavenIrisLevelMixin {
    @ModifyVariable(method = {TwohIrisHooks.BEDROCK_LEVEL, TwohIrisHooks.HEIGHT_LIMIT, TwohIrisHooks.LOGICAL_HEIGHT_LIMIT,
            TwohIrisHooks.HAS_CEILING, TwohIrisHooks.HAS_SKYLIGHT, TwohIrisHooks.AMBIENT_LIGHT}, at = @At("HEAD"),
            argsOnly = true, require = 6, allow = 6, remap = false)
    private static ClientLevel rotpTwoh$describedLevel(ClientLevel built) {
        return HeavenIrisLevel.described(built);
    }
}
