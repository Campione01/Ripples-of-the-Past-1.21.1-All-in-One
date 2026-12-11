package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Phantom.class)
public interface MorphPhantomFlightAccessor {
    @Accessor("moveTargetPoint")
    void twoh$setMorphFlightTarget(Vec3 target);
}

