package rotp.addons.scarymonsters.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.subsystems.creature.FollowerRosters;

@Mixin(value = FollowerRosters.class, remap = false)
abstract class FollowerRosterDinosaurNameMixin {
    @WrapOperation(method = "row", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;getCustomName()Lnet/minecraft/network/chat/Component;"), remap = false)
    private static Component scaryMonsters$nameDinosaurInRoster(Mob mob, Operation<Component> original) {
        Component name = original.call(mob);
        if (!(mob instanceof ScaryDinosaurEntity dinosaur)) {
            return name;
        }
        // Keep the type's translation key on unnamed rows so the roster does not repeat the generic type.
        Component base = name != null ? name : mob.getType().getDescription();
        Component kind = Component.translatable(dinosaur.getKind().translationKey());
        return base.copy().append(Component.translatable("scary_monsters.follower.kind_suffix", kind));
    }
}

