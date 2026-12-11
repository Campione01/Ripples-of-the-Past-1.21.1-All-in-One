package rotp.addons.scarymonsters.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface RiderJumpAccessor {
    @Accessor("jumping")
    boolean scaryMonsters$isJumping();
}
