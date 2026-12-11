package rotp.addons.kingcrimson.mixin;

import java.util.function.Predicate;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.Entity;
import rotp.addons.kingcrimson.state.KingCrimsonEraseReach;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.standpower.entity.StandEntity;

// UF4-CK-D03: a Stand's strike asks whether its target can be picked outside any ray, at the press, on every tick it
// keeps the target and at the strike. A witness who acts freely in an erase is the viewer there too.
@Mixin(value = StandEntityPunchAbility.class, remap = false)
public abstract class TimeEraseStandStrikeMixin {
    @WrapOperation(method = "canStandPick", at = @At(value = "INVOKE",
            target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z"))
    private static boolean kingCrimson$pickForStand(Predicate<Entity> pickable, Object target,
            Operation<Boolean> original, @Local(argsOnly = true) StandEntity stand) {
        return KingCrimsonEraseReach.withTargetingSource(stand, () -> original.call(pickable, target));
    }
}
