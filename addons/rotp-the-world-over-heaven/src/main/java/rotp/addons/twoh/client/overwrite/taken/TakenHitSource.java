package rotp.addons.twoh.client.overwrite.taken;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.quick.QuickEntry;
import rotp.addons.twoh.client.overwrite.quick.QuickSeat;
import rotp.addons.twoh.client.overwrite.quick.QuickSource;
import rotp.core.api.skillbar.SelectionWheelRing;

/**
 * The hit just taken as the first of the quick writes, for as long as it can still be written that it never landed. It says
 * so in one sentence by the sort of the hit, and names whoever shot the arrow or dealt the blow.
 */
public final class TakenHitSource implements QuickSource {
    private static final String ID = "hit";
    private static final List<QuickSeat> SEATS = List.of(new QuickSeat(ID, 0));
    private static final ResourceLocation ICON =
            SelectionWheelRing.Entry.guiSprite(TheWorldOverHeavenAddon.id("overwrite/quick/hit"));
    private static final String WORDS = "rotp_twoh.quick.hit.";

    private final TakenHitEntry hit;
    @Nullable private TakenHitEntry.Facts facts;
    private List<QuickEntry> entries = List.of();

    public TakenHitSource(TakenHitEntry hit) {
        this.hit = hit;
    }

    @Override
    public List<QuickSeat> seats() {
        return SEATS;
    }

    @Override
    public List<QuickEntry> entries() {
        hit.look();
        TakenHitEntry.Facts now = hit.facts();
        if (!Objects.equals(now, facts)) {
            facts = now;
            entries = now == null ? List.of() : List.of(new QuickEntry(ID, says(now), ICON, now.timeLeft(), null));
        }
        return entries;
    }

    private static Component says(TakenHitEntry.Facts hit) {
        String kind = WORDS + hit.kind().name().toLowerCase(Locale.ROOT);
        return switch (hit.kind()) {
            case ARROW, BLOW -> hit.who() == null ? Component.translatable(kind) : Component.translatable(kind + ".by", hit.who());
            case MAGIC, EFFECT, OTHER -> Component.translatable(WORDS + "other");
            default -> Component.translatable(kind);
        };
    }

    @Override
    @Nullable
    public Component target(String id) {
        return null;
    }

    @Override
    public LineOffer offer(String id) {
        return facts == null ? LineOffer.refused(null) : LineOffer.at(facts.price(), facts.affordable());
    }

    /** With too few souls as well: the server has the last word on them, and the Stand says it. */
    @Override
    public LinePress cast(String id) {
        return hit.letGo() ? LinePress.SENT : LinePress.refused(null);
    }
}
