package rotp.addons.scarymonsters.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.subsystems.creature.CreatureEvents;

@Mixin(value = CreatureEvents.class, remap = false)
abstract class MountedCreatureOrdersMixin {
    @WrapWithCondition(method = "onMobTicked", at = @At(value = "INVOKE",
            target = "Lrotp/core/subsystems/creature/OrderEngine;tick(Lnet/minecraft/world/entity/Mob;)V"), remap = false)
    private static boolean scaryMonsters$tickOrdersOnlyWhenUnmounted(Mob mob) {
        return !(mob instanceof ScaryDinosaurEntity dinosaur && dinosaur.isOrdinaryMount());
    }
}
