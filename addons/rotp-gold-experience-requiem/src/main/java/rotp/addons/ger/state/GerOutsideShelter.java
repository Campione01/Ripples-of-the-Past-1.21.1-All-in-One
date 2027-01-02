package rotp.addons.ger.state;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.core.api.power.OutsideForces;
import rotp.core.api.power.OutsideForces.Shelter;
import rotp.core.powersystem.standpower.StandUtil;

/**
 * The owner, R778: commands sent by others and kills by other mods' code are returned to zero, with Requiem out or not and
 * for nothing. Not while another Requiem's Disabler holds its user.
 */
public final class GerOutsideShelter implements OutsideForces.Provider {
    @Nullable
    @Override
    public Shelter shelter(ServerPlayer player) {
        return GoldExperienceRequiemAddon.isGerUser(player)
                && !GoldExperienceRequiemAddon.livingState(player).disablerActive() ? Shelter.HARM : null;
    }

    @Override
    public void show(ServerPlayer player) {
        GerHitAnswerService.showOn(player);
        StandUtil.playSoundToStandHearers(player.serverLevel(), player, player.position(),
                GoldExperienceRequiemAddon.GER_DISABLER_SOUND, SoundSource.PLAYERS, 1.0F, 1.0F);
    }
}
