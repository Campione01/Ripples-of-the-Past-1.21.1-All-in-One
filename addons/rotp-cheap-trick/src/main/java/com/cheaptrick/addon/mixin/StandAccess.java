package com.cheaptrick.addon.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import rotp.core.powersystem.standpower.StandPower;

@Mixin(targets = "rotp.core.api.stand.StandPowerTransitions$StandPowerAccess", remap = false)
public interface StandAccess {
    @Accessor("power")
    StandPower cheaptrick$power();
}
