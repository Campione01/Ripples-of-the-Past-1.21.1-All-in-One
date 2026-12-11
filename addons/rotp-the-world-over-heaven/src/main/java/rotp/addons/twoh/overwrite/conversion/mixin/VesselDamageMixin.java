package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents;

@Mixin({ ItemEntity.class, VehicleEntity.class, BlockAttachedEntity.class, ArmorStand.class })
abstract class VesselDamageMixin {
    @WrapMethod(method = "hurt")
    private boolean twoh$rememberCause(DamageSource source, float amount, Operation<Boolean> original) {
        return ConversionEvents.whileDamaged((Entity) (Object) this, source, () -> original.call(source, amount));
    }
}
