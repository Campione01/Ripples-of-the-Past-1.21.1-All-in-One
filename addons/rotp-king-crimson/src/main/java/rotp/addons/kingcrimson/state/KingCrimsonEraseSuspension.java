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
import rotp.core.powersystem.standpower.type.StandType;

final class KingCrimsonEraseSuspension {
    final TemporalSuspension temporal;
    final ServerLevel level;
    final int initialLength;
    private final StandType standType;
    private StandPower power;
    private Ability ability;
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
        this.standType = power.getPowerType();
        this.power = power;
        this.ability = ability;
        this.initialLength = initialLength;
        segmentStartedAt = level.getGameTime();
    }

    static long clock(ServerPlayer player) {
        return player.serverLevel().getServer().overworld().getGameTime();
    }

    boolean stillOwnedBy(ServerPlayer player) {
        followPower(player);
        return player.isAlive() && player.serverLevel() == level && KingCrimsonAddon.isKingCrimsonUser(player)
                && power == StandPower.get(player) && power.getAbility(ability.name()) == ability
                && ability.isAbilityUnlocked(power);
    }

    /**
     * Data loaded onto the user in place, by a rewind to a point inside the erase, brings the same Stand as a new object: what
     * is paid and waited for at the end is that one's.
     */
    private void followPower(ServerPlayer player) {
        StandPower now = StandPower.get(player);
        if (now != null && now != power && now.getPowerType() == standType) {
            Ability same = now.getMoveset().getAbility(ability.name());
            if (same != null) {
                power = now;
                ability = same;
            }
        }
    }

    /** Whether these data are from the segment this suspension has broken off: the erase is older than they are, and stays held. */
    boolean holdsOff(ServerPlayer player, KingCrimsonTemporalState loaded) {
        return loaded.mode() == KingCrimsonTemporalState.Mode.TIME_ERASE && loaded.startedAt() == segmentStartedAt
                && temporal.phase(clock(player)) == Phase.SUSPENDED;
    }

    StandPower power(ServerPlayer player) {
        followPower(player);
        return power;
    }

    Ability ability(ServerPlayer player) {
        followPower(player);
        return ability;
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
