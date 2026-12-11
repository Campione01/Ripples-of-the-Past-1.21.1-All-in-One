package rotp.addons.d4c.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.entity.ChunkEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.d4c.D4CCorpseStorage;

@Mixin(EntityStorage.class)
abstract class CorpseStorageEntityStorageMixin {
    @Inject(method = "storeEntities", at = @At("HEAD"))
    private void d4c$settleStorageBeforeSerialization(ChunkEntities<Entity> entities, CallbackInfo ci) {
        entities.getEntities().forEach(entity ->
                entity.getSelfAndPassengers().forEach(D4CCorpseStorage::beforeMobileSave));
    }
}
