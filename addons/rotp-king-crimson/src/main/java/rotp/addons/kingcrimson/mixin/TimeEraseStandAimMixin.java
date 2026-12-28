package rotp.addons.kingcrimson.mixin;

import java.util.List;
import java.util.function.Predicate;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import rotp.addons.kingcrimson.state.KingCrimsonEraseReach;
import rotp.core.subsystems.target.HitResultUtil;

@Mixin(value = HitResultUtil.class, remap = false)
public abstract class TimeEraseStandAimMixin {
    @WrapOperation(method = {
            "clipContacts(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;D"
                    + "Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;"
                    + "DDLjava/util/function/Predicate;)Ljava/util/List;",
            "clip(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;DD"
                    + "Lnet/minecraft/world/level/Level;Ljava/util/function/Predicate;Lnet/minecraft/world/entity/Entity;"
                    + "DZDLnet/minecraft/world/level/ClipContext$Block;)Lrotp/core/subsystems/target/ActionTarget;"
        }, at = @At(value = "INVOKE",
            target = "Lrotp/core/api/entity/TargetContacts;candidates(Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"),
            require = 2)
    private static List<Entity> kingCrimson$pickForViewer(Level level, Entity viewer, AABB box,
            Predicate<Entity> filter, Operation<List<Entity>> original) {
        return KingCrimsonEraseReach.withTargetingSource(viewer, () -> original.call(level, viewer, box, filter));
    }
}
