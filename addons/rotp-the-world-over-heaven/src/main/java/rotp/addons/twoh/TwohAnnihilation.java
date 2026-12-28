package rotp.addons.twoh;

import java.util.LinkedHashSet;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import rotp.addons.twoh.net.AnnihilationPayload;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

/** A visual handoff only. Vanilla still owns the death, removal, drops, experience and respawn. */
public final class TwohAnnihilation {
    private TwohAnnihilation() {}

    /** Also used for displacement, which deliberately does not run a death or grant kill rewards. */
    public static void erase(ServerPlayer writer, LivingEntity target) {
        show(target, writer, AnnihilationPayload.ERASE);
    }

    static void onDeath(LivingDeathEvent event) {
        var victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel) || victim instanceof StandEntity || !TwohConfig.enabled()) return;
        DamageSource source = event.getSource();
        if (source instanceof StandLinkDamageSource link) source = link.actualSource;
        var killer = attacker(source);
        // An existing erosion claim affects rewards, not the identity of someone else's killing blow.
        if (killer == victim || killer == null && !TwohTrueDamage.isErosionPulse(source)) return;
        if (source.is(TwohExecution.DAMAGE)) {
            show(victim, killer, AnnihilationPayload.EXECUTION);
            if (killer instanceof ServerPlayer user) TwohExecutionVoice.onExecution(user);
        } else {
            show(victim, killer, AnnihilationPayload.KILL);
        }
    }

    static @Nullable LivingEntity attacker(DamageSource source) {
        if (source.getDirectEntity() instanceof StandEntity stand) {
            return TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType()) ? stand.getUser() : null;
        }
        var owner = StandDamageContext.attackerOf(source);
        if (owner != null) {
            return TheWorldOverHeavenAddon.STAND_ID.equals(owner.type().getId()) ? owner.power().getUser() : null;
        }
        // Erosion pulses can be ownerless on the vanilla damage source.
        var trueOwner = TwohTrueDamage.owner(source);
        if (trueOwner != null) return trueOwner;
        if (source.getEntity() instanceof LivingEntity actor && TheWorldOverHeavenAddon.isTwoh(actor)) return actor;
        return null;
    }

    private static void show(LivingEntity victim, @Nullable LivingEntity killer, byte kind) {
        var level = (ServerLevel) victim.level();
        int holdTicks = kind == AnnihilationPayload.KILL
                ? (int) Math.round(TwohConfig.value(TwohConfig.ANNIHILATION_SECONDS) * 20) : 0;
        var viewers = new LinkedHashSet<ServerPlayer>();
        TwohPayloads.addTrackingPlayers(level, victim, viewers);
        TwohPayloads.addNearbyFxPlayers(level, victim.position(), viewers);
        if (killer instanceof ServerPlayer player && player.level() == level) viewers.add(player);
        int killerId = killer != null && killer.level() == level ? killer.getId() : -1;
        var payload = new AnnihilationPayload(victim.getId(), victim.getUUID(), level.dimension().location(),
                victim.position(), holdTicks, killerId, kind);
        viewers.forEach(viewer -> TwohPayloads.send(viewer, payload));
    }
}
