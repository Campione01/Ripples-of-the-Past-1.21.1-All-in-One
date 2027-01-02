package rotp.addons.darkbluemoon.client;

import java.util.function.Supplier;

import net.minecraft.world.entity.player.Player;
import rotp.addons.darkbluemoon.DarkBlueMoonAddon;
import rotp.addons.darkbluemoon.util.DbmWater;
import rotp.core.api.client.render.AbilityHotbarVisibility;
import rotp.core.api.power.NightVisionAbility;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;

/** The water gives the sight (DarkBlueMoonGameEvents), so its switch stands in the bar and in the wheel only in the water. */
public final class NightVisionSlot {
    private NightVisionSlot() {}

    /** Once, on client setup. {@code viewer} is the player whose bar is drawn, null outside a world. */
    public static void register(Supplier<? extends Player> viewer) {
        AbilityId nightVision = new AbilityId(PowerClass.STAND, DarkBlueMoonAddon.DARK_BLUE_MOON.getId(), NightVisionAbility.NAME);
        AbilityHotbarVisibility.register(nightVision, () -> {
            Player player = viewer.get();
            return player != null && DbmWater.isInWater(player);
        });
    }
}
