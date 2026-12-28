package rotp.addons.twoh.overwrite.mixin;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.HangingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(HangingEntity.class)
public interface HangingEntityInvoker {
    @Invoker("setDirection")
    void rotpTwoh$setDirection(Direction facing);
}
