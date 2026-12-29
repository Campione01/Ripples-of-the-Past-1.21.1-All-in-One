package rotp.addons.milagroman.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.inventory.BeaconMenu;
import rotp.addons.milagroman.Tearing;

/** A beacon paid with cursed money tears it and does nothing. */
@Mixin(BeaconMenu.class)
abstract class BeaconMenuMixin {
    @Inject(method = "updateEffects", at = @At("HEAD"), cancellable = true)
    private void milagroman$tear(Optional<Holder<MobEffect>> primary, Optional<Holder<MobEffect>> secondary, CallbackInfo ci) {
        if (Tearing.onBeacon((BeaconMenu) (Object) this)) ci.cancel();
    }
}
