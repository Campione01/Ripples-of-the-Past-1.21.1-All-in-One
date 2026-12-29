package rotp.addons.kingcrimson;

import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.kingcrimson.state.KingCrimsonEraseReach;
import rotp.addons.tusk.compat.TuskSpinApi;

final class SpinShelter {
    private SpinShelter() {}

    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> TuskSpinApi.registerInfiniteSpinShelter(KingCrimsonEraseReach::isOutOfReach));
    }
}
