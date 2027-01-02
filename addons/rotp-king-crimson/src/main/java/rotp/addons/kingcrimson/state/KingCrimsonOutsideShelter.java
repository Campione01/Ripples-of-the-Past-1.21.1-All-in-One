package rotp.addons.kingcrimson.state;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import rotp.core.api.power.OutsideForces;

/**
 * The owner, R778: in erased time its user is outside cause and effect, and no command aimed at him reaches him, a gift no
 * more than a kill. What is kept from him is lost and shown to nobody, for it would tell where he is.
 */
public final class KingCrimsonOutsideShelter implements OutsideForces.Provider {
    @Nullable
    @Override
    public OutsideForces.Shelter shelter(ServerPlayer player) {
        return KingCrimsonEraseReach.isOutOfReach(player) ? OutsideForces.Shelter.EVERYTHING : null;
    }
}
