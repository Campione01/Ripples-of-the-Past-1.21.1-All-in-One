package rotp.addons.twoh.overwrite.conversion.mixin;

import java.util.function.BiConsumer;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class VesselBlockExplosionMixin {
    @WrapMethod(method = "onExplosionHit")
    private void twoh$observeVesselExplosion(Level level, BlockPos pos, Explosion explosion,
            BiConsumer<ItemStack, BlockPos> drops, Operation<Void> original) {
        if (level instanceof ServerLevel serverLevel) {
            BiConsumer<ItemStack, BlockPos> left = VesselBlockTrail.leavesNothing(serverLevel, pos) ? (stack, at) -> {} : drops;
            VesselBlockTrail.whileExploded(serverLevel, pos, explosion.damageSource,
                    () -> original.call(level, pos, explosion, left));
        }
        else {
            original.call(level, pos, explosion, drops);
        }
    }
}
