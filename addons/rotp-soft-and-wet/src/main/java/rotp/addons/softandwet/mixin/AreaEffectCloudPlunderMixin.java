package rotp.addons.softandwet.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.softandwet.plunder.PlunderCloudAccess;
import rotp.addons.softandwet.plunder.PlunderContents;

@Mixin(AreaEffectCloud.class)
abstract class AreaEffectCloudPlunderMixin implements PlunderCloudAccess {
    @Override
    @Accessor("potionContents")
    public abstract PotionContents softAndWet$getPotionContents();

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<LivingEntity> softAndWet$filterGasTargets(List<LivingEntity> targets) {
        AreaEffectCloud cloud = (AreaEffectCloud) (Object) this;
        if (!PlunderContents.isPlunderedGas(cloud)) {
            return targets;
        }
        return targets.stream().filter(target -> PlunderContents.mayApplyGas(cloud, target)).toList();
    }
}
