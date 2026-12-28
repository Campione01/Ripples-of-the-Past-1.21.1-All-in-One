package rotp.addons.anubis.move;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.addons.anubis.api.Moving;
import rotp.core.api.history.HistoryParticipants;

/** The holder lets the spirit go over into another sword, and time that is turned back finds both of them where they were. */
public final class MoveSetup {
    static final HostTrail TRAIL = new HostTrail();
    static final MoveRewind REWIND = new MoveRewind(TRAIL);

    private MoveSetup() {}

    public static Moving register(IEventBus modBus) {
        HeldMove moving = new HeldMove(TRAIL);
        NeoForge.EVENT_BUS.addListener(moving::onDamage);

        SavedAlong.register(modBus);
        OwedHome.register(modBus);
        HistoryParticipants.register(REWIND);
        NeoForge.EVENT_BUS.addListener(REWIND::onServerTick);
        NeoForge.EVENT_BUS.addListener(REWIND::onWorldRewound);
        NeoForge.EVENT_BUS.addListener(REWIND::onRewound);
        if (ModList.get().isLoaded(MoveRewind.MANDOM_MOD)) {
            NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post tick) -> SavedAlong.with(tick.getEntity()));
        }
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent stopped) -> {
            TRAIL.forgetAll();
            REWIND.forgetAll();
        });
        return moving;
    }
}
