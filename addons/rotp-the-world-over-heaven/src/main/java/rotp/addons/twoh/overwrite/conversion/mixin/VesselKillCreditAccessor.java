package rotp.addons.twoh.overwrite.conversion.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface VesselKillCreditAccessor {
    @Accessor("lastHurtByPlayerTime")
    void twoh$setVesselCreditTicks(int ticks);
}
