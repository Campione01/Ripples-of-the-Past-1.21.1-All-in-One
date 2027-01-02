package com.cheaptrick.addon.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.state.GerHitAnswerService;
import rotp.addons.ger.state.GerZeroingRules;
import rotp.core.powersystem.standpower.StandPower;

/** Gold Experience Requiem, where it is installed. */
public final class RequiemCompat {
    private static final boolean LOADED = ModList.get().isLoaded("geraddon");

    private RequiemCompat() {}

    /** Whether what locks on this one is returned to zero, whether Requiem is out or not. Where nothing can be, neither is this. */
    public static boolean zeroes(LivingEntity target) {
        return LOADED && Installed.zeroes(target);
    }

    /** The short gold of a thing returned to zero. */
    public static void showZero(Entity entity) {
        if (LOADED) {
            Installed.show(entity);
        }
    }

    /** Named only while the module is there. */
    private static final class Installed {
        private static boolean zeroes(LivingEntity target) {
            StandPower power = StandPower.get(target);
            return power != null && power.getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get()
                    && !GerZeroingRules.blocked(target.level());
        }

        private static void show(Entity entity) {
            GerHitAnswerService.showOn(entity);
        }
    }
}
