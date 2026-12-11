package rotp.addons.twoh.client.realm;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.rift.RiftFx;
import rotp.addons.twoh.net.RealmFxPayload;

/**
 * The backend's realm_fx messages (REALM-FX.md section 5) handed to the client's entry points: the lead-in and its
 * cancel, the session, overtime and the end to {@link HeavenRealmState}, the in-realm blink and someone's return to its
 * blink and return entry points, the rifts (A9) to {@link RiftFx}. Whether the realm is the evolved one comes with the
 * lead-in and the session. A message with no time of its own (cancel, blink) is stamped with this client's game time.
 * Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class HeavenRealmReceiver {
    /** Where each message goes; the game's entry points, or a recorder in the offline checks. */
    interface Sink {
        void cast(int casterId, long startGameTime, int leadInTicks, float pullRadius, int[] targetIds);

        void cancelCast(int casterId, long gameTime);

        void session(double arenaX, double arenaZ, float arenaRadius, float floorY, int casterId, long startGameTime,
                int nominalSeconds);

        void overtime(long startGameTime);

        void end(HeavenRealmState.EndKind kind, long startGameTime, int ticksBeforeMove);

        void blink(int standId, Vec3 from, Vec3 to, int targetId, long gameTime);

        void returned(Vec3 at);

        void rift(Vec3 centre, float radius, long session, long openedAtGameTime);

        void riftEnd(long session);

        /** The realm's version (ADDENDUM-59): the first one has no dark sun and no copy-range hint. */
        void evolved(boolean evolved);

        /** The reality copy's progress (ADDENDUM-56 section 3); its picture is phase B3's. */
        void copy(int casterId, RealmFxPayload.CopyFrame frame);

        /** The SESSION's home-field flags (RealmFxPayload.HOME_FIELD and the rest), before its session. */
        default void homeField(int flags) {}
    }

    static final Sink GAME = new Sink() {
        @Override
        public void cast(int casterId, long startGameTime, int leadInTicks, float pullRadius, int[] targetIds) {
            HeavenRealmState.cast(casterId, startGameTime, leadInTicks, pullRadius, targetIds);
        }

        @Override
        public void cancelCast(int casterId, long gameTime) {
            HeavenRealmState.cancelCast(casterId, gameTime);
        }

        @Override
        public void session(double arenaX, double arenaZ, float arenaRadius, float floorY, int casterId,
                long startGameTime, int nominalSeconds) {
            HeavenRealmState.session(arenaX, arenaZ, arenaRadius, floorY, casterId, startGameTime, nominalSeconds);
        }

        @Override
        public void overtime(long startGameTime) {
            HeavenRealmState.overtime(startGameTime);
        }

        @Override
        public void end(HeavenRealmState.EndKind kind, long startGameTime, int ticksBeforeMove) {
            HeavenRealmState.end(kind, startGameTime, ticksBeforeMove);
        }

        @Override
        public void blink(int standId, Vec3 from, Vec3 to, int targetId, long gameTime) {
            HeavenRealmState.blink(standId, from, to, targetId, gameTime);
        }

        @Override
        public void returned(Vec3 at) {
            HeavenRealmState.returned(at);
        }

        @Override
        public void rift(Vec3 centre, float radius, long session, long openedAtGameTime) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) {
                RiftFx.rift(level, centre, radius, session, openedAtGameTime);
            }
        }

        @Override
        public void riftEnd(long session) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) {
                RiftFx.riftEnd(level, session);
            }
        }

        @Override
        public void evolved(boolean evolved) {
            HeavenSky55.setEvolved(evolved);
        }

        @Override
        public void homeField(int flags) {
            HeavenRealmState.homeField(flags);
        }

        @Override
        public void copy(int casterId, RealmFxPayload.CopyFrame frame) {
            HeavenCopyFx.accept(casterId, frame);
        }
    };

    private HeavenRealmReceiver() {}

    /** One realm_fx message from the server (render thread). */
    public static void accept(RealmFxPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            dispatch(payload, level.getGameTime(), GAME);
        }
    }

    static void dispatch(RealmFxPayload p, long gameTime, Sink sink) {
        switch (p.stage()) {
            case CAST -> {
                sink.evolved(p.evolved());
                sink.cast(p.casterId(), p.startGameTime(), p.leadInTicks(), p.pullRadius(),
                        p.targets().stream().mapToInt(Integer::intValue).toArray());
            }
            case CANCEL -> sink.cancelCast(p.casterId(), gameTime);
            case SESSION -> {
                sink.evolved(p.evolved());
                sink.homeField(p.homeFieldFlags());
                sink.session(p.arenaX(), p.arenaZ(), p.arenaRadius(), p.floorY(), p.casterId(), p.startGameTime(),
                        p.nominalSeconds());
            }
            case OVERTIME -> sink.overtime(p.startGameTime());
            case END -> sink.end(endKind(p.ending()), p.startGameTime(), p.ticksBeforeMove());
            case BLINK -> sink.blink(p.standId(), p.from(), p.to(), p.targetId(), gameTime);
            case RETURN -> sink.returned(p.at());
            case RIFT -> sink.rift(p.at(), p.radius(), p.session(), p.openedAt());
            case RIFT_END -> sink.riftEnd(p.session());
            case COPY -> {
                if (p.copy() != null) {
                    sink.copy(p.casterId(), p.copy());
                }
            }
        }
    }

    /** An end the server did not name is taken as the abrupt one (no cue). */
    static HeavenRealmState.EndKind endKind(RealmFxPayload.EndKind kind) {
        if (kind == null) {
            return HeavenRealmState.EndKind.ABRUPT;
        }
        return switch (kind) {
            case EARLY -> HeavenRealmState.EndKind.EARLY;
            case EXHAUSTED -> HeavenRealmState.EndKind.EXHAUSTED;
            case ABRUPT -> HeavenRealmState.EndKind.ABRUPT;
        };
    }
}
