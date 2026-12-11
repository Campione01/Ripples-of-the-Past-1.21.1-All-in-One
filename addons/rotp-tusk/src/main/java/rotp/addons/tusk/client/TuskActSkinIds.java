package rotp.addons.tusk.client;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.tusk.TuskAddon;

/**
 * The hidden per-ACT skin packages (stand_skins/tusk_act_2..4, bound to the old unregistered ids so no skin menu lists
 * them). ACT1 is the Stand's own skin.
 */
public final class TuskActSkinIds {
    private static final ResourceLocation[] ACT_SKINS = {
        null, TuskAddon.id("tusk_act_2"), TuskAddon.id("tusk_act_3"), TuskAddon.id("tusk_act_4")
    };

    private TuskActSkinIds() {}

    @Nullable
    public static ResourceLocation forAct(int act) {
        return act > TuskAddon.ACT_1 && act <= TuskAddon.ACT_4 ? ACT_SKINS[act] : null;
    }

    public static boolean isActPackage(@Nullable ResourceLocation skinId) {
        for (ResourceLocation id : ACT_SKINS) {
            if (id != null && id.equals(skinId)) {
                return true;
            }
        }
        return false;
    }
}
