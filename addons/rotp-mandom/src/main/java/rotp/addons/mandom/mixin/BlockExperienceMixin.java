package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.mandom.MandomTransfers;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(Block.class)
abstract class BlockExperienceMixin {
    @WrapOperation(method = "popExperience", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ExperienceOrb;award("
                    + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"))
    private void rotpMandom$experience(ServerLevel level, Vec3 point, int amount, Operation<Void> award,
            ServerLevel world, BlockPos source) {
        if (amount > 0 && MandomRewindService.recording(level)) {
            MandomTransfers.withOrigin(source, point, () -> award.call(level, point, amount));
        } else {
            award.call(level, point, amount);
        }
    }
}
