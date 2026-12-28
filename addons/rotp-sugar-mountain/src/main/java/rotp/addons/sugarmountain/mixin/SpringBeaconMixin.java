package rotp.addons.sugarmountain.mixin;

import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sugarmountain.SunsetLedger;

@Mixin(BeaconMenu.class)
abstract class SpringBeaconMixin {
    @Shadow @Final private Container beacon;
    @Unique private Player sugarMountain$user;

    // The effect packet reaches the menu without its player.
    @Inject(method = "<init>(ILnet/minecraft/world/Container;Lnet/minecraft/world/inventory/ContainerData;"
            + "Lnet/minecraft/world/inventory/ContainerLevelAccess;)V", at = @At("RETURN"))
    private void sugarMountain$rememberUser(int id, Container inventory, ContainerData data, ContainerLevelAccess access,
            CallbackInfo ci) {
        if (inventory instanceof Inventory owner) sugarMountain$user = owner.player;
    }

    // updateEffects takes one payment whenever the slot holds one.
    @Inject(method = "updateEffects", at = @At("HEAD"))
    private void sugarMountain$pay(Optional<Holder<MobEffect>> primary, Optional<Holder<MobEffect>> secondary,
            CallbackInfo ci) {
        if (sugarMountain$user instanceof ServerPlayer payer) SunsetLedger.spend(payer, beacon.getItem(0));
    }
}
