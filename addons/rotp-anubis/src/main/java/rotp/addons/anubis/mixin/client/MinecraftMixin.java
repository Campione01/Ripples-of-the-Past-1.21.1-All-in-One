package rotp.addons.anubis.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.anubis.client.input.InputSetup;

/** The game asks each hand by an event, but it never says that neither had a use for the click. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // Whoever takes the click leaves the method there; only what nobody has taken comes to its end.
    @Inject(method = "startUseItem", at = @At("TAIL"))
    private void anubis$nobodyTookTheClick(CallbackInfo ci) {
        InputSetup.nobodyTookTheClick();
    }
}
