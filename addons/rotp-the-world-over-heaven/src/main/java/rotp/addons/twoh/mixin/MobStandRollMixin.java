package rotp.addons.twoh.mixin;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.TwohAwakening;
import rotp.addons.twoh.compat.TwohOptionalMixinGuard;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;

@Pseudo
@Mixin(targets = TwohOptionalMixinGuard.MOB_ROLL_CLASS, remap = false)
abstract class MobStandRollMixin {
    @Shadow
    public static boolean allowed(@Nullable MinecraftServer server, StandType stand, MobStandSource source) {
        throw new AssertionError();
    }

    @Inject(method = TwohOptionalMixinGuard.ADJUST_TARGET, at = @At("HEAD"), cancellable = true, remap = false)
    private static void twoh$claimDiaryAwakening(LivingEntity mob, @Nullable StandType rolled,
            MobStandSource source, CallbackInfoReturnable<StandType> result) {
        if (source != MobStandSource.RANDOM_COMMAND && TwohAwakening.carriesDiary(mob)) {
            StandType forced = TwohAwakening.diaryStand();
            if (allowed(mob.getServer(), forced, source)) {
                result.setReturnValue(forced);
            }
        }
    }
}
