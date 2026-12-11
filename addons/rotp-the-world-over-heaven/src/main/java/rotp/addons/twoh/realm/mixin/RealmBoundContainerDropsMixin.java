package rotp.addons.twoh.realm.mixin;

import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohSoulEnergy;

@Mixin(Containers.class)
abstract class RealmBoundContainerDropsMixin {
    @Inject(method = "dropContents(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/Container;)V",
            at = @At("HEAD"), cancellable = true)
    private static void twoh$dropOnlyProtectedInRealm(Level level, Entity entity, Container inventory, CallbackInfo ci) {
        if (TwohSoulEnergy.realmBinding(entity).isEmpty()) {
            return;
        }
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (StandProof.protects(stack)) {
                Containers.dropItemStack(level, entity.getX(), entity.getY(), entity.getZ(), stack);
            }
        }
        ci.cancel();
    }
}
