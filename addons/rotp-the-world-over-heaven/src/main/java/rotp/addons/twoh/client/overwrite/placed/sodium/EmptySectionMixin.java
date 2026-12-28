package rotp.addons.twoh.client.overwrite.placed.sodium;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;
import rotp.addons.twoh.compat.SodiumLooksGuard;

@Pseudo
@Mixin(targets = SodiumLooksGuard.SECTIONS, remap = false)
abstract class EmptySectionMixin {
    @Shadow @Final private ClientLevel level;

    @ModifyExpressionValue(method = SodiumLooksGuard.ADD_SECTION, remap = false,
            at = @At(value = "INVOKE", target = SodiumLooksGuard.IS_EMPTY, remap = false))
    private boolean twoh$drawHalfInTheAir(boolean empty, int x, int y, int z) {
        return empty && !PlacedLooks.isSeenIn(level, x, y, z);
    }
}
