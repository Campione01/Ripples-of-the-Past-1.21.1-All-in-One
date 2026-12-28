package rotp.addons.anubis.will;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Will;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Lane L4: the spirit's own mind. */
public final class WillSetup {
    private WillSetup() {}

    public static Will register(IEventBus modBus) {
        modBus.addListener(WillSetup::commonSetup);
        return new AnubisWill();
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        // Also for moves that leave another hold running: in a fit none of them is the holder's.
        AbilityRefusals.register(AnubisAddon.id("fit"), AnubisWill::refuseHolder, true);
        // Without this an aimed blow would stop at whoever stands in its way, and many a Stand pushes people whom it has not hurt.
        PerceptionBlockers.register(AnubisAddon.id("passed_by"),
                (viewer, target, sight) -> viewer instanceof StandEntity stand && WorkedStand.passes(stand, target));
    }
}
