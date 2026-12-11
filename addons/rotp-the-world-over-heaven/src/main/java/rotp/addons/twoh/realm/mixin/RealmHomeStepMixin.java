package rotp.addons.twoh.realm.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/**
 * G6-D12: the home field's instant step. As one of TWOH's attacks starts on the server (before its offsets and its
 * task target are set up), RealmHomeField.stepOnAttackStart puts the Stand in front of what its user aims at.
 */
@Mixin(value = EntityActionInstance.class, remap = false)
public abstract class RealmHomeStepMixin {
    @Shadow @Final public EntityActionType ability;

    @Shadow public abstract net.minecraft.world.entity.LivingEntity getPerformer();

    @Shadow public abstract boolean isRestoringInputLifecycle();

    @Inject(method = "_onActionStarted", at = @At("HEAD"))
    private void twoh$stepOnAttackStart(EntityActionInstance previous, CallbackInfo info) {
        if (getPerformer() instanceof StandEntity stand && !stand.level().isClientSide()
                && stand.getUser() instanceof ServerPlayer caster && ability instanceof StandEntityAbility standAbility
                && !isRestoringInputLifecycle()) {
            RealmHomeField.stepOnAttackStart(caster, stand, standAbility, (EntityActionInstance) (Object) this);
        }
    }
}
