package rotp.addons.twoh.overwrite.conversion.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface VesselEquipmentInvoker {
    @Invoker("dropEquipment")
    void twoh$dropEquipment();
}
