package rotp.addons.d4c.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.d4c.D4CCorpseTravel;

@Mixin(SlimeBlock.class)
abstract class CorpseSlimeBlockMixin {
    @WrapWithCondition(method = "stepOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private boolean d4c$allowStepSlowdown(Entity entity, Vec3 movement) {
        return !D4CCorpseTravel.ignoresBlockDrag(entity);
    }
}
