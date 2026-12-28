package rotp.addons.anubis.api;

import rotp.addons.anubis.AnubisAddon;
import rotp.core.init.SimpleTagKey;
import rotp.core.powersystem.standpower.type.StandType;

/** Lists of Stands that more than one part asks. They are data, for packs and add-ons: data/rotp_anubis/ripples_tags/stands/. */
public final class StandLists {
    /** It has met its match in these: they can catch its blade, and it resists their users once before it obeys. */
    public static final SimpleTagKey<StandType> RIVAL = SimpleTagKey.create(StandType.class, AnubisAddon.id("rival"));

    private StandLists() {}
}
