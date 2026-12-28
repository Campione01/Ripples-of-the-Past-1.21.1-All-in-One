package rotp.addons.twoh.overwrite.race.mixin;

import net.minecraft.world.entity.monster.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Zombie.class)
public interface ZombieSunInvoker {
    @Invoker("isSunSensitive")
    boolean rotpTwoh$isSunSensitive();
}
