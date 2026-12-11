package rotp.addons.kingcrimson.state;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.api.temporal.TemporalSuspension;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.network.s2c.TrTemporalSuspensionPacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;

final class KingCrimsonEraseSuspension {
    final TemporalSuspension temporal;
    final ServerLevel level;
    final StandPower power;
    final Ability ability;
    final int initialLength;
    long segmentStartedAt;
    float startCharged;
    float unrefundableStart;
    double worldTimeCarry;
    private Phase publishedPhase;
    private int publishedRevision;

    KingCrimsonEraseSuspension(TemporalSuspension.Settings settings, ServerPlayer player, StandPower power,
            Ability ability, int initialLength) {
        temporal = new TemporalSuspension(settings, clock(player));
        this.level = player.serverLevel();
        this.power = power;
        this.ability = ability;
        this.initialLength = initialLength;
        segmentStartedAt = level.getGameTime();
    }

    static long clock(ServerPlayer player) {
        return player.serverLevel().getServer().overworld().getGameTime();
    }

    boolean stillOwnedBy(ServerPlayer player) {
        return player.isAlive() && player.serverLevel() == level && KingCrimsonAddon.isKingCrimsonUser(player)
                && power == StandPower.get(player) && power.getAbility(ability.name()) == ability
                && ability.isAbilityUnlocked(power);
    }

    Snapshot snapshot(ServerPlayer player, KingCrimsonTemporalState state) {
        int remaining = state.eraseLengthTicks() - state.elapsedWorldTicks(player.level().getGameTime());
        return temporal.snapshot(clock(player), remaining);
    }

    void sync(ServerPlayer player, KingCrimsonTemporalState state, boolean refreshTiming) {
        Snapshot snapshot = snapshot(player, state);
        if (refreshTiming || snapshot.revision() != publishedRevision || snapshot.phase() != publishedPhase) {
            TrTemporalSuspensionPacket.send(player, ability.getAbilityId(), snapshot);
            publishedPhase = snapshot.phase();
            publishedRevision = snapshot.revision();
        }
    }
}
