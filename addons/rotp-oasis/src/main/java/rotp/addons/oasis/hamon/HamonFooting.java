package rotp.addons.oasis.hamon;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.oasis.OasisSpec;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;

/** Whoever has Hamon enough stands on soft ground as on hard. */
public final class HamonFooting {
    private HamonFooting() {}

    /** Server: whether no soft ground and no hand of Oasis takes this body down. */
    public static boolean standsOnTop(LivingEntity body) {
        return PlayerPower.getPowerData(body, ModPlayerPowers.HAMON)
                .filter(hamon -> hamon.getEnergy() > OasisSpec.HAMON_STANDS_ON_TOP_ENERGY).isPresent();
    }
}
