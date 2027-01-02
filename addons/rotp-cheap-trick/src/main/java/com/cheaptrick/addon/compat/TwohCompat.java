package com.cheaptrick.addon.compat;

import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohAnnihilation;

/** The World Over Heaven, where it is installed. */
public final class TwohCompat {
    private static final boolean LOADED = ModList.get().isLoaded("rotp_twoh");

    private TwohCompat() {}

    public static boolean isUser(LivingEntity being) {
        return LOADED && Installed.isUser(being);
    }

    /** The erased one goes as everything goes that this Stand erases. */
    public static void showErasure(@Nullable LivingEntity by, LivingEntity erased) {
        if (LOADED) {
            Installed.show(by instanceof ServerPlayer player ? player : null, erased);
        }
    }

    /** Named only while the module is there. */
    private static final class Installed {
        private static boolean isUser(LivingEntity being) {
            return TheWorldOverHeavenAddon.isTwoh(being);
        }

        private static void show(@Nullable ServerPlayer by, LivingEntity erased) {
            TwohAnnihilation.erase(by, erased);
        }
    }
}
