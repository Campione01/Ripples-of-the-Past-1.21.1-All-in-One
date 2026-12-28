package rotp.addons.twoh.client.overwrite.taken;

import java.util.function.IntConsumer;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.taken.HitKind;
import rotp.addons.twoh.overwrite.taken.TakenHitView;

/**
 * The hit just taken as one entry of the quick writes: for the second ring of the skill wheel and for the strip, where it
 * comes before the slots. It gives facts; the words and the picture are those of {@link TakenHitSource}. Whoever shows it
 * takes an entry from {@link TakenHitClient#entry()}, keeps it, calls {@link #look} and then asks the rest; views of the same
 * row share one. Client thread.
 */
public final class TakenHitEntry {
    /**
     * What is true of the blow in this frame. The names are in the player's language and without colours of their own. They
     * and the kind change only when another hit lands, so words made of these three can be kept until then.
     *
     * @param who the attacker, or null when there was none
     * @param what the move, the thing or the effect that struck, or null when only the kind is known
     * @param taken points of health and absorption that it took
     * @param back how many of them would come back now; 0 when it left only effects, fire, wear or a throw
     * @param price souls for what would come back now
     * @param timeLeft the share of its time that is left, from 1 down to 0; above 0 as long as it waits
     * @param affordable whether the player has these souls
     * @param ready whether letting go would write it now, as far as this client knows
     */
    public record Facts(HitKind kind, @Nullable String who, @Nullable String what, float taken, float back, long price,
            float timeLeft, boolean affordable, boolean ready) {}

    /**
     * What the client knows in one frame while a blow waits.
     *
     * @param free whether the Stand writes nothing else and time goes on for the player. It need not be out: it comes with the press
     */
    record Offer(TakenHitView hit, int ticksLeft, long souls, boolean free) {}

    private final Supplier<Offer> offers;
    private final IntConsumer press;
    /** Of the last look; null when no blow waited then. */
    @Nullable private Offer offer;
    /** Its names, read once for every view of it that the server sent. */
    @Nullable private String who;
    @Nullable private String what;

    /**
     * @param offers null while no blow waits
     * @param press asks the server to write the blow with this id
     */
    TakenHitEntry(Supplier<Offer> offers, IntConsumer press) {
        this.offers = offers;
        this.press = press;
    }

    /** Before anything else is asked. Returns whether a blow waits; when its time is over, none does. */
    public boolean look() {
        Offer now = offers.get();
        if (now != null && (offer == null || now.hit() != offer.hit())) {
            TakenHitView hit = now.hit();
            who = hit.who().map(Component::getString).orElse(null);
            what = hit.what().equals(hit.kind().words()) ? null : hit.what().getString();
        }
        offer = now;
        return offer != null;
    }

    /** Null while no blow waits. */
    @Nullable
    public Facts facts() {
        if (offer == null) return null;
        TakenHitView hit = offer.hit();
        boolean affordable = offer.souls() >= hit.price();
        return new Facts(hit.kind(), who, what, hit.taken(), hit.back(), hit.price(),
                Math.min(1, (float) offer.ticksLeft() / hit.windowTicks()), affordable, affordable && offer.free());
    }

    /**
     * Letting go on it asks the server to write that the blow of the last {@link #look} never landed. When the server cannot,
     * it says why.
     *
     * @return false when nothing waits any more: then nothing is chosen, and the slot chosen before stays
     */
    public boolean letGo() {
        if (offer == null) return false;
        int id = offer.hit().id();
        offer = null;
        press.accept(id);
        return true;
    }
}
