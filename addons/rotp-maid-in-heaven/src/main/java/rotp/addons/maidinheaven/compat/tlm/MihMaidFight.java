package rotp.addons.maidinheaven.compat.tlm;

import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.IEventBus;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.core.api.RotpAddonApi;

/** Keeps the fight switch callable by disc and revival operations when combat integration is unavailable. */
public final class MihMaidFight {
    private MihMaidFight() {}

    static void register(IEventBus game) {
        if (available()) {
            MihCombatTarget.register(game);
        }
    }

    public static void updateUse(Mob maid) {
        if (available()) {
            MihCombatTarget.updateUse(maid);
        }
    }

    private static boolean available() {
        return MaidInHeavenAddon.isActive() && MaidInHeavenAddon.isMwpLoaded()
                && RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_MOB_STAND_AI_TARGET_OVERRIDE_V1)
                && RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_SLOTS_V1)
                && TlmHooks.ready("maid-combat-target");
    }
}
