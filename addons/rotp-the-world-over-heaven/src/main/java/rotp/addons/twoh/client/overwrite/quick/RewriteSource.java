package rotp.addons.twoh.client.overwrite.quick;

import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.line.LineTarget;
import rotp.addons.twoh.net.TouchPress;
import rotp.core.api.skillbar.SelectionWheelRing;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The rewriting on the spot among the quick writes. In the strip it is the press of the key with no slot chosen: the words
 * come up beside what he aims at. In the wheel it puts the key back to that. It is there whatever he aims at, so that no
 * other entry moves while he looks about.
 */
public final class RewriteSource implements QuickSource {
    private static final String ID = "edit";
    private static final List<QuickSeat> SEATS = List.of(new QuickSeat(ID, 0));
    private static final ResourceLocation ICON = SelectionWheelRing.Entry.guiSprite(
            ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "overwrite/quick/rewrite"));

    private final QuickLink press;
    private final Function<LineTarget, Component> sentence;
    private List<QuickEntry> entries = List.of();

    /** @param sentence that he rewrites this, or with null whatever there is */
    public RewriteSource(QuickLink press, Function<LineTarget, Component> sentence) {
        this.press = press;
        this.sentence = sentence;
        aimAt(null);
    }

    private void aimAt(@Nullable LineTarget aimed) {
        Component says = sentence.apply(aimed);
        if (entries.isEmpty() || !entries.getFirst().says().equals(says)) {
            entries = List.of(new QuickEntry(ID, says, ICON, QuickEntry.LASTS, null));
        }
    }

    @Override
    public List<QuickSeat> seats() {
        return SEATS;
    }

    @Override
    public List<QuickEntry> entries() {
        return entries;
    }

    @Override
    @Nullable
    public String start() {
        return press.chosen() == TouchPress.NO_SLOT ? ID : null;
    }

    /** The sentence names it. */
    @Override
    @Nullable
    public Component target(String id) {
        return null;
    }

    /** Touching costs nothing; what he then rewrites has its price there. */
    @Override
    public LineOffer offer(String id) {
        return LineOffer.ready(0, List.of());
    }

    @Override
    public LinePress cast(String id) {
        return press.touch();
    }

    @Override
    public LinePress pick(String id) {
        OwRequests.presetPick(TouchPress.NO_SLOT);
        return LinePress.SENT;
    }

    @Override
    public void tick() {
        aimAt(press.aimed());
    }

    @Override
    public void rest() {
        aimAt(null);
    }
}
