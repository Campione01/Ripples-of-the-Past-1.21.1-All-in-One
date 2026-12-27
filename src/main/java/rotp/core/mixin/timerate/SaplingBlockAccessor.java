package rotp.core.mixin.timerate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.grower.TreeGrower;

@Mixin(SaplingBlock.class)
public interface SaplingBlockAccessor {
	@Accessor("treeGrower")
	TreeGrower jojo_ripples$treeGrower();
}
