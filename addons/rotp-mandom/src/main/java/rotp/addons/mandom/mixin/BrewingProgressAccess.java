package rotp.addons.mandom.mixin;

import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BrewingStandBlockEntity.class)
public interface BrewingProgressAccess {
    @Accessor("brewTime")
    int rotpMandom$brewTime();

    @Accessor("fuel")
    int rotpMandom$fuel();
}
