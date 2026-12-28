package rotp.addons.spin.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.spin.cholla.ChollaBlockEntity;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.standpower.entity.StandEntity;

@Mixin(value = StandEntityPunchAbility.StandEntityPunch.class, remap = false)
abstract class ChollaStandPunchMixin {
    @Inject(method = "breakStandBlock", at = @At("HEAD"))
    private static void rotpSpin$hitCholla(Level level, BlockPos pos, StandEntity stand, boolean drop,
            CallbackInfoReturnable<Boolean> callback) {
        if (level instanceof ServerLevel server && stand.getUser() != null
                && level.getBlockEntity(pos) instanceof ChollaBlockEntity plant) {
            plant.directHit(server, stand.getUser());
        }
    }
}
