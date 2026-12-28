package rotp.addons.achtungbaby;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.achtungbaby.client.AchtungBabyClientGameEvents;
import rotp.addons.anubis.api.BladeBond;
import rotp.addons.anubis.api.BladeBonds;

final class AnubisBond implements BladeBond {
    static void register() {
        BladeBonds.register(new AnubisBond());
    }

    @Override
    public boolean isUnseen(LivingEntity holder) {
        if (!(holder instanceof Player player) || !holder.hasData(AchtungBabyAddon.STATE)) return false;
        var state = AchtungBabyAddon.state(player);
        return state.perfectInvisible() || state.standInvisible() && player.isInvisible()
                && (!player.level().isClientSide() || AchtungBabyClientGameEvents.hiddenFromViewer(player));
    }
}
