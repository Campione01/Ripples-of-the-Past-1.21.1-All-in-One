package rotp.addons.twoh.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.SpawnEggItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.twoh.TwohSoulEnergy;

@Mixin(SpawnEggItem.class)
abstract class SpawnEggSoulMixin {
    // Egg offspring are added directly and may carry a normal breeding spawn reason.
    @ModifyArg(method = "spawnOffspringFromSpawnEgg", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntityWithPassengers(Lnet/minecraft/world/entity/Entity;)V"))
    private Entity twoh$markSpawnEggOffspring(Entity offspring) {
        TwohSoulEnergy.markSpawnedFromEggOrSpawner(offspring);
        return offspring;
    }
}
