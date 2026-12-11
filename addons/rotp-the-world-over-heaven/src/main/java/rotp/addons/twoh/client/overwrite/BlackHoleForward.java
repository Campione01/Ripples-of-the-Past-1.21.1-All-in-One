package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.blackhole.BlackHoleState;
import rotp.addons.twoh.client.blackhole.BlackHoleState.EndKind;
import rotp.addons.twoh.net.BlackHoleFxPayload;

import net.minecraft.world.phys.Vec3;

/**
 * Hands each phase of {@code black_hole_fx} to the black-hole lane's public entry points (BLACKHOLE-FX.md 14.5); the
 * action-bar lines stay ours ({@link BlackHoleText}). The entry points sit behind {@link Sink} so the routing can be
 * checked without the renderer's state, and read a plain {@link Event}: {@link Event#of} is the one place that names
 * the payload's fields, so the server's real record changes only that. An END kind this client does not know ends as a
 * fizzle.
 */
public final class BlackHoleForward {
    /** One swallowed thing: where, and what kind (item, block, projectile, creature). */
    public record Swallowed(Vec3 pos, @Nullable String kind) {}

    /** The payload's fields this routing reads. */
    public record Event(String phase, int casterId, int standId, int holeId, long startGameTime, int chargeTicks,
            @Nullable List<Swallowed> swallowed, @Nullable String endKind, @Nullable Vec3 aim, boolean clamped,
            float aimedDistance, @Nullable String code) {
        public static Event of(BlackHoleFxPayload p) {
            List<Swallowed> swallowed = null;
            if (p.swallowed() != null) {
                swallowed = new ArrayList<>(p.swallowed().size());
                for (BlackHoleFxPayload.Swallow s : p.swallowed()) {
                    swallowed.add(new Swallowed(s.pos(), s.kind()));
                }
            }
            return new Event(p.phase(), p.casterId(), p.standId(), p.holeId(), p.startGameTime(), p.chargeTicks(),
                    swallowed, p.endKind(), p.aim(), p.clamped(), p.aimedDistance(), p.code());
        }
    }

    /** The black-hole lane's entry points, as BlackHoleState declares them. */
    public interface Sink {
        void charge(int casterId, int standId, long startGameTime, int chargeTicks);

        void cancelCharge(int casterId);

        void aim(Vec3 centre, boolean clamped, @Nullable String code);

        void refused(@Nullable String code);

        void open(int casterId, int holeId, boolean clamped, float aimedDistance);

        void swallow(int holeId, Vec3 position, @Nullable String kind);

        void collapse(int holeId);

        void end(int holeId, EndKind kind);
    }

    /** The real entry points. */
    public static final Sink STATE = new Sink() {
        @Override
        public void charge(int casterId, int standId, long startGameTime, int chargeTicks) {
            BlackHoleState.charge(casterId, standId, startGameTime, chargeTicks);
        }

        @Override
        public void cancelCharge(int casterId) {
            BlackHoleState.cancelCharge(casterId);
        }

        @Override
        public void aim(Vec3 centre, boolean clamped, @Nullable String code) {
            BlackHoleState.aim(centre, clamped, code);
        }

        @Override
        public void refused(@Nullable String code) {
            BlackHoleState.refused(code);
        }

        @Override
        public void open(int casterId, int holeId, boolean clamped, float aimedDistance) {
            BlackHoleState.open(casterId, holeId, clamped, aimedDistance);
        }

        @Override
        public void swallow(int holeId, Vec3 position, @Nullable String kind) {
            BlackHoleState.swallow(holeId, position, kind);
        }

        @Override
        public void collapse(int holeId) {
            BlackHoleState.collapse(holeId);
        }

        @Override
        public void end(int holeId, EndKind kind) {
            BlackHoleState.end(holeId, kind);
        }
    };

    private BlackHoleForward() {}

    public static void route(Event p, Sink sink) {
        if (p.phase() == null) {
            return;
        }
        switch (p.phase()) {
            case "CHARGE" -> sink.charge(p.casterId(), p.standId(), p.startGameTime(), p.chargeTicks());
            case "CANCEL" -> sink.cancelCharge(p.casterId());
            case "AIM" -> {
                if (p.aim() != null) {
                    sink.aim(p.aim(), p.clamped(), p.code());
                }
            }
            case "REFUSED" -> sink.refused(p.code());
            case "OPEN" -> sink.open(p.casterId(), p.holeId(), p.clamped(), p.aimedDistance());
            case "SWALLOW" -> {
                if (p.swallowed() != null) {
                    for (Swallowed s : p.swallowed()) {
                        sink.swallow(p.holeId(), s.pos(), s.kind());
                    }
                }
            }
            case "COLLAPSE" -> sink.collapse(p.holeId());
            case "END" -> sink.end(p.holeId(), OwCodes.parse(EndKind.class, p.endKind(), EndKind.FIZZLE));
            default -> {}
        }
    }
}
