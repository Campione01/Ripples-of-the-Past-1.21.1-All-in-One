package rotp.addons.twoh.client.overwrite.inplace;

import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.core.client.ClientPowerCache;
import rotp.core.powersystem.PowerClass;

import net.minecraft.client.Minecraft;

/**
 * What the strip and the lines beside a target have in common: when he can have either of them in front of him. His Stand need
 * not be out for that; whoever opens them calls it.
 */
final class InPlace {
    private InPlace() {}

    /** He is there, and looks at the world with no screen in between. */
    static boolean possible() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.screen == null && minecraft.getOverlay() == null && present();
    }

    /** There is a world on the screen, and the player has not put its HUD away. */
    static boolean shown() {
        Minecraft minecraft = Minecraft.getInstance();
        return !minecraft.options.hideGui && minecraft.level != null && minecraft.player != null;
    }

    /** He is in the world and alive, has this Stand, and would see what stands in front of him. */
    static boolean present() {
        Minecraft minecraft = Minecraft.getInstance();
        return shown() && minecraft.gameMode != null && minecraft.player.isAlive() && TwohStands.isTwoh(minecraft.player)
                && !OwState.twohDisabled();
    }

    /** The whole of it: the arms of the arms' mode come and go with every press, and nobody calls them back. */
    static boolean standOut() {
        var stand = ClientPowerCache.getPower(PowerClass.STAND);
        if (stand == null || !stand.isSummoned()) {
            return false;
        }
        var entity = stand.getSummonedStandEntity();
        return entity == null || !entity.isArmsOfMode();
    }
}
