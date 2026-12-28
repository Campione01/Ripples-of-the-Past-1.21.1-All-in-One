package rotp.addons.twoh.client.overwrite.placed.sodium;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;
import rotp.addons.twoh.compat.SodiumLooksGuard;

@Pseudo
@Mixin(targets = SodiumLooksGuard.SLICE, remap = false)
abstract class EmptySliceMixin {
    @ModifyExpressionValue(method = SodiumLooksGuard.PREPARE_SLICE, remap = false,
            at = @At(value = "INVOKE", target = SodiumLooksGuard.IS_EMPTY, remap = false))
    private static boolean twoh$drawHalfInTheAir(boolean empty, Level level, SectionPos section) {
        return empty && !PlacedLooks.isSeenIn(level, section.x(), section.y(), section.z());
    }
}
