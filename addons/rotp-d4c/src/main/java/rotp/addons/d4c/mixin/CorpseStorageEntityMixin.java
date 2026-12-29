package rotp.addons.d4c.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.d4c.D4CCorpseStorage;
import rotp.addons.d4c.D4CNpcCustody;

@Mixin(Entity.class)
abstract class CorpseStorageEntityMixin {
    @Inject(method = "setRemoved", at = @At("HEAD"))
    private void d4c$updateStorageOnRemoval(Entity.RemovalReason reason, CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        if (!entity.isRemoved()) {
            // The parts first: a storage that is gone answers for nothing any more.
            D4CNpcCustody.removing(entity, reason);
            D4CCorpseStorage.entityRemoving(entity, reason);
        }
    }
}
