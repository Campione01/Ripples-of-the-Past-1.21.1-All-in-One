package rotp.addons.twoh.overwrite.conversion.body.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(FireBlock.class)
public interface FireInvoker {
    @Invoker("isNearRain")
    boolean twoh$isNearRain(Level level, BlockPos pos);
}
