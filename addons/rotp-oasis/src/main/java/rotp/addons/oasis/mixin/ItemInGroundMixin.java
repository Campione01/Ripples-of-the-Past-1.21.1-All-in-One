package rotp.addons.oasis.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.oasis.ground.SunkItem;
import rotp.addons.oasis.ground.TurningItem;

/** What is in soft ground nobody picks up and nothing becomes one with. Its own delay is not touched, so none has to be put back. */
@Mixin(ItemEntity.class)
public abstract class ItemInGroundMixin extends Entity implements TurningItem {
    @Shadow @Final private static int INFINITE_LIFETIME;
    @Shadow private int age;

    private ItemInGroundMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    private boolean oasis$isSunk() {
        return SunkItem.find((ItemEntity) (Object) this) != null;
    }

    @Override
    public void oasis$turnOn() {
        if (age != INFINITE_LIFETIME) {
            age++;
        }
    }

    // Inside a block it is dark. What still shows of it keeps the light it had where it lay.
    @Override
    public Vec3 getLightProbePosition(float partialTick) {
        return SunkItem.find((ItemEntity) (Object) this) instanceof SunkItem sunk ? sunk.place().add(0, getEyeHeight(), 0)
                : super.getLightProbePosition(partialTick);
    }

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void oasis$outOfReach(Player player, CallbackInfo callback) {
        if (oasis$isSunk()) {
            callback.cancel();
        }
    }

    // What a creature asks.
    @Inject(method = "hasPickUpDelay", at = @At("HEAD"), cancellable = true)
    private void oasis$notNow(CallbackInfoReturnable<Boolean> callback) {
        if (oasis$isSunk()) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "isMergable", at = @At("HEAD"), cancellable = true)
    private void oasis$staysApart(CallbackInfoReturnable<Boolean> callback) {
        if (oasis$isSunk()) {
            callback.setReturnValue(false);
        }
    }
}
