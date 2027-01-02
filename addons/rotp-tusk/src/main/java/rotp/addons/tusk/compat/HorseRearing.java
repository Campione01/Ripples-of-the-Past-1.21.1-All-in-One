package rotp.addons.tusk.compat;

import java.util.IdentityHashMap;
import java.util.Map;

import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import rotp.addons.tusk.TuskAddon;

/**
 * A lease on a horse's rearing (0.8.2 HorseRearing, without its SWEM adapter): every Tusk action that rears the horse
 * holds one, the horse stands while any is open, and the last one closed puts back the stance the horse had before.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class HorseRearing implements AutoCloseable {
    private static final Map<AbstractHorse, Session> SESSIONS = new IdentityHashMap<>();

    private final Session session;
    private boolean closed;

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        SESSIONS.keySet().removeIf(horse -> horse.getServer() == event.getServer());
    }

    private HorseRearing(Session session) {
        this.session = session;
    }

    @Nullable
    public static HorseRearing begin(@Nullable Entity entity) {
        if (!(entity instanceof AbstractHorse horse) || horse.level().isClientSide()) {
            return null;
        }
        Session session = SESSIONS.computeIfAbsent(horse, Session::new);
        session.users++;
        HorseRearing lease = new HorseRearing(session);
        lease.tick();
        return lease;
    }

    public static boolean rearing(AbstractHorse horse) {
        return SESSIONS.containsKey(horse);
    }

    public void tick() {
        if (!closed) {
            session.tick();
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (--session.users == 0) {
            SESSIONS.remove(session.horse);
            session.end();
        }
    }

    private static final class Session {
        private final AbstractHorse horse;
        private final boolean previouslyStanding;
        private int users;

        private Session(AbstractHorse horse) {
            this.horse = horse;
            this.previouslyStanding = horse.isStanding();
        }

        private void tick() {
            if (!horse.isRemoved() && horse.isAlive()) {
                horse.setStanding(true);
            }
        }

        private void end() {
            if (!previouslyStanding) {
                horse.setStanding(false);
            }
        }
    }
}
