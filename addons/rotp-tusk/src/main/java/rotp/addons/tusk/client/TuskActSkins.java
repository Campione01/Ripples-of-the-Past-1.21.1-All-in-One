package rotp.addons.tusk.client;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.render.StandSkinOverrides;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * ACT2-4 draw and pose from hidden per-ACT skins (stand_skins/tusk_act_2..4, bound to the old unregistered ids so no
 * skin menu lists them); ACT1 keeps the Stand's own skin. A skin the user picked for Tusk still wins over these.
 */
public final class TuskActSkins {
    public static final ResourceLocation PROVIDER_ID = TuskAddon.id("act_skins");

    private TuskActSkins() {}

    static boolean register() {
        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_SKIN_OVERRIDES_V1)) {
            return false;
        }
        StandSkinOverrides.register(PROVIDER_ID, TuskActSkins::skinFor);
        return true;
    }

    @Nullable
    public static ResourceLocation skinFor(StandEntity stand) {
        return stand instanceof TuskEntity tusk ? TuskActSkinIds.forAct(tusk.getAct()) : null;
    }
}
