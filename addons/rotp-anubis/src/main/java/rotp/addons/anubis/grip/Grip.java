package rotp.addons.anubis.grip;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import rotp.addons.anubis.api.BladeInfusion;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.WillPhase;

/**
 * The hold the spirit has on whoever has its sword out. It lies on the holder from the draw until the blade is put away
 * or gone ({@link Grips}); it is not saved, and clients see a {@link GripView} of it. Whatever changes from tick to tick
 * belongs here and never on the stack. It does not know its holder: when time is turned back, the core hands it on to the one
 * who stands there instead. Server thread only.
 */
public final class Grip {
    public static final float MAX_EROSION = 100;
    public static final int MAX_MOMENTUM = 10;

    /** Which Stand holds the blade, and in which of its hands. */
    public record Loan(UUID stand, InteractionHand standHand) {}

    private final UUID token;
    private SwordPart part;
    private InteractionHand hand;
    private WillPhase phase = WillPhase.WHISPER;
    private float erosion;
    private int momentum;
    @Nullable
    private Loan loan;
    @Nullable BladeInfusion infusion;
    long infusedUntil;
    private final Map<Class<?>, Object> states = new IdentityHashMap<>();

    Grip(SwordIdentity identity, InteractionHand hand) {
        this.token = identity.token();
        this.part = identity.part();
        this.hand = hand;
    }

    public UUID token() {
        return token;
    }

    public SwordPart part() {
        return part;
    }

    boolean holds(@Nullable SwordIdentity identity) {
        return identity != null && token.equals(identity.token()) && part == identity.part();
    }

    /** The spirit has gone over into the sword in this hand, and its hold goes on there. */
    void follow(SwordIdentity home, InteractionHand hand) {
        if (!token.equals(home.token())) {
            throw new IllegalArgumentException("Another spirit: " + home);
        }
        part = home.part();
        this.hand = hand;
    }

    /** The holder's hand the sword was drawn with, or lies in now; while it is lent, the hand it was given away from. */
    public InteractionHand hand() {
        return hand;
    }

    void setHand(InteractionHand hand) {
        this.hand = hand;
    }

    public WillPhase phase() {
        return phase;
    }

    /** For the will alone. */
    public void setPhase(WillPhase phase) {
        this.phase = phase;
    }

    /** How far the sword has worked its way into the holder, 0 to {@link #MAX_EROSION}. */
    public float erosion() {
        return erosion;
    }

    /** For the will alone. */
    public void setErosion(float points) {
        erosion = Mth.clamp(points, 0, MAX_EROSION);
    }

    /** How far this fight has carried the blade, 0 to {@link #MAX_MOMENTUM}. */
    public int momentum() {
        return momentum;
    }

    /** For the strikes alone. */
    public void setMomentum(int steps) {
        momentum = Mth.clamp(steps, 0, MAX_MOMENTUM);
    }

    /** Null while the holder has it in their own hand. */
    @Nullable
    public Loan loan() {
        return loan;
    }

    /** Changes together with the real stack: {@link Grips#lend}, {@link Grips#endLoan}. */
    void setLoan(@Nullable Loan loan) {
        this.loan = loan;
    }

    /** Server. The power paid for by this grip, until it ends. */
    @Nullable
    public BladeInfusion infusion() {
        return infusion;
    }

    public long infusedUntil() {
        return infusedUntil;
    }

    /** What one part of the module keeps for itself as long as this grip lasts; made at the first call. */
    public <T> T state(Class<T> type, Supplier<T> fresh) {
        return type.cast(states.computeIfAbsent(type, key -> fresh.get()));
    }
}
