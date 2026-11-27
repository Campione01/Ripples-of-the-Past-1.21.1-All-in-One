package rotp.core.mixin.playervessels;

import java.util.OptionalInt;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.api.entity.PlayerVessels;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerVesselMixin {
    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void jojo_ripples$bindBeforeDeath(DamageSource source, CallbackInfo callback) {
        if (PlayerVessels.handleLethalHit((ServerPlayer) (Object) this, source)) callback.cancel();
    }

    @Inject(method = "setCamera", at = @At("HEAD"), cancellable = true)
    private void jojo_ripples$keepVesselCamera(@Nullable Entity target, CallbackInfo callback) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (target != null && target != player && PlayerVessels.isBound(player)) callback.cancel();
    }

    @Inject(method = "openMenu(Lnet/minecraft/world/MenuProvider;Ljava/util/function/Consumer;)Ljava/util/OptionalInt;",
            at = @At("HEAD"), cancellable = true)
    private void jojo_ripples$refuseVesselContainer(@Nullable MenuProvider provider,
            @Nullable Consumer<RegistryFriendlyByteBuf> extraData, CallbackInfoReturnable<OptionalInt> callback) {
        if (PlayerVessels.isBound((ServerPlayer) (Object) this)) callback.setReturnValue(OptionalInt.empty());
    }
}
