package rotp.addons.tusk.mixin.client;

import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.tusk.client.spin.TuskSlowRate;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.barrage.BarrageSwings;

/**
 * A golden ACT4 moving at a sixth of normal speed through another Stand's stopped time also ages its barrage
 * after-images at that speed; the core ages them by the frame time (0.8.0 SlowBarrageSwingsMixin). The rate is taken
 * on every frame that ages them: a barrage clip's frame names the entity, a frame without a clip (no native clip, an
 * add-on scene) uses the entity whose clip made the swings.
 */
@Mixin(BarrageSwings.class)
public abstract class SlowBarrageSwingsMixin {
    @Unique
    private float rotp_t$rate = 1.0F;

    @Unique
    private WeakReference<LivingEntity> rotp_t$owner = new WeakReference<>(null);

    @Inject(method = "frameStandBarrage", at = @At("HEAD"))
    private void rotp_t$takeRate(Minecraft mc, RotpAnimDefinition barrageAnim, float curAnimTimeSecs,
            LivingEntity entity, float ticks, boolean meleeBarrage, CallbackInfo ci) {
        if (rotp_t$owner.get() != entity) {
            rotp_t$owner = new WeakReference<>(entity);
        }
        rotp_t$rate = TuskSlowRate.of(entity);
    }

    @Inject(method = "frameWithoutClip", at = @At("HEAD"))
    private void rotp_t$refreshRate(Minecraft mc, float ticks, CallbackInfo ci) {
        rotp_t$rate = TuskSlowRate.of(rotp_t$owner.get());
    }

    @ModifyVariable(method = "frameUpdateSwings", at = @At("STORE"), ordinal = 0)
    private float rotp_t$slowAfterimages(float delta) {
        return delta * rotp_t$rate;
    }
}
