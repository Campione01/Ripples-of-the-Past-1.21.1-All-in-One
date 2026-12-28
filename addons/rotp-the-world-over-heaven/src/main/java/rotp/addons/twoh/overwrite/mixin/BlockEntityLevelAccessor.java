package rotp.addons.twoh.overwrite.mixin;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Gives a block entity that stands nowhere its level without a word to its mod, which may override {@code setLevel}. */
@Mixin(BlockEntity.class)
public interface BlockEntityLevelAccessor {
    @Accessor("level")
    void rotpTwoh$level(Level level);
}
