package rotp.addons.chocolatedisco.compat.mwp;

import rotp.addons.chocolatedisco.ChocolateDiscoAddon;
import rotp.addons.chocolatedisco.DiscoMob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

/** Only loaded with Stand-Bearing Creatures. The normal tier draw already includes this Stand. */
public final class ChocolateDiscoMobTactic implements MobStandTactic {
    public static void register() {
        MobStandTactics.register(ChocolateDiscoAddon.CHOCOLATE_DISCO.getId(), new ChocolateDiscoMobTactic());
    }

    @Override
    public boolean think(MobStandTacticContext context) {
        DiscoMob.think(context.mob(), context.power(), context.target(), context.inCombat());
        // A generic random drop could spend a healing potion on an opponent or attack the wearer's owner.
        return true;
    }
}
